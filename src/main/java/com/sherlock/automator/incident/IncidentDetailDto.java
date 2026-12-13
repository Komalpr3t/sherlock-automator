package com.sherlock.automator.incident;

import com.sherlock.automator.diagnosis.DiagnosisResult;
import com.sherlock.automator.remediation.RemediationActionType;
import com.sherlock.automator.remediation.RemediationAttempt;
import com.sherlock.automator.verification.VerificationResult;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record IncidentDetailDto(
        String id,
        String dedupKey,
        String fingerprint,
        String alertName,
        IncidentSeverity severity,
        IncidentStatus status,
        String cluster,
        String namespace,
        String workloadKind,
        String workloadName,
        String podName,
        String deploymentName,
        String summary,
        int occurrenceCount,
        Integer expectedReplicas,
        RemediationActionType pendingApprovalAction,
        String pendingApprovalReason,
        DiagnosisResult diagnosis,
        List<RemediationAttempt> remediationAttempts,
        VerificationResult verificationResult,
        String outcomeMessage,
        Map<String, String> labels,
        Map<String, String> annotations,
        Instant createdAt,
        Instant updatedAt,
        Instant diagnosedAt,
        Instant remediatedAt,
        Instant verifiedAt,
        Instant resolvedAt
) {
    public static IncidentDetailDto from(Incident i) {
        return new IncidentDetailDto(
                i.getId(),
                i.getDedupKey(),
                i.getFingerprint(),
                i.getAlertName(),
                i.getSeverity(),
                i.getStatus(),
                i.getCluster(),
                i.getNamespace(),
                i.getWorkloadKind(),
                i.getWorkloadName(),
                i.getPodName(),
                i.getDeploymentName(),
                i.getSummary(),
                i.getOccurrenceCount(),
                i.getExpectedReplicas(),
                i.getPendingApprovalAction(),
                i.getPendingApprovalReason(),
                i.getDiagnosis(),
                i.getRemediationAttempts(),
                i.getVerificationResult(),
                i.getOutcomeMessage(),
                i.getLabels(),
                i.getAnnotations(),
                i.getCreatedAt(),
                i.getUpdatedAt(),
                i.getDiagnosedAt(),
                i.getRemediatedAt(),
                i.getVerifiedAt(),
                i.getResolvedAt()
        );
    }
}
