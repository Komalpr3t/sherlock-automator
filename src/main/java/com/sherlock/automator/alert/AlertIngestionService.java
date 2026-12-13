package com.sherlock.automator.alert;

import com.sherlock.automator.audit.AuditEventType;
import com.sherlock.automator.audit.AuditService;
import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.incident.IncidentService;
import com.sherlock.automator.incident.IncidentSeverity;
import com.sherlock.automator.incident.IncidentWorkflowOrchestrator;
import com.sherlock.automator.monitoring.SherlockMetricsService;
import com.sherlock.automator.security.ResourceNameValidator;
import com.sherlock.automator.verification.RecoveryVerificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class AlertIngestionService {

    private static final Logger log = LoggerFactory.getLogger(AlertIngestionService.class);

    private final SherlockProperties properties;
    private final ResourceNameValidator validator;
    private final IncidentService incidentService;
    private final IncidentWorkflowOrchestrator orchestrator;
    private final RecoveryVerificationService verificationService;
    private final AuditService auditService;
    private final SherlockMetricsService metricsService;

    public AlertIngestionService(
            SherlockProperties properties,
            ResourceNameValidator validator,
            IncidentService incidentService,
            IncidentWorkflowOrchestrator orchestrator,
            RecoveryVerificationService verificationService,
            AuditService auditService,
            SherlockMetricsService metricsService
    ) {
        this.properties = properties;
        this.validator = validator;
        this.incidentService = incidentService;
        this.orchestrator = orchestrator;
        this.verificationService = verificationService;
        this.auditService = auditService;
        this.metricsService = metricsService;
    }

    public AlertIngestionResult ingest(AlertmanagerWebhookPayload payload, boolean synchronous) {
        int processed = 0;
        int created = 0;
        int deduplicated = 0;
        int resolvedHandled = 0;
        int ignored = 0;
        List<String> incidentIds = new ArrayList<>();

        for (AlertItemDto alert : payload.alerts()) {
            processed++;
            metricsService.incrementAlertsReceived();

            Map<String, String> mergedLabels = mergeMaps(payload.commonLabels(), alert.labels());
            Map<String, String> mergedAnnotations = mergeMaps(payload.commonAnnotations(), alert.annotations());

            String alertName = mergedLabels.get("alertname");
            String namespace = firstNonBlank(
                    mergedLabels.get("namespace"),
                    mergedLabels.get("exported_namespace"),
                    "default"
            );
            String podName = firstNonBlank(mergedLabels.get("pod"), mergedLabels.get("exported_pod"), mergedLabels.get("pod_name"));
            String deploymentName = firstNonBlank(mergedLabels.get("deployment"), mergedLabels.get("workload"));
            String cluster = firstNonBlank(mergedLabels.get("cluster"), properties.getClusterName());

            if (alertName == null || alertName.isBlank()) {
                ignored++;
                auditService.record(AuditEventType.ALERT_IGNORED, "alertmanager", null, namespace, podName,
                        "PARSE_ALERT", "IGNORED", "Missing required 'alertname' label");
                continue;
            }

            validator.requireValidKubernetesName(namespace, "namespace");
            if (podName != null && !podName.isBlank()) {
                validator.requireValidKubernetesName(podName, "pod");
            }
            if (deploymentName != null && !deploymentName.isBlank()) {
                validator.requireValidKubernetesName(deploymentName, "deployment");
            }
            if ((podName == null || podName.isBlank()) && (deploymentName == null || deploymentName.isBlank())) {
                ignored++;
                auditService.record(AuditEventType.ALERT_IGNORED, "alertmanager", null, namespace, null,
                        alertName, "IGNORED", "Alert missing both pod and deployment/workload labels");
                continue;
            }

            String workloadKind = (deploymentName != null && !deploymentName.isBlank()) ? "Deployment" : "Pod";
            String workloadName = (deploymentName != null && !deploymentName.isBlank()) ? deploymentName : podName;
            String dedupKey = buildDedupKey(cluster, namespace, workloadKind, workloadName, alertName, alert.fingerprint());

            String itemStatus = alert.effectiveStatus();
            if ("resolved".equals(itemStatus)) {
                resolvedHandled++;
                Optional<Incident> active = incidentService.findActiveByDedupKey(dedupKey);
                active.ifPresent(inc -> {
                    log.info("Received Alertmanager resolved signal for active incident {}; triggering verification", inc.getId());
                    verificationService.verifyOnce(inc);
                });
                continue;
            }

            IncidentSeverity severity = IncidentSeverity.fromLabel(mergedLabels.get("severity"));
            String rawSummary = firstNonBlank(
                    mergedAnnotations.get("summary"),
                    mergedAnnotations.get("description"),
                    alertName + " triggered for " + namespace + "/" + workloadName
            );
            String summary = validator.sanitizeAlertText(rawSummary, 400);

            auditService.record(AuditEventType.ALERT_RECEIVED, "alertmanager", null, namespace, workloadName,
                    alertName, "ACCEPTED", summary);

            IncidentService.IncidentCreationResult result = incidentService.createOrDeduplicate(
                    dedupKey,
                    alert.fingerprint(),
                    alertName,
                    severity,
                    cluster,
                    namespace,
                    workloadKind,
                    workloadName,
                    podName,
                    deploymentName,
                    summary,
                    mergedLabels,
                    mergedAnnotations
            );

            Incident incident = result.incident();
            incidentIds.add(incident.getId());

            if (result.createdNew()) {
                created++;
                if (synchronous) {
                    orchestrator.processIncidentSync(incident.getId());
                } else {
                    orchestrator.processIncidentAsync(incident.getId());
                }
            } else {
                deduplicated++;
                metricsService.incrementAlertsDeduplicated();
            }
        }

        String msg = String.format("Processed %d alert(s): created=%d, deduplicated=%d, resolved=%d, ignored=%d",
                processed, created, deduplicated, resolvedHandled, ignored);
        return new AlertIngestionResult(processed, created, deduplicated, resolvedHandled, ignored, incidentIds, msg);
    }

    private String buildDedupKey(
            String cluster,
            String namespace,
            String workloadKind,
            String workloadName,
            String alertName,
            String fingerprint
    ) {
        if (fingerprint != null && !fingerprint.isBlank()) {
            return cluster + "|" + namespace + "|" + alertName + "|" + fingerprint.trim();
        }
        return cluster + "|" + namespace + "|" + workloadKind + "|" + workloadName + "|" + alertName;
    }

    private Map<String, String> mergeMaps(Map<String, String> base, Map<String, String> override) {
        Map<String, String> merged = new LinkedHashMap<>();
        if (base != null) {
            merged.putAll(base);
        }
        if (override != null) {
            merged.putAll(override);
        }
        return merged;
    }

    private String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return null;
    }
}
