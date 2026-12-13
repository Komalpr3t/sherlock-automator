package com.sherlock.automator.incident;

import com.sherlock.automator.diagnosis.DiagnosisResult;
import com.sherlock.automator.remediation.RemediationActionType;
import com.sherlock.automator.remediation.RemediationAttempt;
import com.sherlock.automator.verification.VerificationResult;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Incident {

    private final String id;
    private final String dedupKey;
    private final String fingerprint;
    private final String alertName;
    private final IncidentSeverity severity;
    private final String cluster;
    private final String namespace;
    private String workloadKind;
    private String workloadName;
    private String podName;
    private String deploymentName;
    private String summary;
    private final Map<String, String> labels;
    private final Map<String, String> annotations;

    private final Instant createdAt;
    private Instant updatedAt;
    private Instant diagnosedAt;
    private Instant remediatedAt;
    private Instant verifiedAt;
    private Instant resolvedAt;

    private IncidentStatus status;
    private int occurrenceCount;
    private Integer expectedReplicas;
    private DiagnosisResult diagnosis;
    private RemediationActionType pendingApprovalAction;
    private String pendingApprovalReason;
    private final List<RemediationAttempt> remediationAttempts = new ArrayList<>();
    private VerificationResult verificationResult;
    private String outcomeMessage;

    public Incident(
            String id,
            String dedupKey,
            String fingerprint,
            String alertName,
            IncidentSeverity severity,
            String cluster,
            String namespace,
            String workloadKind,
            String workloadName,
            String podName,
            String deploymentName,
            String summary,
            Map<String, String> labels,
            Map<String, String> annotations
    ) {
        this.id = id;
        this.dedupKey = dedupKey;
        this.fingerprint = fingerprint;
        this.alertName = alertName;
        this.severity = severity;
        this.cluster = cluster;
        this.namespace = namespace;
        this.workloadKind = workloadKind;
        this.workloadName = workloadName;
        this.podName = podName;
        this.deploymentName = deploymentName;
        this.summary = summary;
        this.labels = labels != null ? new LinkedHashMap<>(labels) : new LinkedHashMap<>();
        this.annotations = annotations != null ? new LinkedHashMap<>(annotations) : new LinkedHashMap<>();
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
        this.status = IncidentStatus.OPEN;
        this.occurrenceCount = 1;
    }

    public synchronized void recordDuplicateOccurrence() {
        this.occurrenceCount++;
        this.updatedAt = Instant.now();
    }

    public synchronized void updateWorkloadResolution(String workloadKind, String workloadName, String deploymentName, Integer expectedReplicas) {
        if (workloadKind != null && !workloadKind.isBlank()) {
            this.workloadKind = workloadKind;
        }
        if (workloadName != null && !workloadName.isBlank()) {
            this.workloadName = workloadName;
        }
        if (deploymentName != null && !deploymentName.isBlank()) {
            this.deploymentName = deploymentName;
        }
        if (expectedReplicas != null && expectedReplicas > 0) {
            this.expectedReplicas = expectedReplicas;
        }
        this.updatedAt = Instant.now();
    }

    public synchronized void transitionTo(IncidentStatus newStatus, String outcomeMessage) {
        this.status = newStatus;
        this.updatedAt = Instant.now();
        if (outcomeMessage != null && !outcomeMessage.isBlank()) {
            this.outcomeMessage = outcomeMessage;
        }
        if (newStatus == IncidentStatus.RESOLVED) {
            this.resolvedAt = this.updatedAt;
        }
    }

    public synchronized void recordDiagnosis(DiagnosisResult diagnosis) {
        this.diagnosis = diagnosis;
        this.diagnosedAt = Instant.now();
        this.updatedAt = this.diagnosedAt;
        this.status = IncidentStatus.DIAGNOSED;
    }

    public synchronized void requestApproval(RemediationActionType actionType, String reason) {
        this.pendingApprovalAction = actionType;
        this.pendingApprovalReason = reason;
        this.status = IncidentStatus.AWAITING_APPROVAL;
        this.updatedAt = Instant.now();
    }

    public synchronized void clearPendingApproval() {
        this.pendingApprovalAction = null;
        this.pendingApprovalReason = null;
        this.updatedAt = Instant.now();
    }

    public synchronized void addRemediationAttempt(RemediationAttempt attempt) {
        this.remediationAttempts.add(attempt);
        this.remediatedAt = Instant.now();
        this.updatedAt = this.remediatedAt;
    }

    public synchronized void recordVerification(VerificationResult result, boolean resolved) {
        this.verificationResult = result;
        this.verifiedAt = Instant.now();
        this.updatedAt = this.verifiedAt;
        this.outcomeMessage = result.message();
        if (resolved) {
            this.status = IncidentStatus.RESOLVED;
            this.resolvedAt = this.verifiedAt;
        } else {
            this.status = IncidentStatus.FAILED;
        }
    }

    public String getId() { return id; }
    public String getDedupKey() { return dedupKey; }
    public String getFingerprint() { return fingerprint; }
    public String getAlertName() { return alertName; }
    public IncidentSeverity getSeverity() { return severity; }
    public String getCluster() { return cluster; }
    public String getNamespace() { return namespace; }
    public synchronized String getWorkloadKind() { return workloadKind; }
    public synchronized String getWorkloadName() { return workloadName; }
    public synchronized String getPodName() { return podName; }
    public synchronized String getDeploymentName() { return deploymentName; }
    public String getSummary() { return summary; }
    public Map<String, String> getLabels() { return Collections.unmodifiableMap(labels); }
    public Map<String, String> getAnnotations() { return Collections.unmodifiableMap(annotations); }
    public Instant getCreatedAt() { return createdAt; }
    public synchronized Instant getUpdatedAt() { return updatedAt; }
    public synchronized Instant getDiagnosedAt() { return diagnosedAt; }
    public synchronized Instant getRemediatedAt() { return remediatedAt; }
    public synchronized Instant getVerifiedAt() { return verifiedAt; }
    public synchronized Instant getResolvedAt() { return resolvedAt; }
    public synchronized IncidentStatus getStatus() { return status; }
    public synchronized int getOccurrenceCount() { return occurrenceCount; }
    public synchronized Integer getExpectedReplicas() { return expectedReplicas; }
    public synchronized DiagnosisResult getDiagnosis() { return diagnosis; }
    public synchronized RemediationActionType getPendingApprovalAction() { return pendingApprovalAction; }
    public synchronized String getPendingApprovalReason() { return pendingApprovalReason; }
    public synchronized List<RemediationAttempt> getRemediationAttempts() { return List.copyOf(remediationAttempts); }
    public synchronized VerificationResult getVerificationResult() { return verificationResult; }
    public synchronized String getOutcomeMessage() { return outcomeMessage; }
}
