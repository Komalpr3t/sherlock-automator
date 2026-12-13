package com.sherlock.automator.kubernetes;

public interface KubernetesRemediationExecutor {

    String rolloutRestartDeployment(String namespace, String deploymentName);

    String deletePod(String namespace, String podName);

    String scaleDeployment(String namespace, String deploymentName, int desiredReplicas);
}
