package com.sherlock.automator.remediation;

import java.time.Instant;

public record RemediationAttempt(
        String attemptId,
        String incidentId,
        RemediationActionType actionType,
        RemediationAttemptStatus status,
        String targetKind,
        String targetNamespace,
        String targetName,
        String reason,
        String operator,
        Instant executedAt,
        String details,
        String gitOpsPrUrl
) {
}
