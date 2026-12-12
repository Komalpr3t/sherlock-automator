package com.sherlock.automator.audit;

import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

@Repository
public class InMemoryAuditEventRepository implements AuditEventRepository {

    private static final int MAX_EVENTS = 2000;
    private final Deque<AuditEvent> events = new ConcurrentLinkedDeque<>();

    @Override
    public AuditEvent save(AuditEvent event) {
        events.addFirst(event);
        while (events.size() > MAX_EVENTS) {
            events.pollLast();
        }
        return event;
    }

    @Override
    public List<AuditEvent> findRecent(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_EVENTS));
        List<AuditEvent> result = new ArrayList<>(safeLimit);
        for (AuditEvent event : events) {
            result.add(event);
            if (result.size() >= safeLimit) {
                break;
            }
        }
        return result;
    }

    @Override
    public List<AuditEvent> findByIncidentId(String incidentId) {
        return events.stream()
                .filter(e -> incidentId != null && incidentId.equals(e.incidentId()))
                .toList();
    }
}
