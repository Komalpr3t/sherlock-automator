package com.sherlock.automator.diagnosis;

import com.sherlock.automator.TestFixtures;
import com.sherlock.automator.audit.AuditService;
import com.sherlock.automator.audit.InMemoryAuditEventRepository;
import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.incident.IncidentService;
import com.sherlock.automator.incident.InMemoryIncidentRepository;
import com.sherlock.automator.kubernetes.ContainerStateSnapshot;
import com.sherlock.automator.kubernetes.DeploymentSnapshot;
import com.sherlock.automator.kubernetes.KubernetesWorkloadInspector;
import com.sherlock.automator.kubernetes.PodEventSummary;
import com.sherlock.automator.kubernetes.PodSnapshot;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;
import com.sherlock.automator.monitoring.PrometheusClient;
import com.sherlock.automator.monitoring.PrometheusMetricsSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DiagnosisServiceTest {

    @Mock
    private KubernetesWorkloadInspector workloadInspector;

    @Mock
    private PrometheusClient prometheusClient;

    @Mock
    private LlmAdvisoryService llmAdvisoryService;

    private DiagnosisService diagnosisService;

    @BeforeEach
    void setUp() {
        SherlockProperties props = new SherlockProperties();
        AuditService auditService = new AuditService(new InMemoryAuditEventRepository());
        IncidentService incidentService = new IncidentService(new InMemoryIncidentRepository(), auditService, props);

        List<DiagnosisRule> rules = List.of(
                new OomKilledRule(),
                new ImagePullBackOffRule(),
                new FailedSchedulingRule(),
                new CrashLoopBackOffRule(),
                new InsufficientReplicasRule(props),
                new ExcessiveRestartsRule(props),
                new UnhealthyWorkloadRule()
        );

        diagnosisService = new DiagnosisService(
                workloadInspector, prometheusClient, rules, llmAdvisoryService, incidentService, auditService
        );

        when(prometheusClient.fetchWorkloadMetrics(anyString(), any()))
                .thenReturn(new PrometheusMetricsSnapshot(false, false, null, null, "disabled"));
        when(llmAdvisoryService.generateAdvisory(any(), any())).thenReturn(Optional.empty());
    }

    @Test
    void detectsOomKilledAsNonAutoRemediable() {
        Incident incident = TestFixtures.sampleIncident("INC-1", "default", "broken-app-1", "broken-app");
        when(workloadInspector.inspectWorkload("default", "broken-app-1", "broken-app"))
                .thenReturn(TestFixtures.oomKilledSnapshot("default", "broken-app-1", "broken-app"));

        DiagnosisResult result = diagnosisService.diagnose(incident);

        assertThat(result.category()).isEqualTo(DiagnosisCategory.OOM_KILLED);
        assertThat(result.autoRemediable()).isFalse();
        assertThat(result.rootCause()).contains("OOMKilled");
        assertThat(result.evidence().exitCode()).isEqualTo(137);
    }

    @Test
    void detectsCrashLoopBackOffOnControlledDeploymentAsAutoRemediable() {
        Incident incident = TestFixtures.sampleIncident("INC-2", "default", "web-1", "web");
        when(workloadInspector.inspectWorkload("default", "web-1", "web"))
                .thenReturn(TestFixtures.crashLoopSnapshot("default", "web-1", "web"));

        DiagnosisResult result = diagnosisService.diagnose(incident);

        assertThat(result.category()).isEqualTo(DiagnosisCategory.CRASH_LOOP_BACK_OFF);
        assertThat(result.autoRemediable()).isTrue();
    }

    @Test
    void detectsImagePullBackOffAndPreventsAutoMutation() {
        Incident incident = TestFixtures.sampleIncident("INC-3", "default", "api-1", "api");
        ContainerStateSnapshot cs = new ContainerStateSnapshot(
                "api", "ghcr.io/demo/missing:v99", false, 0,
                "ImagePullBackOff", "Back-off pulling image", null, null, null, null, null
        );
        PodSnapshot pod = new PodSnapshot("api-1", "default", "Pending", false, "ReplicaSet", "api-rs", "api", "minikube", null, null, List.of(cs), "");
        WorkloadSnapshot snapshot = new WorkloadSnapshot("default", "api-1", "api", pod, List.of(pod), null, List.of(), Instant.now(), true, null);
        when(workloadInspector.inspectWorkload("default", "api-1", "api")).thenReturn(snapshot);

        DiagnosisResult result = diagnosisService.diagnose(incident);

        assertThat(result.category()).isEqualTo(DiagnosisCategory.IMAGE_PULL_BACK_OFF);
        assertThat(result.autoRemediable()).isFalse();
    }

    @Test
    void detectsFailedSchedulingFromPendingPodAndWarningEvent() {
        Incident incident = TestFixtures.sampleIncident("INC-4", "default", "heavy-1", "heavy");
        PodSnapshot pod = new PodSnapshot("heavy-1", "default", "Pending", false, "ReplicaSet", "heavy-rs", "heavy", null, "Unschedulable", "0/1 nodes available", List.of(), "");
        WorkloadSnapshot snapshot = new WorkloadSnapshot(
                "default", "heavy-1", "heavy", pod, List.of(pod), null,
                List.of(new PodEventSummary("Warning", "FailedScheduling", "0/1 nodes are available: Insufficient memory.", 2, Instant.now())),
                Instant.now(), true, null
        );
        when(workloadInspector.inspectWorkload("default", "heavy-1", "heavy")).thenReturn(snapshot);

        DiagnosisResult result = diagnosisService.diagnose(incident);

        assertThat(result.category()).isEqualTo(DiagnosisCategory.FAILED_SCHEDULING);
        assertThat(result.autoRemediable()).isFalse();
    }

    @Test
    void detectsInsufficientReplicasOnDeployment() {
        Incident incident = TestFixtures.sampleIncident("INC-5", "default", "svc-1", "svc");
        ContainerStateSnapshot cs = new ContainerStateSnapshot("svc", "nginx", true, 0, null, null, null, null, null, null, null);
        PodSnapshot pod = new PodSnapshot("svc-1", "default", "Running", true, "ReplicaSet", "svc-rs", "svc", "minikube", null, null, List.of(cs), "");
        DeploymentSnapshot dep = new DeploymentSnapshot("svc", "default", 3, 1, 1, 1, 2, Map.of("app", "svc"), List.of(), "");
        WorkloadSnapshot snapshot = new WorkloadSnapshot("default", "svc-1", "svc", pod, List.of(pod), dep, List.of(), Instant.now(), true, null);
        when(workloadInspector.inspectWorkload("default", "svc-1", "svc")).thenReturn(snapshot);

        DiagnosisResult result = diagnosisService.diagnose(incident);

        assertThat(result.category()).isEqualTo(DiagnosisCategory.INSUFFICIENT_REPLICAS);
        assertThat(result.autoRemediable()).isTrue();
    }
}
