package com.sherlock.automator.verification;

import com.sherlock.automator.audit.AuditEventType;
import com.sherlock.automator.audit.AuditService;
import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.diagnosis.DiagnosisCategory;
import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.incident.IncidentService;
import com.sherlock.automator.incident.IncidentStatus;
import com.sherlock.automator.kubernetes.ContainerStateSnapshot;
import com.sherlock.automator.kubernetes.DeploymentSnapshot;
import com.sherlock.automator.kubernetes.KubernetesWorkloadInspector;
import com.sherlock.automator.kubernetes.PodSnapshot;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;
import com.sherlock.automator.monitoring.SherlockMetricsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Service
public class RecoveryVerificationService {

    private static final Logger log = LoggerFactory.getLogger(RecoveryVerificationService.class);

    private final KubernetesWorkloadInspector workloadInspector;
    private final SherlockProperties properties;
    private final IncidentService incidentService;
    private final AuditService auditService;
    private final SherlockMetricsService metricsService;

    public RecoveryVerificationService(
            KubernetesWorkloadInspector workloadInspector,
            SherlockProperties properties,
            IncidentService incidentService,
            AuditService auditService,
            SherlockMetricsService metricsService
    ) {
        this.workloadInspector = workloadInspector;
        this.properties = properties;
        this.incidentService = incidentService;
        this.auditService = auditService;
        this.metricsService = metricsService;
    }

    public VerificationResult verifyWithPolling(Incident incident) {
        if (!properties.getVerification().isEnabled()) {
            VerificationResult skipped = new VerificationResult(
                    VerificationStatus.SKIPPED, Instant.now(), 0, false, false, false,
                    "Verification disabled by configuration", "Unknown", 0, 0);
            incidentService.recordVerification(incident, skipped, false);
            return skipped;
        }

        incident.transitionTo(IncidentStatus.VERIFYING, "Verifying workload recovery in Kubernetes");
        incidentService.save(incident);

        sleepQuietly(properties.getVerification().getInitialDelayMillis());

        int maxAttempts = Math.max(1, properties.getVerification().getMaxAttempts());
        VerificationResult lastResult = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            lastResult = evaluateOnce(incident, attempt);
            if (lastResult.status() == VerificationStatus.VERIFIED_HEALTHY) {
                finalizeIncident(incident, lastResult, true);
                return lastResult;
            }
            if (attempt < maxAttempts) {
                sleepQuietly(properties.getVerification().getPollIntervalMillis());
            }
        }

        VerificationResult timeoutResult = lastResult != null
                ? new VerificationResult(
                        VerificationStatus.FAILED_TIMEOUT,
                        Instant.now(),
                        maxAttempts,
                        lastResult.podReady(),
                        lastResult.deploymentAvailable(),
                        lastResult.failureCleared(),
                        "Recovery verification failed after " + maxAttempts + " attempts: " + lastResult.message(),
                        lastResult.observedPodPhase(),
                        lastResult.observedReadyReplicas(),
                        lastResult.observedDesiredReplicas()
                )
                : new VerificationResult(
                        VerificationStatus.FAILED_TIMEOUT, Instant.now(), maxAttempts,
                        false, false, false, "Verification failed with no cluster response", "Unknown", 0, 0);

        finalizeIncident(incident, timeoutResult, false);
        return timeoutResult;
    }

    public VerificationResult verifyOnce(Incident incident) {
        incident.transitionTo(IncidentStatus.VERIFYING, "Running recovery verification check");
        incidentService.save(incident);
        VerificationResult result = evaluateOnce(incident, 1);
        boolean resolved = result.status() == VerificationStatus.VERIFIED_HEALTHY;
        finalizeIncident(incident, result, resolved);
        return result;
    }

    private VerificationResult evaluateOnce(Incident incident, int attemptNumber) {
        WorkloadSnapshot snapshot = workloadInspector.inspectWorkload(
                incident.getNamespace(),
                incident.getPodName(),
                incident.getDeploymentName()
        );

        if (!snapshot.clusterReachable()) {
            return new VerificationResult(
                    VerificationStatus.STILL_UNHEALTHY,
                    Instant.now(),
                    attemptNumber,
                    false,
                    false,
                    false,
                    "Cluster unreachable during verification: " + snapshot.inspectionError(),
                    "Unknown",
                    0,
                    0
            );
        }

        DeploymentSnapshot dep = snapshot.deployment();
        List<PodSnapshot> podsToCheck = (snapshot.relatedPods() != null && !snapshot.relatedPods().isEmpty())
                ? snapshot.relatedPods()
                : (snapshot.primaryPod() != null ? List.of(snapshot.primaryPod()) : List.of());

        boolean podReady = !podsToCheck.isEmpty() && podsToCheck.stream()
                .anyMatch(p -> "Running".equalsIgnoreCase(p.phase()) && p.ready())
                && podsToCheck.stream().noneMatch(this::hasFailingContainerState);

        boolean deploymentAvailable = dep != null
                ? dep.isAvailable()
                : podReady;

        DiagnosisCategory originalCategory = incident.getDiagnosis() != null
                ? incident.getDiagnosis().category()
                : DiagnosisCategory.HEALTHY_OR_UNKNOWN;
        boolean failureCleared = isOriginalFailureCleared(originalCategory, podsToCheck, dep);

        boolean healthy = podReady && deploymentAvailable && failureCleared;
        String podPhase = !podsToCheck.isEmpty() ? podsToCheck.get(0).phase() : "Missing";
        int readyReplicas = dep != null ? dep.readyReplicas() : (podReady ? 1 : 0);
        int desiredReplicas = dep != null ? dep.desiredReplicas() : 1;

        String msg = healthy
                ? "Verified workload recovery (podReady=true, deploymentAvailable=" + deploymentAvailable
                        + ", readyReplicas=" + readyReplicas + "/" + desiredReplicas + ")"
                : "Workload not yet healthy (podReady=" + podReady + ", deploymentAvailable=" + deploymentAvailable
                        + ", failureCleared=" + failureCleared + ", phase=" + podPhase + ")";

        return new VerificationResult(
                healthy ? VerificationStatus.VERIFIED_HEALTHY : VerificationStatus.STILL_UNHEALTHY,
                Instant.now(),
                attemptNumber,
                podReady,
                deploymentAvailable,
                failureCleared,
                msg,
                podPhase,
                readyReplicas,
                desiredReplicas
        );
    }

    private boolean hasFailingContainerState(PodSnapshot pod) {
        if (pod.containers() == null) {
            return false;
        }
        for (ContainerStateSnapshot c : pod.containers()) {
            if (c.waitingReason() != null && (
                    "CrashLoopBackOff".equalsIgnoreCase(c.waitingReason())
                            || "ImagePullBackOff".equalsIgnoreCase(c.waitingReason())
                            || "ErrImagePull".equalsIgnoreCase(c.waitingReason())
                            || "CreateContainerConfigError".equalsIgnoreCase(c.waitingReason()))) {
                return true;
            }
            if ("OOMKilled".equalsIgnoreCase(c.terminatedReason())) {
                return true;
            }
        }
        return false;
    }

    private boolean isOriginalFailureCleared(
            DiagnosisCategory category,
            List<PodSnapshot> pods,
            DeploymentSnapshot dep
    ) {
        return switch (category) {
            case INSUFFICIENT_REPLICAS -> dep != null && dep.isAvailable();
            case CRASH_LOOP_BACK_OFF, OOM_KILLED, IMAGE_PULL_BACK_OFF, CONFIG_ERROR, FAILED_SCHEDULING ->
                    !pods.isEmpty() && pods.stream().noneMatch(this::hasFailingContainerState)
                            && pods.stream().anyMatch(p -> "Running".equalsIgnoreCase(p.phase()) && p.ready());
            case EXCESSIVE_RESTARTS, UNHEALTHY_WORKLOAD, HEALTHY_OR_UNKNOWN ->
                    !pods.isEmpty() && pods.stream().anyMatch(PodSnapshot::ready);
        };
    }

    private void finalizeIncident(Incident incident, VerificationResult result, boolean resolved) {
        incidentService.recordVerification(incident, result, resolved);
        if (resolved) {
            metricsService.incrementVerificationSuccess();
            auditService.record(AuditEventType.VERIFICATION_PASSED, "verification-engine", incident.getId(),
                    incident.getNamespace(), incident.getWorkloadName(), "VERIFY", "RESOLVED", result.message());
            auditService.record(AuditEventType.INCIDENT_RESOLVED, "verification-engine", incident.getId(),
                    incident.getNamespace(), incident.getWorkloadName(), "CLOSE", "RESOLVED", result.message());
            log.info("Incident {} verified healthy and marked RESOLVED", incident.getId());
        } else {
            metricsService.incrementVerificationFailure();
            auditService.record(AuditEventType.VERIFICATION_FAILED, "verification-engine", incident.getId(),
                    incident.getNamespace(), incident.getWorkloadName(), "VERIFY", "FAILED", result.message());
            log.warn("Incident {} failed recovery verification: {}", incident.getId(), result.message());
        }
    }

    private void sleepQuietly(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
