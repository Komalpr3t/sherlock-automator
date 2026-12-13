package com.sherlock.automator.kubernetes;

import java.util.List;

public interface KubernetesWorkloadInspector {

    WorkloadSnapshot inspectWorkload(String namespace, String podName, String deploymentName);

    List<DeploymentSnapshot> listDeployments(List<String> namespaces);

    KubernetesClusterHealth checkHealth();
}
