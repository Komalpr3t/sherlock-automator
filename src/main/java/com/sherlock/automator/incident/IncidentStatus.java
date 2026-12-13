package com.sherlock.automator.incident;

public enum IncidentStatus {
    OPEN,
    DIAGNOSING,
    DIAGNOSED,
    AWAITING_APPROVAL,
    REMEDIATING,
    VERIFYING,
    RESOLVED,
    FAILED,
    ESCALATED;

    public boolean isTerminal() {
        return this == RESOLVED || this == FAILED || this == ESCALATED;
    }

    public boolean isActive() {
        return !isTerminal();
    }
}
