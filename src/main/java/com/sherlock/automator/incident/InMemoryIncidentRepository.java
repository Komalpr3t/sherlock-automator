package com.sherlock.automator.incident;

import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class InMemoryIncidentRepository implements IncidentRepository {

    private final Map<String, Incident> incidents = new ConcurrentHashMap<>();

    @Override
    public Incident save(Incident incident) {
        incidents.put(incident.getId(), incident);
        return incident;
    }

    @Override
    public Optional<Incident> findById(String id) {
        return Optional.ofNullable(incidents.get(id));
    }

    @Override
    public Optional<Incident> findActiveByDedupKey(String dedupKey) {
        if (dedupKey == null || dedupKey.isBlank()) {
            return Optional.empty();
        }
        return incidents.values().stream()
                .filter(i -> i.getStatus().isActive())
                .filter(i -> dedupKey.equals(i.getDedupKey()))
                .max(Comparator.comparing(Incident::getCreatedAt));
    }

    @Override
    public List<Incident> findAll() {
        return incidents.values().stream()
                .sorted(Comparator.comparing(Incident::getCreatedAt).reversed())
                .toList();
    }
}
