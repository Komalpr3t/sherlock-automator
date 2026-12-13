package com.sherlock.automator.kubernetes;

import java.util.List;
import java.util.Map;

public record DeploymentSnapshot(
        String name,
        String namespace,
        int desiredReplicas,
        int replicas,
        int readyReplicas,
        int availableReplicas,
        int unavailableReplicas,
        Map<String, String> selectorLabels,
        List<String> conditionMessages,
        String containerResourcesSummary
) {
    public boolean isAvailable() {
        return desiredReplicas > 0 && availableReplicas >= desiredReplicas && readyReplicas >= desiredReplicas && unavailableReplicas == 0;
    }
}
