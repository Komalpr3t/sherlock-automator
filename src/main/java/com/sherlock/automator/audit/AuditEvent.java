package com.sherlock.automator.audit;

import java.time.Instant;

public record AuditEvent(
        String id,
        Instant timestamp,
        AuditEventType eventType,
        String actor,
        String incidentId,
        String namespace,
        String workload,
        String action,
        String outcome,
        String details
) {
}
