package com.sherlock.automator.audit;

import java.util.List;

public interface AuditEventRepository {
    AuditEvent save(AuditEvent event);

    List<AuditEvent> findRecent(int limit);

    List<AuditEvent> findByIncidentId(String incidentId);
}
