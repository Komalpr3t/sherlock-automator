package com.sherlock.automator.remediation;

import com.sherlock.automator.TestFixtures;
import com.sherlock.automator.audit.AuditService;
import com.sherlock.automator.audit.InMemoryAuditEventRepository;
import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.diagnosis.DiagnosisCategory;
import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.incident.IncidentService;
import com.sherlock.automator.incident.IncidentStatus;
import com.sherlock.automator.incident.InMemoryIncidentRepository;
import com.sherlock.automator.kubernetes.KubernetesRemediationExecutor;
import com.sherlock.automator.monitoring.SherlockMetricsService;
import com.sherlock.automator.security.RemediationPolicyService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RemediationServiceTest {

    @Mock
    private KubernetesRemediationExecutor executor;

    @Mock
    private GitOpsPrService gitOpsPrService;

    private SherlockProperties properties;
    private IncidentService incidentService;
    private CooldownTracker cooldownTracker;
    private RemediationService remediationService;

    @BeforeEach
    void setUp() {
        properties = new SherlockProperties();
        properties.getRemediation().setMaxRetriesPerIncident(2);
        properties.getRemediation().setCooldownSeconds(120);

        InMemoryIncidentRepository repo = new InMemoryIncidentRepository();
        AuditService auditService = new AuditService(new InMemoryAuditEventRepository());
        incidentService = new IncidentService(repo, auditService, propsWith(properties));
        cooldownTracker = new CooldownTracker();

        remediationService = new RemediationService(
                properties,
                new RemediationPolicyService(properties),
                cooldownTracker,
                executor,
                gitOpsPrService,
                incidentService,
                auditService,
                new SherlockMetricsService(new SimpleMeterRegistry(), repo)
        );
    }

    private SherlockProperties propsWith(SherlockProperties p) {
        return p;
    }

    @Test
    void executesRolloutRestartWhenEligible() {
        Incident incident = TestFixtures.sampleIncident("INC-10", "default", "web-1", "web");
        incidentService.recordDiagnosis(incident, TestFixtures.sampleDiagnosis(DiagnosisCategory.CRASH_LOOP_BACK_OFF, true));
        when(executor.rolloutRestartDeployment("default", "web")).thenReturn("Patched deployment default/web");

        RemediationAttempt attempt = remediationService.remediate(incident, "sherlock-automator", false);

        assertThat(attempt.status()).isEqualTo(RemediationAttemptStatus.EXECUTED);
        assertThat(attempt.actionType()).isEqualTo(RemediationActionType.ROLLOUT_RESTART_DEPLOYMENT);
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.REMEDIATING);
        verify(executor).rolloutRestartDeployment("default", "web");
    }

    @Test
    void blocksProtectedNamespaceKubeSystem() {
        Incident incident = TestFixtures.sampleIncident("INC-11", "kube-system", "coredns-1", "coredns");
        incidentService.recordDiagnosis(incident, TestFixtures.sampleDiagnosis(DiagnosisCategory.CRASH_LOOP_BACK_OFF, true));

        RemediationAttempt attempt = remediationService.remediate(incident, "sherlock-automator", false);

        assertThat(attempt.status()).isEqualTo(RemediationAttemptStatus.BLOCKED_BY_POLICY);
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.ESCALATED);
        verify(executor, never()).rolloutRestartDeployment(anyString(), anyString());
    }

    @Test
    void blocksProtectedWorkloadSherlockAutomator() {
        Incident incident = TestFixtures.sampleIncident("INC-12", "default", "sherlock-1", "sherlock-automator");
        incidentService.recordDiagnosis(incident, TestFixtures.sampleDiagnosis(DiagnosisCategory.CRASH_LOOP_BACK_OFF, true));

        RemediationAttempt attempt = remediationService.remediate(incident, "sherlock-automator", false);

        assertThat(attempt.status()).isEqualTo(RemediationAttemptStatus.BLOCKED_BY_POLICY);
        verify(executor, never()).rolloutRestartDeployment(anyString(), anyString());
    }

    @Test
    void enforcesCooldownBetweenRemediationsForSameWorkload() {
        Incident first = TestFixtures.sampleIncident("INC-13", "default", "api-1", "api");
        incidentService.recordDiagnosis(first, TestFixtures.sampleDiagnosis(DiagnosisCategory.CRASH_LOOP_BACK_OFF, true));
        when(executor.rolloutRestartDeployment("default", "api")).thenReturn("Patched");

        RemediationAttempt firstAttempt = remediationService.remediate(first, "sherlock", false);
        assertThat(firstAttempt.status()).isEqualTo(RemediationAttemptStatus.EXECUTED);

        Incident second = TestFixtures.sampleIncident("INC-14", "default", "api-2", "api");
        incidentService.recordDiagnosis(second, TestFixtures.sampleDiagnosis(DiagnosisCategory.CRASH_LOOP_BACK_OFF, true));

        RemediationAttempt secondAttempt = remediationService.remediate(second, "sherlock", false);
        assertThat(secondAttempt.status()).isEqualTo(RemediationAttemptStatus.COOLDOWN_ACTIVE);
    }

    @Test
    void enforcesRetryLimitPerIncident() {
        properties.getRemediation().setCooldownSeconds(0);
        Incident incident = TestFixtures.sampleIncident("INC-15", "default", "worker-1", "worker");
        incidentService.recordDiagnosis(incident, TestFixtures.sampleDiagnosis(DiagnosisCategory.CRASH_LOOP_BACK_OFF, true));
        when(executor.rolloutRestartDeployment("default", "worker")).thenReturn("Patched");

        assertThat(remediationService.remediate(incident, "sherlock", false).status())
                .isEqualTo(RemediationAttemptStatus.EXECUTED);
        assertThat(remediationService.remediate(incident, "sherlock", false).status())
                .isEqualTo(RemediationAttemptStatus.EXECUTED);

        RemediationAttempt third = remediationService.remediate(incident, "sherlock", false);
        assertThat(third.status()).isEqualTo(RemediationAttemptStatus.RETRY_LIMIT_REACHED);
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.ESCALATED);
    }

    @Test
    void requiresManualApprovalWhenConfiguredByPolicy() {
        properties.getRemediation().setRequireApprovalForActions(Set.of("ROLLOUT_RESTART_DEPLOYMENT"));
        Incident incident = TestFixtures.sampleIncident("INC-16", "default", "orders-1", "orders");
        incidentService.recordDiagnosis(incident, TestFixtures.sampleDiagnosis(DiagnosisCategory.CRASH_LOOP_BACK_OFF, true));

        RemediationAttempt attempt = remediationService.remediate(incident, "sherlock", false);

        assertThat(attempt.status()).isEqualTo(RemediationAttemptStatus.AWAITING_APPROVAL);
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.AWAITING_APPROVAL);
        verify(executor, never()).rolloutRestartDeployment(anyString(), anyString());

        when(executor.rolloutRestartDeployment("default", "orders")).thenReturn("Patched after approval");
        RemediationAttempt approved = remediationService.remediate(incident, "sre-alice", true);
        assertThat(approved.status()).isEqualTo(RemediationAttemptStatus.EXECUTED);
    }

    @Test
    void escalatesOomKilledWithoutExecutingRestart() {
        Incident incident = TestFixtures.sampleIncident("INC-17", "default", "broken-app-1", "broken-app");
        incidentService.recordDiagnosis(incident, TestFixtures.sampleDiagnosis(DiagnosisCategory.OOM_KILLED, false));
        when(gitOpsPrService.createRemediationPullRequest(any(), any(), any())).thenReturn(Optional.empty());

        RemediationAttempt attempt = remediationService.remediate(incident, "sherlock", false);

        assertThat(attempt.status()).isEqualTo(RemediationAttemptStatus.SKIPPED_UNRECOVERABLE);
        assertThat(incident.getStatus()).isEqualTo(IncidentStatus.ESCALATED);
        verify(executor, never()).rolloutRestartDeployment(anyString(), anyString());
        verify(executor, never()).deletePod(anyString(), anyString());
    }
}
