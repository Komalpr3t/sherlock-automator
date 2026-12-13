package com.sherlock.automator.verification;

import com.sherlock.automator.TestFixtures;
import com.sherlock.automator.audit.AuditService;
import com.sherlock.automator.audit.InMemoryAuditEventRepository;
import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.diagnosis.DiagnosisCategory;
import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.incident.IncidentService;
import com.sherlock.automator.incident.IncidentStatus;
import com.sherlock.automator.incident.InMemoryIncidentRepository;
import com.sherlock.automator.kubernetes.KubernetesWorkloadInspector;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;
import com.sherlock.automator.monitoring.SherlockMetricsService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecoveryVerificationServiceTest {

    @Mock
    private KubernetesWorkloadInspector workloadInspector;

    private SherlockProperties properties;
    private IncidentService incidentService;
    private RecoveryVerificationService verificationService;

    @BeforeEach
    void setUp() {
        properties = new SherlockProperties();
        properties.getVerification().setInitialDelayMillis(0);
        properties.getVerification().setPollIntervalMillis(10);
        properties.getVerification().setMaxAttempts(2);

        InMemoryIncidentRepository repo = new InMemoryIncidentRepository();
        AuditService auditService = new AuditService(new InMemoryAuditEventRepository());
        incidentService = new IncidentService(repo, auditService, properties);

        verificationService = new RecoveryVerificationService(
                workloadInspector,
                properties,
                incidentService,
                auditService,
                new SherlockMetricsService(new SimpleMeterRegistry(), repo)
        );
    }

    @Test
    void marksIncidentResolvedOnlyWhenPodsReadyAndDeploymentAvailable() {
        Incident incident = TestFixtures.sampleIncident("INC-20", "default", "web-1", "web");
        incidentService.recordDiagnosis(incident, TestFixtures.sampleDiagnosis(DiagnosisCategory.CRASH_LOOP_BACK_OFF, true));

        when(workloadInspector.inspectWorkload("default", "web-1", "web"))
                .thenReturn(TestFixtures.healthySnapshot("default", "web-2", "web", 2));

        VerificationResult result = verificationService.verifyWithPolling(incident);

        assertThat(result.status()).isEqualTo(VerificationStatus.VERIFIED_HEALTHY);
        assertThat(result.podReady()).isTrue();
        assertThat(result.deploymentAvailable()).isTrue();
        assertThat(result.failureCleared()).isTrue();
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.RESOLVED);
        assertThat(incident.getResolvedAt()).isNotNull();
    }

    @Test
    void marksIncidentFailedWhenWorkloadRemainsUnhealthyAfterRemediation() {
        Incident incident = TestFixtures.sampleIncident("INC-21", "default", "web-1", "web");
        incidentService.recordDiagnosis(incident, TestFixtures.sampleDiagnosis(DiagnosisCategory.CRASH_LOOP_BACK_OFF, true));

        when(workloadInspector.inspectWorkload("default", "web-1", "web"))
                .thenReturn(TestFixtures.crashLoopSnapshot("default", "web-1", "web"));

        VerificationResult result = verificationService.verifyWithPolling(incident);

        assertThat(result.status()).isEqualTo(VerificationStatus.FAILED_TIMEOUT);
        assertThat(result.podReady()).isFalse();
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.FAILED);
        assertThat(incident.getResolvedAt()).isNull();
    }

    @Test
    void marksIncidentFailedWhenClusterUnreachableDuringVerification() {
        Incident incident = TestFixtures.sampleIncident("INC-22", "default", "web-1", "web");
        incidentService.recordDiagnosis(incident, TestFixtures.sampleDiagnosis(DiagnosisCategory.CRASH_LOOP_BACK_OFF, true));

        WorkloadSnapshot unreachable = new WorkloadSnapshot(
                "default", "web-1", "web", null, List.of(), null, List.of(),
                Instant.now(), false, "Connection refused"
        );
        when(workloadInspector.inspectWorkload("default", "web-1", "web")).thenReturn(unreachable);

        VerificationResult result = verificationService.verifyOnce(incident);

        assertThat(result.status()).isEqualTo(VerificationStatus.STILL_UNHEALTHY);
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.FAILED);
    }
}
