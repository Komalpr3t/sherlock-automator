package com.sherlock.automator.incident;

import com.sherlock.automator.diagnosis.DiagnosisCategory;

import java.time.Instant;

public record IncidentSummaryDto(
        String id,
        String alertName,
        IncidentSeverity severity,
        IncidentStatus status,
        String cluster,
        String namespace,
        String workloadKind,
        String workloadName,
        String podName,
        String deploymentName,
        DiagnosisCategory diagnosisCategory,
        int occurrenceCount,
        int remediationAttemptCount,
        String outcomeMessage,
        Instant createdAt,
        Instant updatedAt,
        Instant resolvedAt
) {
    public static IncidentSummaryDto from(Incident incident) {
        return new IncidentSummaryDto(
                incident.getId(),
                incident.getAlertName(),
                incident.getSeverity(),
                incident.getStatus(),
                incident.getCluster(),
                incident.getNamespace(),
                incident.getWorkloadKind(),
                incident.getWorkloadName(),
                incident.getPodName(),
                incident.getDeploymentName(),
                incident.getDiagnosis() != null ? incident.getDiagnosis().category() : null,
                incident.getOccurrenceCount(),
                incident.getRemediationAttempts().size(),
                incident.getOutcomeMessage(),
                incident.getCreatedAt(),
                incident.getUpdatedAt(),
                incident.getResolvedAt()
        );
    }
}
