package com.sherlock.automator.incident;

import com.sherlock.automator.audit.AuditEventType;
import com.sherlock.automator.audit.AuditService;
import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.diagnosis.DiagnosisResult;
import com.sherlock.automator.diagnosis.DiagnosisService;
import com.sherlock.automator.remediation.RemediationAttempt;
import com.sherlock.automator.remediation.RemediationAttemptStatus;
import com.sherlock.automator.remediation.RemediationService;
import com.sherlock.automator.verification.RecoveryVerificationService;
import com.sherlock.automator.verification.VerificationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class IncidentWorkflowOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(IncidentWorkflowOrchestrator.class);

    private final IncidentService incidentService;
    private final DiagnosisService diagnosisService;
    private final RemediationService remediationService;
    private final RecoveryVerificationService verificationService;
    private final AuditService auditService;
    private final SherlockProperties properties;

    public IncidentWorkflowOrchestrator(
            IncidentService incidentService,
            DiagnosisService diagnosisService,
            RemediationService remediationService,
            RecoveryVerificationService verificationService,
            AuditService auditService,
            SherlockProperties properties
    ) {
        this.incidentService = incidentService;
        this.diagnosisService = diagnosisService;
        this.remediationService = remediationService;
        this.verificationService = verificationService;
        this.auditService = auditService;
        this.properties = properties;
    }

    @Async("sherlockWorkflowExecutor")
    public void processIncidentAsync(String incidentId) {
        try (MDC.MDCCloseable ignored = MDC.putCloseable("incidentId", incidentId)) {
            processIncidentSync(incidentId);
        } catch (Exception ex) {
            log.error("Async incident pipeline failed for {}: {}", incidentId, ex.getMessage(), ex);
        }
    }

    public Incident processIncidentSync(String incidentId) {
        Incident incident = incidentService.getById(incidentId);
        DiagnosisResult diagnosis = diagnosisService.diagnose(incident);

        if (!properties.getRemediation().isAutoRemediate()) {
            if (diagnosis.autoRemediable()) {
                incident.transitionTo(IncidentStatus.AWAITING_APPROVAL,
                        "Auto-remediation disabled; awaiting manual operator trigger");
                incidentService.save(incident);
            }
            return incident;
        }

        RemediationAttempt attempt = remediationService.remediate(incident, "sherlock-automator", false);
        if (attempt.status() == RemediationAttemptStatus.EXECUTED) {
            verificationService.verifyWithPolling(incident);
        }
        return incident;
    }

    public Incident approveAndExecute(String incidentId, String operator, String comment) {
        Incident incident = incidentService.getById(incidentId);
        if (incident.getStatus() != IncidentStatus.AWAITING_APPROVAL) {
            throw new IllegalStateException("Incident " + incidentId + " is not awaiting approval (status=" + incident.getStatus() + ")");
        }
        auditService.record(AuditEventType.APPROVAL_GRANTED, operator, incidentId,
                incident.getNamespace(), incident.getWorkloadName(),
                String.valueOf(incident.getPendingApprovalAction()), "APPROVED",
                comment != null ? comment : "Manual approval granted");

        RemediationAttempt attempt = remediationService.remediate(incident, operator, true);
        if (attempt.status() == RemediationAttemptStatus.EXECUTED) {
            verificationService.verifyWithPolling(incident);
        }
        return incident;
    }

    public Incident rejectPendingApproval(String incidentId, String operator, String comment) {
        Incident incident = incidentService.getById(incidentId);
        if (incident.getStatus() != IncidentStatus.AWAITING_APPROVAL) {
            throw new IllegalStateException("Incident " + incidentId + " is not awaiting approval (status=" + incident.getStatus() + ")");
        }
        String actionName = String.valueOf(incident.getPendingApprovalAction());
        incident.clearPendingApproval();
        incident.transitionTo(IncidentStatus.ESCALATED,
                "Manual approval rejected by " + operator + (comment != null ? ": " + comment : ""));
        incidentService.save(incident);
        auditService.record(AuditEventType.APPROVAL_REJECTED, operator, incidentId,
                incident.getNamespace(), incident.getWorkloadName(), actionName, "REJECTED",
                comment != null ? comment : "Rejected by operator");
        return incident;
    }

    public VerificationResult verifyManually(String incidentId) {
        Incident incident = incidentService.getById(incidentId);
        return verificationService.verifyOnce(incident);
    }
}
