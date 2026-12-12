package com.sherlock.automator.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class AuditService {

    private static final Logger auditLog = LoggerFactory.getLogger("SHERLOCK_AUDIT");
    private final AuditEventRepository repository;

    public AuditService(AuditEventRepository repository) {
        this.repository = repository;
    }

    public AuditEvent record(
            AuditEventType eventType,
            String actor,
            String incidentId,
            String namespace,
            String workload,
            String action,
            String outcome,
            String details
    ) {
        AuditEvent event = new AuditEvent(
                "AUD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                Instant.now(),
                eventType,
                actor != null ? actor : "system",
                incidentId,
                namespace,
                workload,
                action,
                outcome,
                details
        );
        repository.save(event);
        auditLog.info("AUDIT eventType={} actor={} incidentId={} namespace={} workload={} action={} outcome={} details={}",
                event.eventType(), event.actor(), event.incidentId(), event.namespace(),
                event.workload(), event.action(), event.outcome(), event.details());
        return event;
    }

    public List<AuditEvent> getRecentEvents(int limit) {
        return repository.findRecent(limit);
    }

    public List<AuditEvent> getEventsForIncident(String incidentId) {
        return repository.findByIncidentId(incidentId);
    }
}
