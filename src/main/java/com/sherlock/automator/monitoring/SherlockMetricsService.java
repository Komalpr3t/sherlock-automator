package com.sherlock.automator.monitoring;

import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.incident.IncidentRepository;
import com.sherlock.automator.incident.IncidentStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;

@Service
public class SherlockMetricsService {

    private final Counter alertsReceivedCounter;
    private final Counter alertsDeduplicatedCounter;
    private final Counter remediationAttemptCounter;
    private final Counter remediationFailureCounter;
    private final Counter verificationSuccessCounter;
    private final Counter verificationFailureCounter;

    public SherlockMetricsService(MeterRegistry registry, IncidentRepository incidentRepository) {
        this.alertsReceivedCounter = Counter.builder("sherlock.alerts.received")
                .description("Total alerts received from Prometheus Alertmanager")
                .register(registry);
        this.alertsDeduplicatedCounter = Counter.builder("sherlock.alerts.deduplicated")
                .description("Total alerts merged as duplicates")
                .register(registry);
        this.remediationAttemptCounter = Counter.builder("sherlock.remediations.attempts")
                .description("Total remediation attempts executed")
                .register(registry);
        this.remediationFailureCounter = Counter.builder("sherlock.remediations.failures")
                .description("Total failed or blocked remediation attempts")
                .register(registry);
        this.verificationSuccessCounter = Counter.builder("sherlock.verifications.passed")
                .description("Total recovery verifications that confirmed healthy workload")
                .register(registry);
        this.verificationFailureCounter = Counter.builder("sherlock.verifications.failed")
                .description("Total recovery verifications that failed")
                .register(registry);

        Gauge.builder("sherlock.incidents.total", incidentRepository, repo -> repo.findAll().size())
                .description("Total tracked incidents")
                .register(registry);
        Gauge.builder("sherlock.incidents.active", incidentRepository, repo -> repo.findAll().stream()
                        .filter(i -> i.getStatus().isActive()).count())
                .description("Currently active incidents")
                .register(registry);
        Gauge.builder("sherlock.incidents.resolved", incidentRepository, repo -> repo.findAll().stream()
                        .filter(i -> i.getStatus() == IncidentStatus.RESOLVED).count())
                .description("Total resolved incidents")
                .register(registry);
        Gauge.builder("sherlock.incidents.failed", incidentRepository, repo -> repo.findAll().stream()
                        .filter(i -> i.getStatus() == IncidentStatus.FAILED).count())
                .description("Total failed incidents")
                .register(registry);
    }

    public void incrementAlertsReceived() { alertsReceivedCounter.increment(); }
    public void incrementAlertsDeduplicated() { alertsDeduplicatedCounter.increment(); }
    public void incrementRemediationAttempt() { remediationAttemptCounter.increment(); }
    public void incrementRemediationFailure() { remediationFailureCounter.increment(); }
    public void incrementVerificationSuccess() { verificationSuccessCounter.increment(); }
    public void incrementVerificationFailure() { verificationFailureCounter.increment(); }
}
