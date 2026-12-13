package com.sherlock.automator;

import com.sherlock.automator.diagnosis.DiagnosisCategory;
import com.sherlock.automator.diagnosis.DiagnosisEvidence;
import com.sherlock.automator.diagnosis.DiagnosisResult;
import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.incident.IncidentSeverity;
import com.sherlock.automator.kubernetes.ContainerStateSnapshot;
import com.sherlock.automator.kubernetes.DeploymentSnapshot;
import com.sherlock.automator.kubernetes.PodEventSummary;
import com.sherlock.automator.kubernetes.PodSnapshot;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class TestFixtures {

    private TestFixtures() {
    }

    public static Incident sampleIncident(String id, String namespace, String pod, String deployment) {
        return new Incident(
                id,
                "minikube|" + namespace + "|Deployment|" + deployment + "|PodCrashed",
                "fp-" + id,
                "PodCrashed",
                IncidentSeverity.CRITICAL,
                "minikube",
                namespace,
                "Deployment",
                deployment,
                pod,
                deployment,
                "Pod is crashing",
                Map.of("alertname", "PodCrashed", "namespace", namespace, "pod", pod),
                Map.of("summary", "Pod is crashing")
        );
    }

    public static WorkloadSnapshot crashLoopSnapshot(String namespace, String podName, String deploymentName) {
        ContainerStateSnapshot cs = new ContainerStateSnapshot(
                "app", "nginx:1.25", false, 6,
                "CrashLoopBackOff", "back-off 20s restarting failed container",
                null, null, "Error", 1, null
        );
        PodSnapshot pod = new PodSnapshot(
                podName, namespace, "Running", false, "ReplicaSet", deploymentName + "-rs",
                deploymentName, "minikube", null, null, List.of(cs), "Fatal error starting server"
        );
        DeploymentSnapshot dep = new DeploymentSnapshot(
                deploymentName, namespace, 2, 2, 1, 1, 1,
                Map.of("app", deploymentName), List.of("Available=False"), "limits: 128Mi"
        );
        return new WorkloadSnapshot(
                namespace, podName, deploymentName, pod, List.of(pod), dep,
                List.of(new PodEventSummary("Warning", "BackOff", "Back-off restarting failed container", 6, Instant.now())),
                Instant.now(), true, null
        );
    }

    public static WorkloadSnapshot oomKilledSnapshot(String namespace, String podName, String deploymentName) {
        ContainerStateSnapshot cs = new ContainerStateSnapshot(
                "stress-container", "polinux/stress", false, 4,
                "CrashLoopBackOff", "back-off restarting failed container",
                null, null, "OOMKilled", 137, 20L * 1024 * 1024
        );
        PodSnapshot pod = new PodSnapshot(
                podName, namespace, "Running", false, "ReplicaSet", deploymentName + "-rs",
                deploymentName, "minikube", null, null, List.of(cs), "stress: FAIL: [1] (416) <-- worker 7 got signal 9"
        );
        DeploymentSnapshot dep = new DeploymentSnapshot(
                deploymentName, namespace, 1, 1, 0, 0, 1,
                Map.of("app", deploymentName), List.of("Available=False"), "{limits={memory=20Mi}}"
        );
        return new WorkloadSnapshot(
                namespace, podName, deploymentName, pod, List.of(pod), dep,
                List.of(new PodEventSummary("Warning", "OOMKilling", "Memory cgroup out of memory", 4, Instant.now())),
                Instant.now(), true, null
        );
    }

    public static WorkloadSnapshot healthySnapshot(String namespace, String podName, String deploymentName, int replicas) {
        ContainerStateSnapshot cs = new ContainerStateSnapshot(
                "app", "nginx:1.25", true, 0,
                null, null, null, null, null, null, 256L * 1024 * 1024
        );
        PodSnapshot pod = new PodSnapshot(
                podName, namespace, "Running", true, "ReplicaSet", deploymentName + "-rs",
                deploymentName, "minikube", null, null, List.of(cs), "Server listening on :8080"
        );
        DeploymentSnapshot dep = new DeploymentSnapshot(
                deploymentName, namespace, replicas, replicas, replicas, replicas, 0,
                Map.of("app", deploymentName), List.of("Available=True"), "{limits={memory=256Mi}}"
        );
        return new WorkloadSnapshot(
                namespace, podName, deploymentName, pod, List.of(pod), dep,
                List.of(), Instant.now(), true, null
        );
    }

    public static DiagnosisResult sampleDiagnosis(DiagnosisCategory category, boolean autoRemediable) {
        return new DiagnosisResult(
                category,
                0.95,
                "Sample root cause for " + category,
                "Sample summary",
                "Sample recommendation",
                autoRemediable,
                new DiagnosisEvidence("web-1", "Running", "CrashLoopBackOff", null, null, 3, 1, 2, 1, List.of(), "", null, null),
                null,
                null,
                Instant.now()
        );
    }
}
