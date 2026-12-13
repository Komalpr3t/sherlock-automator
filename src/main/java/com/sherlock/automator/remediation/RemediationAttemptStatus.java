package com.sherlock.automator.remediation;

public enum RemediationAttemptStatus {
    EXECUTED,
    BLOCKED_BY_POLICY,
    COOLDOWN_ACTIVE,
    RETRY_LIMIT_REACHED,
    AWAITING_APPROVAL,
    REJECTED,
    SKIPPED_UNRECOVERABLE,
    FAILED
}
