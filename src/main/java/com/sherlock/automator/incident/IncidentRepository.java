package com.sherlock.automator.incident;

import java.util.List;
import java.util.Optional;

public interface IncidentRepository {
    Incident save(Incident incident);

    Optional<Incident> findById(String id);

    Optional<Incident> findActiveByDedupKey(String dedupKey);

    List<Incident> findAll();
}
