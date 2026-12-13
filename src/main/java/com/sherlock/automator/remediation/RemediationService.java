package com.sherlock.automator.remediation;

import com.sherlock.automator.audit.AuditEventType;
import com.sherlock.automator.audit.AuditService;
import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.diagnosis.DiagnosisCategory;
import com.sherlock.automator.diagnosis.DiagnosisResult;
import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.incident.IncidentService;
import com.sherlock.automator.incident.IncidentStatus;
import com.sherlock.automator.kubernetes.KubernetesRemediationExecutor;
import com.sherlock.automator.monitoring.SherlockMetricsService;
import com.sherlock.automator.security.PolicyDecision;
import com.sherlock.automator.security.RemediationPolicyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class RemediationService {

    private static final Logger log = LoggerFactory.getLogger(RemediationService.class);

    private final SherlockProperties properties;
    private final RemediationPolicyService policyService;
    private final CooldownTracker cooldownTracker;
    private final KubernetesRemediationExecutor executor;
    private final GitOpsPrService gitOpsPrService;
    private final IncidentService incidentService;
    private final AuditService auditService;
    private final SherlockMetricsService metricsService;

    public RemediationService(
            SherlockProperties properties,
            RemediationPolicyService policyService,
            CooldownTracker cooldownTracker,
            KubernetesRemediationExecutor executor,
            GitOpsPrService gitOpsPrService,
            IncidentService incidentService,
            AuditService auditService,
            SherlockMetricsService metricsService
    ) {
        this.properties = properties;
        this.policyService = policyService;
        this.cooldownTracker = cooldownTracker;
        this.executor = executor;
        this.gitOpsPrService = gitOpsPrService;
        this.incidentService = incidentService;
        this.auditService = auditService;
        this.metricsService = metricsService;
    }

    public RemediationAttempt remediate(Incident incident, String operator, boolean manualApprovalGranted) {
        DiagnosisResult diagnosis = incident.getDiagnosis();
        if (diagnosis == null) {
            throw new IllegalStateException("Incident " + incident.getId() + " must be diagnosed before remediation");
        }

        RemediationActionType action = selectAction(incident, diagnosis);
        String targetKind = resolveTargetKind(action, incident);
        String targetName = resolveTargetName(action, incident);

        if (action == RemediationActionType.NONE) {
            RemediationAttempt skipped = recordAttempt(
                    incident, action, RemediationAttemptStatus.SKIPPED_UNRECOVERABLE,
                    targetKind, targetName, "No action required: workload appears healthy", operator, null, null);
            incident.transitionTo(IncidentStatus.RESOLVED, "No active failure detected during diagnosis");
            incidentService.save(incident);
            return skipped;
        }

        if (action == RemediationActionType.REPORT_ONLY) {
            Optional<String> prUrl = gitOpsPrService.createRemediationPullRequest(
                    incident, diagnosis, diagnosis.llmSuggestedPatch());
            RemediationActionType recordedAction = prUrl.isPresent() ? RemediationActionType.CREATE_GITOPS_PR : action;
            RemediationAttempt escalated = recordAttempt(
                    incident,
                    recordedAction,
                    RemediationAttemptStatus.SKIPPED_UNRECOVERABLE,
                    targetKind,
                    targetName,
                    "Automated mutation avoided for non-recoverable configuration/image/scheduling issue: " + diagnosis.category(),
                    operator,
                    diagnosis.recommendedAction(),
                    prUrl.orElse(null)
            );
            incident.transitionTo(IncidentStatus.ESCALATED,
                    "Escalated (" + diagnosis.category() + "): " + diagnosis.recommendedAction());
            incidentService.save(incident);
            auditService.record(AuditEventType.INCIDENT_ESCALATED, operator, incident.getId(),
                    incident.getNamespace(), targetName, recordedAction.name(), "ESCALATED", diagnosis.rootCause());
            return escalated;
        }

        int executedCount = (int) incident.getRemediationAttempts().stream()
                .filter(a -> a.status() == RemediationAttemptStatus.EXECUTED || a.status() == RemediationAttemptStatus.FAILED)
                .count();
        if (executedCount >= properties.getRemediation().getMaxRetriesPerIncident()) {
            RemediationAttempt limitAttempt = recordAttempt(
                    incident, action, RemediationAttemptStatus.RETRY_LIMIT_REACHED,
                    targetKind, targetName,
                    "Retry limit reached (" + properties.getRemediation().getMaxRetriesPerIncident() + ")",
                    operator, null, null);
            incident.transitionTo(IncidentStatus.ESCALATED, "Max remediation retry limit reached; manual intervention required");
            incidentService.save(incident);
            metricsService.incrementRemediationFailure();
            auditService.record(AuditEventType.REMEDIATION_SKIPPED, operator, incident.getId(),
                    incident.getNamespace(), targetName, action.name(), "RETRY_LIMIT_REACHED", limitAttempt.reason());
            return limitAttempt;
        }

        String workloadKey = incident.getNamespace() + "/" + (targetName != null ? targetName : incident.getWorkloadName());
        Optional<Long> cooldownRemaining = cooldownTracker.remainingCooldownSeconds(
                workloadKey, properties.getRemediation().getCooldownSeconds());
        if (cooldownRemaining.isPresent() && !manualApprovalGranted) {
            RemediationAttempt cooldownAttempt = recordAttempt(
                    incident, action, RemediationAttemptStatus.COOLDOWN_ACTIVE,
                    targetKind, targetName,
                    "Cooldown active for " + workloadKey + " (" + cooldownRemaining.get() + "s remaining)",
                    operator, null, null);
            auditService.record(AuditEventType.REMEDIATION_SKIPPED, operator, incident.getId(),
                    incident.getNamespace(), targetName, action.name(), "COOLDOWN_ACTIVE", cooldownAttempt.reason());
            return cooldownAttempt;
        }

        PolicyDecision policy = policyService.evaluate(incident, diagnosis, action, manualApprovalGranted);
        if (!policy.allowed()) {
            RemediationAttempt denied = recordAttempt(
                    incident, action, RemediationAttemptStatus.BLOCKED_BY_POLICY,
                    targetKind, targetName, policy.reason(), operator, null, null);
            incident.transitionTo(IncidentStatus.ESCALATED, "Blocked by security policy: " + policy.reason());
            incidentService.save(incident);
            metricsService.incrementRemediationFailure();
            auditService.record(AuditEventType.POLICY_CHECK_DENIED, operator, incident.getId(),
                    incident.getNamespace(), targetName, action.name(), "DENIED", policy.reason());
            return denied;
        }

        if (policy.requiresApproval() && !manualApprovalGranted) {
            incident.requestApproval(action, policy.reason());
            incidentService.save(incident);
            RemediationAttempt awaiting = recordAttempt(
                    incident, action, RemediationAttemptStatus.AWAITING_APPROVAL,
                    targetKind, targetName, policy.reason(), operator, null, null);
            auditService.record(AuditEventType.APPROVAL_REQUESTED, operator, incident.getId(),
                    incident.getNamespace(), targetName, action.name(), "AWAITING_APPROVAL", policy.reason());
            return awaiting;
        }

        auditService.record(AuditEventType.POLICY_CHECK_PASSED, operator, incident.getId(),
                incident.getNamespace(), targetName, action.name(), "ALLOWED", policy.reason());

        incident.clearPendingApproval();
        incident.transitionTo(IncidentStatus.REMEDIATING, "Executing " + action + " on " + targetName);
        incidentService.save(incident);

        try {
            metricsService.incrementRemediationAttempt();
            String executionDetails = executeAction(action, incident, targetName);
            cooldownTracker.recordExecution(workloadKey);
            RemediationAttempt attempt = recordAttempt(
                    incident, action, RemediationAttemptStatus.EXECUTED,
                    targetKind, targetName, diagnosis.rootCause(), operator, executionDetails, null);
            auditService.record(AuditEventType.REMEDIATION_EXECUTED, operator, incident.getId(),
                    incident.getNamespace(), targetName, action.name(), "EXECUTED", executionDetails);
            log.info("Executed remediation incident={} action={} target={}/{}",
                    incident.getId(), action, incident.getNamespace(), targetName);
            return attempt;
        } catch (Exception ex) {
            metricsService.incrementRemediationFailure();
            RemediationAttempt failed = recordAttempt(
                    incident, action, RemediationAttemptStatus.FAILED,
                    targetKind, targetName, "Execution failed: " + ex.getMessage(), operator, ex.getMessage(), null);
            incident.transitionTo(IncidentStatus.FAILED, "Remediation execution failed: " + ex.getMessage());
            incidentService.save(incident);
            auditService.record(AuditEventType.REMEDIATION_FAILED, operator, incident.getId(),
                    incident.getNamespace(), targetName, action.name(), "FAILED", ex.getMessage());
            return failed;
        }
    }

    public RemediationActionType selectAction(Incident incident, DiagnosisResult diagnosis) {
        DiagnosisCategory category = diagnosis.category();
        boolean hasDeployment = incident.getDeploymentName() != null && !incident.getDeploymentName().isBlank();
        boolean hasPod = incident.getPodName() != null && !incident.getPodName().isBlank();

        return switch (category) {
            case HEALTHY_OR_UNKNOWN -> RemediationActionType.NONE;
            case OOM_KILLED, IMAGE_PULL_BACK_OFF, FAILED_SCHEDULING, CONFIG_ERROR -> RemediationActionType.REPORT_ONLY;
            case INSUFFICIENT_REPLICAS -> {
                if (hasDeployment && diagnosis.evidence() != null
                        && diagnosis.evidence().desiredReplicas() < resolveDesiredReplicas(incident)) {
                    yield RemediationActionType.SCALE_DEPLOYMENT_TO_DESIRED;
                }
                yield hasDeployment ? RemediationActionType.ROLLOUT_RESTART_DEPLOYMENT : RemediationActionType.REPORT_ONLY;
            }
            case CRASH_LOOP_BACK_OFF, EXCESSIVE_RESTARTS -> {
                if (hasDeployment) {
                    yield RemediationActionType.ROLLOUT_RESTART_DEPLOYMENT;
                }
                yield hasPod ? RemediationActionType.DELETE_FAILED_POD : RemediationActionType.REPORT_ONLY;
            }
            case UNHEALTHY_WORKLOAD -> {
                if (hasPod) {
                    yield RemediationActionType.DELETE_FAILED_POD;
                }
                yield hasDeployment ? RemediationActionType.ROLLOUT_RESTART_DEPLOYMENT : RemediationActionType.REPORT_ONLY;
            }
        };
    }

    private String executeAction(RemediationActionType action, Incident incident, String targetName) {
        String namespace = incident.getNamespace();
        return switch (action) {
            case ROLLOUT_RESTART_DEPLOYMENT -> executor.rolloutRestartDeployment(namespace, targetName);
            case DELETE_FAILED_POD -> executor.deletePod(namespace, targetName);
            case SCALE_DEPLOYMENT_TO_DESIRED -> {
                int targetReplicas = resolveDesiredReplicas(incident);
                yield executor.scaleDeployment(namespace, targetName, targetReplicas);
            }
            default -> "No Kubernetes mutation performed";
        };
    }

    private int resolveDesiredReplicas(Incident incident) {
        int configured = incident.getExpectedReplicas() != null && incident.getExpectedReplicas() > 0
                ? incident.getExpectedReplicas()
                : properties.getRemediation().getDefaultExpectedReplicas();
        return Math.min(configured, properties.getRemediation().getMaxAllowedReplicas());
    }

    private String resolveTargetKind(RemediationActionType action, Incident incident) {
        return switch (action) {
            case DELETE_FAILED_POD -> "Pod";
            case ROLLOUT_RESTART_DEPLOYMENT, SCALE_DEPLOYMENT_TO_DESIRED -> "Deployment";
            default -> incident.getWorkloadKind() != null ? incident.getWorkloadKind() : "Workload";
        };
    }

    private String resolveTargetName(RemediationActionType action, Incident incident) {
        return switch (action) {
            case DELETE_FAILED_POD -> incident.getPodName();
            case ROLLOUT_RESTART_DEPLOYMENT, SCALE_DEPLOYMENT_TO_DESIRED -> incident.getDeploymentName();
            default -> incident.getDeploymentName() != null ? incident.getDeploymentName() : incident.getPodName();
        };
    }

    private RemediationAttempt recordAttempt(
            Incident incident,
            RemediationActionType action,
            RemediationAttemptStatus status,
            String targetKind,
            String targetName,
            String reason,
            String operator,
            String details,
            String prUrl
    ) {
        RemediationAttempt attempt = new RemediationAttempt(
                "REM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                incident.getId(),
                action,
                status,
                targetKind,
                incident.getNamespace(),
                targetName,
                reason,
                operator != null ? operator : "sherlock-automator",
                Instant.now(),
                details,
                prUrl
        );
        incidentService.recordRemediationAttempt(incident, attempt);
        return attempt;
    }
}
