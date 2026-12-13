package com.sherlock.automator.kubernetes;

import java.time.Instant;
import java.util.List;

public record WorkloadSnapshot(
        String namespace,
        String podName,
        String deploymentName,
        PodSnapshot primaryPod,
        List<PodSnapshot> relatedPods,
        DeploymentSnapshot deployment,
        List<PodEventSummary> events,
        Instant capturedAt,
        boolean clusterReachable,
        String inspectionError
) {
}
