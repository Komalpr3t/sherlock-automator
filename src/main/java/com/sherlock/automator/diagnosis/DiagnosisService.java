package com.sherlock.automator.diagnosis;

import com.sherlock.automator.audit.AuditEventType;
import com.sherlock.automator.audit.AuditService;
import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.incident.IncidentService;
import com.sherlock.automator.incident.IncidentStatus;
import com.sherlock.automator.kubernetes.ContainerStateSnapshot;
import com.sherlock.automator.kubernetes.DeploymentSnapshot;
import com.sherlock.automator.kubernetes.KubernetesWorkloadInspector;
import com.sherlock.automator.kubernetes.PodSnapshot;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;
import com.sherlock.automator.monitoring.PrometheusClient;
import com.sherlock.automator.monitoring.PrometheusMetricsSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
public class DiagnosisService {

    private static final Logger log = LoggerFactory.getLogger(DiagnosisService.class);

    private final KubernetesWorkloadInspector workloadInspector;
    private final PrometheusClient prometheusClient;
    private final List<DiagnosisRule> rules;
    private final LlmAdvisoryService llmAdvisoryService;
    private final IncidentService incidentService;
    private final AuditService auditService;

    public DiagnosisService(
            KubernetesWorkloadInspector workloadInspector,
            PrometheusClient prometheusClient,
            List<DiagnosisRule> rules,
            LlmAdvisoryService llmAdvisoryService,
            IncidentService incidentService,
            AuditService auditService
    ) {
        this.workloadInspector = workloadInspector;
        this.prometheusClient = prometheusClient;
        this.rules = rules.stream().sorted(Comparator.comparingInt(DiagnosisRule::priority)).toList();
        this.llmAdvisoryService = llmAdvisoryService;
        this.incidentService = incidentService;
        this.auditService = auditService;
    }

    public DiagnosisResult diagnose(Incident incident) {
        incident.transitionTo(IncidentStatus.DIAGNOSING, "Inspecting Kubernetes workload state");
        incidentService.save(incident);

        WorkloadSnapshot snapshot = workloadInspector.inspectWorkload(
                incident.getNamespace(),
                incident.getPodName(),
                incident.getDeploymentName()
        );

        if (snapshot.deploymentName() != null && !snapshot.deploymentName().isBlank()) {
            Integer desired = snapshot.deployment() != null ? snapshot.deployment().desiredReplicas() : null;
            incident.updateWorkloadResolution("Deployment", snapshot.deploymentName(), snapshot.deploymentName(), desired);
        }

        PrometheusMetricsSnapshot promSnapshot = prometheusClient.fetchWorkloadMetrics(
                incident.getNamespace(),
                snapshot.podName()
        );

        DiagnosisEvidence evidence = buildEvidence(snapshot, promSnapshot);

        DiagnosisResult result;
        if (!snapshot.clusterReachable()) {
            result = new DiagnosisResult(
                    DiagnosisCategory.HEALTHY_OR_UNKNOWN,
                    0.20,
                    "Cluster inspection unavailable: " + snapshot.inspectionError(),
                    "Unable to reach Kubernetes API to inspect workload.",
                    "Verify kubeconfig / RBAC / cluster connectivity before attempting remediation.",
                    false,
                    evidence,
                    null,
                    null,
                    Instant.now()
            );
        } else {
            result = evaluateRules(snapshot, incident, evidence);
            String depResources = snapshot.deployment() != null ? snapshot.deployment().containerResourcesSummary() : null;
            Optional<LlmAdvisoryService.LlmAdvice> advice = llmAdvisoryService.generateAdvisory(result, depResources);
            if (advice.isPresent()) {
                result = result.withLlmAdvisory(advice.get().explanation(), advice.get().suggestedYamlPatch());
            }
        }

        incidentService.recordDiagnosis(incident, result);
        auditService.record(
                AuditEventType.DIAGNOSIS_COMPLETED,
                "diagnosis-engine",
                incident.getId(),
                incident.getNamespace(),
                incident.getWorkloadName(),
                result.category().name(),
                result.autoRemediable() ? "AUTO_REMEDIABLE" : "MANUAL_OR_UNRECOVERABLE",
                result.rootCause()
        );
        log.info("Diagnosed incident={} category={} autoRemediable={} rootCause={}",
                incident.getId(), result.category(), result.autoRemediable(), result.rootCause());
        return result;
    }

    private DiagnosisResult evaluateRules(WorkloadSnapshot snapshot, Incident incident, DiagnosisEvidence evidence) {
        for (DiagnosisRule rule : rules) {
            Optional<DiagnosisResult> matched = rule.evaluate(snapshot, incident, evidence);
            if (matched.isPresent()) {
                return matched.get();
            }
        }
        return new DiagnosisResult(
                DiagnosisCategory.HEALTHY_OR_UNKNOWN,
                0.70,
                "No active failure condition detected on inspected workload",
                "Pod and deployment appear healthy or alert condition has already cleared.",
                "No remediation required.",
                false,
                evidence,
                null,
                null,
                Instant.now()
        );
    }

    private DiagnosisEvidence buildEvidence(WorkloadSnapshot snapshot, PrometheusMetricsSnapshot promSnapshot) {
        PodSnapshot pod = snapshot.primaryPod();
        DeploymentSnapshot dep = snapshot.deployment();
        ContainerStateSnapshot container = DiagnosisSupport.findFirstUnhealthyContainer(pod).orElse(null);

        String waitingReason = container != null ? container.waitingReason() : null;
        String terminatedReason = container != null
                ? (container.terminatedReason() != null ? container.terminatedReason() : container.lastTerminatedReason())
                : null;
        Integer exitCode = container != null
                ? (container.terminatedExitCode() != null ? container.terminatedExitCode() : container.lastTerminatedExitCode())
                : null;
        Long memLimit = container != null ? container.memoryLimitBytes() : null;

        return new DiagnosisEvidence(
                pod != null ? pod.name() : snapshot.podName(),
                pod != null ? pod.phase() : "Unknown",
                waitingReason,
                terminatedReason,
                exitCode,
                pod != null ? pod.totalRestarts() : 0,
                dep != null ? dep.readyReplicas() : (pod != null && pod.ready() ? 1 : 0),
                dep != null ? dep.desiredReplicas() : 0,
                dep != null ? dep.availableReplicas() : 0,
                DiagnosisSupport.warningEventMessages(snapshot),
                pod != null ? pod.logsExcerpt() : "",
                promSnapshot != null ? promSnapshot.memoryWorkingSetBytes() : null,
                memLimit
        );
    }
}
