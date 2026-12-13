package com.sherlock.automator.incident;

import com.sherlock.automator.audit.AuditEventType;
import com.sherlock.automator.audit.AuditService;
import com.sherlock.automator.configuration.ResourceNotFoundException;
import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.diagnosis.DiagnosisResult;
import com.sherlock.automator.remediation.RemediationAttempt;
import com.sherlock.automator.verification.VerificationResult;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class IncidentService {

    private final IncidentRepository repository;
    private final AuditService auditService;
    private final SherlockProperties properties;

    public IncidentService(
            IncidentRepository repository,
            AuditService auditService,
            SherlockProperties properties
    ) {
        this.repository = repository;
        this.auditService = auditService;
        this.properties = properties;
    }

    public IncidentCreationResult createOrDeduplicate(
            String dedupKey,
            String fingerprint,
            String alertName,
            IncidentSeverity severity,
            String cluster,
            String namespace,
            String workloadKind,
            String workloadName,
            String podName,
            String deploymentName,
            String summary,
            Map<String, String> labels,
            Map<String, String> annotations
    ) {
        Optional<Incident> existingOpt = repository.findActiveByDedupKey(dedupKey);
        if (existingOpt.isPresent()) {
            Incident existing = existingOpt.get();
            long ageSeconds = Duration.between(existing.getUpdatedAt(), Instant.now()).getSeconds();
            if (ageSeconds <= properties.getDeduplicationWindowSeconds() || existing.getStatus().isActive()) {
                existing.recordDuplicateOccurrence();
                repository.save(existing);
                auditService.record(
                        AuditEventType.ALERT_DEDUPLICATED,
                        "alertmanager",
                        existing.getId(),
                        namespace,
                        workloadName,
                        alertName,
                        "DEDUPLICATED",
                        "Merged duplicate alert occurrence #" + existing.getOccurrenceCount()
                );
                return new IncidentCreationResult(existing, false);
            }
        }

        String id = "INC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Incident incident = new Incident(
                id,
                dedupKey,
                fingerprint,
                alertName,
                severity,
                cluster,
                namespace,
                workloadKind,
                workloadName,
                podName,
                deploymentName,
                summary,
                labels,
                annotations
        );
        repository.save(incident);
        auditService.record(
                AuditEventType.INCIDENT_CREATED,
                "alertmanager",
                incident.getId(),
                namespace,
                workloadName,
                alertName,
                "OPEN",
                summary
        );
        return new IncidentCreationResult(incident, true);
    }

    public Optional<Incident> findActiveByDedupKey(String dedupKey) {
        return repository.findActiveByDedupKey(dedupKey);
    }

    public Incident getById(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Incident not found: " + id));
    }

    public List<Incident> listAll(IncidentStatus statusFilter, String namespaceFilter) {
        return repository.findAll().stream()
                .filter(i -> statusFilter == null || i.getStatus() == statusFilter)
                .filter(i -> namespaceFilter == null || namespaceFilter.isBlank() || namespaceFilter.equalsIgnoreCase(i.getNamespace()))
                .toList();
    }

    public Incident save(Incident incident) {
        return repository.save(incident);
    }

    public void recordDiagnosis(Incident incident, DiagnosisResult diagnosis) {
        incident.recordDiagnosis(diagnosis);
        repository.save(incident);
    }

    public void recordRemediationAttempt(Incident incident, RemediationAttempt attempt) {
        incident.addRemediationAttempt(attempt);
        repository.save(incident);
    }

    public void recordVerification(Incident incident, VerificationResult result, boolean resolved) {
        incident.recordVerification(result, resolved);
        repository.save(incident);
    }

    public record IncidentCreationResult(Incident incident, boolean createdNew) {
    }
}
