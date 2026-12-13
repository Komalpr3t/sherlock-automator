package com.sherlock.automator.kubernetes;

import com.sherlock.automator.configuration.KubernetesOperationException;
import io.kubernetes.client.custom.V1Patch;
import io.kubernetes.client.openapi.ApiException;
import io.kubernetes.client.openapi.apis.AppsV1Api;
import io.kubernetes.client.openapi.apis.CoreV1Api;
import io.kubernetes.client.openapi.models.V1Scale;
import io.kubernetes.client.openapi.models.V1ScaleSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class RealKubernetesRemediationExecutor implements KubernetesRemediationExecutor {

    private static final Logger log = LoggerFactory.getLogger(RealKubernetesRemediationExecutor.class);
    private final KubernetesClientFactory clientFactory;

    public RealKubernetesRemediationExecutor(KubernetesClientFactory clientFactory) {
        this.clientFactory = clientFactory;
    }

    @Override
    public String rolloutRestartDeployment(String namespace, String deploymentName) {
        AppsV1Api appsV1 = requireAppsApi();
        String restartedAt = Instant.now().toString();
        String patchJson = """
                {
                  "spec": {
                    "template": {
                      "metadata": {
                        "annotations": {
                          "sherlock.automator/restartedAt": "%s"
                        }
                      }
                    }
                  }
                }
                """.formatted(restartedAt);
        try {
            appsV1.patchNamespacedDeployment(
                    deploymentName,
                    namespace,
                    new V1Patch(patchJson)
            ).execute();
            log.info("Triggered controlled rollout restart on deployment {}/{}", namespace, deploymentName);
            return "Patched deployment " + namespace + "/" + deploymentName + " with restartedAt=" + restartedAt;
        } catch (ApiException ex) {
            throw new KubernetesOperationException(
                    "Failed rollout restart for deployment " + namespace + "/" + deploymentName + ": " + ex.getResponseBody(), ex);
        }
    }

    @Override
    public String deletePod(String namespace, String podName) {
        CoreV1Api coreV1 = requireCoreApi();
        try {
            coreV1.deleteNamespacedPod(podName, namespace).execute();
            log.info("Deleted failed pod {}/{} for controller recreation", namespace, podName);
            return "Deleted pod " + namespace + "/" + podName + " (graceful default deletion)";
        } catch (ApiException ex) {
            throw new KubernetesOperationException(
                    "Failed deleting pod " + namespace + "/" + podName + ": " + ex.getResponseBody(), ex);
        }
    }

    @Override
    public String scaleDeployment(String namespace, String deploymentName, int desiredReplicas) {
        AppsV1Api appsV1 = requireAppsApi();
        try {
            V1Scale scale = appsV1.readNamespacedDeploymentScale(deploymentName, namespace).execute();
            if (scale.getSpec() == null) {
                scale.setSpec(new V1ScaleSpec());
            }
            scale.getSpec().setReplicas(desiredReplicas);
            appsV1.replaceNamespacedDeploymentScale(deploymentName, namespace, scale).execute();
            log.info("Scaled deployment {}/{} to {} replicas", namespace, deploymentName, desiredReplicas);
            return "Scaled deployment " + namespace + "/" + deploymentName + " to " + desiredReplicas + " replicas";
        } catch (ApiException ex) {
            throw new KubernetesOperationException(
                    "Failed scaling deployment " + namespace + "/" + deploymentName + ": " + ex.getResponseBody(), ex);
        }
    }

    private CoreV1Api requireCoreApi() {
        return clientFactory.coreV1Api().orElseThrow(() ->
                new KubernetesOperationException("Kubernetes CoreV1Api is not connected"));
    }

    private AppsV1Api requireAppsApi() {
        return clientFactory.appsV1Api().orElseThrow(() ->
                new KubernetesOperationException("Kubernetes AppsV1Api is not connected"));
    }
}
