package com.sherlock.automator.kubernetes;

import com.sherlock.automator.configuration.SherlockProperties;
import io.kubernetes.client.custom.Quantity;
import io.kubernetes.client.openapi.ApiException;
import io.kubernetes.client.openapi.apis.AppsV1Api;
import io.kubernetes.client.openapi.apis.CoreV1Api;
import io.kubernetes.client.openapi.models.CoreV1Event;
import io.kubernetes.client.openapi.models.CoreV1EventList;
import io.kubernetes.client.openapi.models.V1Container;
import io.kubernetes.client.openapi.models.V1ContainerState;
import io.kubernetes.client.openapi.models.V1ContainerStatus;
import io.kubernetes.client.openapi.models.V1Deployment;
import io.kubernetes.client.openapi.models.V1DeploymentCondition;
import io.kubernetes.client.openapi.models.V1DeploymentList;
import io.kubernetes.client.openapi.models.V1ObjectMeta;
import io.kubernetes.client.openapi.models.V1OwnerReference;
import io.kubernetes.client.openapi.models.V1Pod;
import io.kubernetes.client.openapi.models.V1PodCondition;
import io.kubernetes.client.openapi.models.V1PodList;
import io.kubernetes.client.openapi.models.V1ReplicaSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Component
public class RealKubernetesWorkloadInspector implements KubernetesWorkloadInspector {

    private static final Logger log = LoggerFactory.getLogger(RealKubernetesWorkloadInspector.class);

    private final KubernetesClientFactory clientFactory;
    private final SherlockProperties properties;

    public RealKubernetesWorkloadInspector(KubernetesClientFactory clientFactory, SherlockProperties properties) {
        this.clientFactory = clientFactory;
        this.properties = properties;
    }

    @Override
    public WorkloadSnapshot inspectWorkload(String namespace, String podName, String deploymentName) {
        if (!clientFactory.isAvailable()) {
            return new WorkloadSnapshot(
                    namespace,
                    podName,
                    deploymentName,
                    null,
                    List.of(),
                    null,
                    List.of(),
                    Instant.now(),
                    false,
                    "Kubernetes client unavailable: " + Objects.toString(clientFactory.getInitError(), "not initialized")
            );
        }

        CoreV1Api coreV1 = clientFactory.coreV1Api().orElseThrow();
        AppsV1Api appsV1 = clientFactory.appsV1Api().orElseThrow();

        try {
            PodSnapshot primaryPod = null;
            String resolvedDeployment = deploymentName;

            if (podName != null && !podName.isBlank()) {
                V1Pod pod = readPodSafely(coreV1, namespace, podName);
                if (pod != null) {
                    String ownerDeployment = resolveDeploymentFromPod(appsV1, namespace, pod);
                    if (resolvedDeployment == null || resolvedDeployment.isBlank()) {
                        resolvedDeployment = ownerDeployment;
                    }
                    String logs = readPodLogsSafely(coreV1, namespace, podName);
                    primaryPod = toPodSnapshot(pod, ownerDeployment, logs);
                }
            }

            DeploymentSnapshot deploymentSnapshot = null;
            List<PodSnapshot> relatedPods = new ArrayList<>();
            if (resolvedDeployment != null && !resolvedDeployment.isBlank()) {
                V1Deployment deployment = readDeploymentSafely(appsV1, namespace, resolvedDeployment);
                if (deployment != null) {
                    deploymentSnapshot = toDeploymentSnapshot(deployment);
                    relatedPods = listPodsForDeployment(coreV1, namespace, deploymentSnapshot.selectorLabels(), resolvedDeployment);
                    if (primaryPod == null && !relatedPods.isEmpty()) {
                        primaryPod = relatedPods.get(0);
                    }
                }
            }

            List<PodEventSummary> events = new ArrayList<>();
            String targetForEvents = primaryPod != null ? primaryPod.name() : podName;
            if (targetForEvents != null && !targetForEvents.isBlank()) {
                events.addAll(listEventsForObject(coreV1, namespace, targetForEvents));
            }
            if (resolvedDeployment != null && !resolvedDeployment.isBlank()) {
                events.addAll(listEventsForObject(coreV1, namespace, resolvedDeployment));
            }

            return new WorkloadSnapshot(
                    namespace,
                    primaryPod != null ? primaryPod.name() : podName,
                    resolvedDeployment,
                    primaryPod,
                    relatedPods,
                    deploymentSnapshot,
                    events,
                    Instant.now(),
                    true,
                    null
            );
        } catch (ApiException ex) {
            log.warn("Kubernetes API inspection failed for {}/{}: {} ({})", namespace, podName, ex.getMessage(), ex.getCode());
            return new WorkloadSnapshot(
                    namespace,
                    podName,
                    deploymentName,
                    null,
                    List.of(),
                    null,
                    List.of(),
                    Instant.now(),
                    false,
                    "Kubernetes API error (" + ex.getCode() + "): " + ex.getMessage()
            );
        }
    }

    @Override
    public List<DeploymentSnapshot> listDeployments(List<String> namespaces) {
        if (!clientFactory.isAvailable() || namespaces == null || namespaces.isEmpty()) {
            return List.of();
        }
        AppsV1Api appsV1 = clientFactory.appsV1Api().orElseThrow();
        List<DeploymentSnapshot> result = new ArrayList<>();
        for (String ns : namespaces) {
            try {
                V1DeploymentList list = appsV1.listNamespacedDeployment(ns).execute();
                if (list.getItems() != null) {
                    for (V1Deployment dep : list.getItems()) {
                        result.add(toDeploymentSnapshot(dep));
                    }
                }
            } catch (ApiException ex) {
                log.debug("Unable to list deployments in namespace {}: {}", ns, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    public KubernetesClusterHealth checkHealth() {
        if (!properties.getKubernetes().isEnabled()) {
            return new KubernetesClusterHealth(false, false, properties.getClusterName(), "Kubernetes integration disabled");
        }
        if (!clientFactory.isAvailable()) {
            return new KubernetesClusterHealth(true, false, properties.getClusterName(),
                    Objects.toString(clientFactory.getInitError(), "Client not connected"));
        }
        try {
            CoreV1Api coreV1 = clientFactory.coreV1Api().orElseThrow();
            coreV1.listNamespace().limit(1).execute();
            return new KubernetesClusterHealth(true, true, properties.getClusterName(), "Connected to Kubernetes API");
        } catch (ApiException | RuntimeException ex) {
            return new KubernetesClusterHealth(true, false, properties.getClusterName(),
                    "Kubernetes API unreachable: " + ex.getMessage());
        }
    }

    private V1Pod readPodSafely(CoreV1Api coreV1, String namespace, String podName) throws ApiException {
        try {
            return coreV1.readNamespacedPod(podName, namespace).execute();
        } catch (ApiException ex) {
            if (ex.getCode() == 404) {
                return null;
            }
            throw ex;
        }
    }

    private V1Deployment readDeploymentSafely(AppsV1Api appsV1, String namespace, String deploymentName) throws ApiException {
        try {
            return appsV1.readNamespacedDeployment(deploymentName, namespace).execute();
        } catch (ApiException ex) {
            if (ex.getCode() == 404) {
                return null;
            }
            throw ex;
        }
    }

    private String readPodLogsSafely(CoreV1Api coreV1, String namespace, String podName) {
        int tailLines = properties.getKubernetes().getLogTailLines();
        try {
            String logs = coreV1.readNamespacedPodLog(podName, namespace)
                    .tailLines(tailLines)
                    .execute();
            return logs != null ? logs : "";
        } catch (ApiException ex) {
            try {
                String prevLogs = coreV1.readNamespacedPodLog(podName, namespace)
                        .previous(true)
                        .tailLines(tailLines)
                        .execute();
                return prevLogs != null ? prevLogs : "";
            } catch (ApiException ignored) {
                return "Logs unavailable (" + ex.getCode() + ")";
            }
        }
    }

    private String resolveDeploymentFromPod(AppsV1Api appsV1, String namespace, V1Pod pod) {
        V1ObjectMeta meta = pod.getMetadata();
        if (meta == null || meta.getOwnerReferences() == null) {
            return null;
        }
        for (V1OwnerReference owner : meta.getOwnerReferences()) {
            if ("ReplicaSet".equals(owner.getKind()) && owner.getName() != null) {
                try {
                    V1ReplicaSet rs = appsV1.readNamespacedReplicaSet(owner.getName(), namespace).execute();
                    if (rs.getMetadata() != null && rs.getMetadata().getOwnerReferences() != null) {
                        for (V1OwnerReference rsOwner : rs.getMetadata().getOwnerReferences()) {
                            if ("Deployment".equals(rsOwner.getKind())) {
                                return rsOwner.getName();
                            }
                        }
                    }
                } catch (ApiException ex) {
                    log.debug("Failed to resolve ReplicaSet owner {}: {}", owner.getName(), ex.getMessage());
                }
            } else if ("Deployment".equals(owner.getKind())) {
                return owner.getName();
            }
        }
        return null;
    }

    private List<PodSnapshot> listPodsForDeployment(
            CoreV1Api coreV1,
            String namespace,
            Map<String, String> selectorLabels,
            String deploymentName
    ) throws ApiException {
        if (selectorLabels == null || selectorLabels.isEmpty()) {
            return List.of();
        }
        String labelSelector = selectorLabels.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .reduce((a, b) -> a + "," + b)
                .orElse("");
        V1PodList podList = coreV1.listNamespacedPod(namespace).labelSelector(labelSelector).execute();
        if (podList.getItems() == null) {
            return List.of();
        }
        List<PodSnapshot> snapshots = new ArrayList<>();
        for (V1Pod pod : podList.getItems()) {
            snapshots.add(toPodSnapshot(pod, deploymentName, ""));
        }
        return snapshots;
    }

    private List<PodEventSummary> listEventsForObject(CoreV1Api coreV1, String namespace, String objectName) {
        try {
            CoreV1EventList eventList = coreV1.listNamespacedEvent(namespace)
                    .fieldSelector("involvedObject.name=" + objectName)
                    .execute();
            if (eventList.getItems() == null) {
                return List.of();
            }
            List<PodEventSummary> summaries = new ArrayList<>();
            for (CoreV1Event ev : eventList.getItems()) {
                OffsetDateTime ts = ev.getLastTimestamp() != null ? ev.getLastTimestamp() : ev.getEventTime();
                summaries.add(new PodEventSummary(
                        ev.getType(),
                        ev.getReason(),
                        ev.getMessage(),
                        ev.getCount() != null ? ev.getCount() : 1,
                        ts != null ? ts.toInstant() : Instant.now()
                ));
            }
            return summaries;
        } catch (ApiException ex) {
            log.debug("Could not list events for {}/{}: {}", namespace, objectName, ex.getMessage());
            return List.of();
        }
    }

    private PodSnapshot toPodSnapshot(V1Pod pod, String resolvedDeployment, String logs) {
        V1ObjectMeta meta = pod.getMetadata();
        String name = meta != null ? meta.getName() : "";
        String ns = meta != null ? meta.getNamespace() : "";
        String ownerKind = null;
        String ownerName = null;
        if (meta != null && meta.getOwnerReferences() != null && !meta.getOwnerReferences().isEmpty()) {
            V1OwnerReference firstOwner = meta.getOwnerReferences().get(0);
            ownerKind = firstOwner.getKind();
            ownerName = firstOwner.getName();
        }

        String phase = pod.getStatus() != null ? pod.getStatus().getPhase() : "Unknown";
        String nodeName = pod.getSpec() != null ? pod.getSpec().getNodeName() : null;
        String reason = pod.getStatus() != null ? pod.getStatus().getReason() : null;
        String message = pod.getStatus() != null ? pod.getStatus().getMessage() : null;

        boolean ready = false;
        if (pod.getStatus() != null && pod.getStatus().getConditions() != null) {
            for (V1PodCondition cond : pod.getStatus().getConditions()) {
                if ("Ready".equals(cond.getType()) && "True".equalsIgnoreCase(cond.getStatus())) {
                    ready = true;
                    break;
                }
            }
        }

        Map<String, Long> memoryLimits = extractMemoryLimits(pod);
        List<ContainerStateSnapshot> containers = new ArrayList<>();
        if (pod.getStatus() != null && pod.getStatus().getContainerStatuses() != null) {
            for (V1ContainerStatus cs : pod.getStatus().getContainerStatuses()) {
                V1ContainerState state = cs.getState();
                V1ContainerState lastState = cs.getLastState();
                String waitingReason = state != null && state.getWaiting() != null ? state.getWaiting().getReason() : null;
                String waitingMessage = state != null && state.getWaiting() != null ? state.getWaiting().getMessage() : null;
                String termReason = state != null && state.getTerminated() != null ? state.getTerminated().getReason() : null;
                Integer termExit = state != null && state.getTerminated() != null ? state.getTerminated().getExitCode() : null;
                String lastTermReason = lastState != null && lastState.getTerminated() != null ? lastState.getTerminated().getReason() : null;
                Integer lastTermExit = lastState != null && lastState.getTerminated() != null ? lastState.getTerminated().getExitCode() : null;

                containers.add(new ContainerStateSnapshot(
                        cs.getName(),
                        cs.getImage(),
                        Boolean.TRUE.equals(cs.getReady()),
                        cs.getRestartCount() != null ? cs.getRestartCount() : 0,
                        waitingReason,
                        waitingMessage,
                        termReason,
                        termExit,
                        lastTermReason,
                        lastTermExit,
                        memoryLimits.get(cs.getName())
                ));
            }
        }

        return new PodSnapshot(
                name,
                ns,
                phase,
                ready,
                ownerKind,
                ownerName,
                resolvedDeployment,
                nodeName,
                reason,
                message,
                containers,
                logs
        );
    }

    private Map<String, Long> extractMemoryLimits(V1Pod pod) {
        if (pod.getSpec() == null || pod.getSpec().getContainers() == null) {
            return Collections.emptyMap();
        }
        java.util.HashMap<String, Long> limits = new java.util.HashMap<>();
        for (V1Container container : pod.getSpec().getContainers()) {
            if (container.getResources() != null && container.getResources().getLimits() != null) {
                Quantity memQty = container.getResources().getLimits().get("memory");
                if (memQty != null) {
                    limits.put(container.getName(), memQty.getNumber().longValue());
                }
            }
        }
        return limits;
    }

    private DeploymentSnapshot toDeploymentSnapshot(V1Deployment dep) {
        V1ObjectMeta meta = dep.getMetadata();
        String name = meta != null ? meta.getName() : "";
        String ns = meta != null ? meta.getNamespace() : "";
        int desired = dep.getSpec() != null && dep.getSpec().getReplicas() != null ? dep.getSpec().getReplicas() : 0;
        int replicas = dep.getStatus() != null && dep.getStatus().getReplicas() != null ? dep.getStatus().getReplicas() : 0;
        int ready = dep.getStatus() != null && dep.getStatus().getReadyReplicas() != null ? dep.getStatus().getReadyReplicas() : 0;
        int available = dep.getStatus() != null && dep.getStatus().getAvailableReplicas() != null ? dep.getStatus().getAvailableReplicas() : 0;
        int unavailable = dep.getStatus() != null && dep.getStatus().getUnavailableReplicas() != null ? dep.getStatus().getUnavailableReplicas() : 0;

        Map<String, String> selectorLabels = (dep.getSpec() != null && dep.getSpec().getSelector() != null
                && dep.getSpec().getSelector().getMatchLabels() != null)
                ? dep.getSpec().getSelector().getMatchLabels()
                : Collections.emptyMap();

        List<String> conditionMessages = new ArrayList<>();
        if (dep.getStatus() != null && dep.getStatus().getConditions() != null) {
            for (V1DeploymentCondition cond : dep.getStatus().getConditions()) {
                conditionMessages.add(cond.getType() + "=" + cond.getStatus() + ": " + Objects.toString(cond.getMessage(), ""));
            }
        }

        String resourcesSummary = "";
        if (dep.getSpec() != null && dep.getSpec().getTemplate() != null
                && dep.getSpec().getTemplate().getSpec() != null
                && dep.getSpec().getTemplate().getSpec().getContainers() != null
                && !dep.getSpec().getTemplate().getSpec().getContainers().isEmpty()) {
            V1Container c = dep.getSpec().getTemplate().getSpec().getContainers().get(0);
            resourcesSummary = c.getResources() != null ? c.getResources().toString() : "none";
        }

        return new DeploymentSnapshot(
                name,
                ns,
                desired,
                replicas,
                ready,
                available,
                unavailable,
                selectorLabels,
                conditionMessages,
                resourcesSummary
        );
    }
}
