package com.sherlock.automator.alert;

import com.sherlock.automator.audit.AuditService;
import com.sherlock.automator.audit.InMemoryAuditEventRepository;
import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.incident.IncidentService;
import com.sherlock.automator.incident.IncidentWorkflowOrchestrator;
import com.sherlock.automator.incident.InMemoryIncidentRepository;
import com.sherlock.automator.monitoring.SherlockMetricsService;
import com.sherlock.automator.security.ResourceNameValidator;
import com.sherlock.automator.verification.RecoveryVerificationService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AlertIngestionServiceTest {

    @Mock
    private IncidentWorkflowOrchestrator orchestrator;

    @Mock
    private RecoveryVerificationService verificationService;

    private IncidentService incidentService;
    private AlertIngestionService ingestionService;

    @BeforeEach
    void setUp() {
        SherlockProperties props = new SherlockProperties();
        InMemoryIncidentRepository repo = new InMemoryIncidentRepository();
        AuditService auditService = new AuditService(new InMemoryAuditEventRepository());
        incidentService = new IncidentService(repo, auditService, props);
        SherlockMetricsService metrics = new SherlockMetricsService(new SimpleMeterRegistry(), repo);

        ingestionService = new AlertIngestionService(
                props,
                new ResourceNameValidator(),
                incidentService,
                orchestrator,
                verificationService,
                auditService,
                metrics
        );
    }

    @Test
    void ingestsValidFiringAlertAndDeduplicatesSubsequentAlerts() {
        AlertItemDto alert = new AlertItemDto(
                "firing",
                Map.of("alertname", "PodCrashed", "namespace", "default", "pod", "web-app-1", "deployment", "web-app", "severity", "critical"),
                Map.of("summary", "Pod web-app-1 is crashing"),
                null, null, null, "fp-123"
        );
        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload(
                "sherlock-webhook", "firing", List.of(alert), Map.of(), Map.of(), Map.of(), null, "gk-1"
        );

        AlertIngestionResult first = ingestionService.ingest(payload, false);
        assertThat(first.createdIncidents()).isEqualTo(1);
        assertThat(first.deduplicatedIncidents()).isEqualTo(0);
        assertThat(first.incidentIds()).hasSize(1);

        AlertIngestionResult second = ingestionService.ingest(payload, false);
        assertThat(second.createdIncidents()).isEqualTo(0);
        assertThat(second.deduplicatedIncidents()).isEqualTo(1);
        assertThat(second.incidentIds()).containsExactlyElementsOf(first.incidentIds());

        var stored = incidentService.getById(first.incidentIds().get(0));
        assertThat(stored.getOccurrenceCount()).isEqualTo(2);
        verify(orchestrator, times(1)).processIncidentAsync(anyString());
    }

    @Test
    void handlesResolvedAlertByTriggeringVerificationOnActiveIncident() {
        AlertItemDto firing = new AlertItemDto(
                null,
                Map.of("alertname", "PodCrashed", "namespace", "default", "pod", "web-1", "deployment", "web"),
                Map.of(), null, null, null, "fp-res"
        );
        ingestionService.ingest(new AlertmanagerWebhookPayload(null, null, List.of(firing), null, null, null, null, null), false);

        AlertItemDto resolved = new AlertItemDto(
                "resolved",
                Map.of("alertname", "PodCrashed", "namespace", "default", "pod", "web-1", "deployment", "web"),
                Map.of(), null, null, null, "fp-res"
        );
        AlertIngestionResult result = ingestionService.ingest(
                new AlertmanagerWebhookPayload("sherlock", "resolved", List.of(resolved), null, null, null, null, null), false
        );

        assertThat(result.resolvedAlertsHandled()).isEqualTo(1);
        verify(verificationService, times(1)).verifyOnce(any());
    }

    @Test
    void rejectsInvalidKubernetesNamespaceIdentifier() {
        AlertItemDto badAlert = new AlertItemDto(
                "firing",
                Map.of("alertname", "PodCrashed", "namespace", "INVALID_NS!", "pod", "web-1"),
                Map.of(), null, null, null, null
        );
        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload(
                "sherlock", "firing", List.of(badAlert), null, null, null, null, null
        );

        assertThatThrownBy(() -> ingestionService.ingest(payload, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid Kubernetes identifier");
    }
}
