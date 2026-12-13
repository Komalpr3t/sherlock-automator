package com.sherlock.automator.kubernetes;

public record KubernetesClusterHealth(
        boolean enabled,
        boolean connected,
        String clusterContext,
        String message
) {
}
