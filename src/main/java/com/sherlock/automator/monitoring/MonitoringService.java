package com.sherlock.automator.monitoring;

import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.incident.IncidentService;
import com.sherlock.automator.incident.IncidentStatus;
import com.sherlock.automator.incident.IncidentSummaryDto;
import com.sherlock.automator.kubernetes.DeploymentSnapshot;
import com.sherlock.automator.kubernetes.KubernetesClusterHealth;
import com.sherlock.automator.kubernetes.KubernetesWorkloadInspector;
import com.sherlock.automator.remediation.RemediationAttempt;
import com.sherlock.automator.remediation.RemediationAttemptStatus;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MonitoringService {

    private final IncidentService incidentService;
    private final KubernetesWorkloadInspector workloadInspector;
    private final PrometheusClient prometheusClient;
    private final SherlockProperties properties;

    public MonitoringService(
            IncidentService incidentService,
            KubernetesWorkloadInspector workloadInspector,
            PrometheusClient prometheusClient,
            SherlockProperties properties
    ) {
        this.incidentService = incidentService;
        this.workloadInspector = workloadInspector;
        this.prometheusClient = prometheusClient;
        this.properties = properties;
    }

    public DashboardOverviewDto getOverview() {
        List<Incident> allIncidents = incidentService.listAll(null, null);
        long total = allIncidents.size();
        long active = allIncidents.stream().filter(i -> i.getStatus().isActive()).count();
        long resolved = allIncidents.stream().filter(i -> i.getStatus() == IncidentStatus.RESOLVED).count();
        long awaitingApproval = allIncidents.stream().filter(i -> i.getStatus() == IncidentStatus.AWAITING_APPROVAL).count();
        long escalated = allIncidents.stream().filter(i -> i.getStatus() == IncidentStatus.ESCALATED).count();

        List<RemediationAttempt> allAttempts = allIncidents.stream()
                .flatMap(i -> i.getRemediationAttempts().stream())
                .sorted((a, b) -> b.executedAt().compareTo(a.executedAt()))
                .toList();

        long failedRemediations = allAttempts.stream()
                .filter(a -> a.status() == RemediationAttemptStatus.FAILED || a.status() == RemediationAttemptStatus.BLOCKED_BY_POLICY)
                .count();

        KubernetesClusterHealth k8sHealth = workloadInspector.checkHealth();
        List<DeploymentSnapshot> workloads = listMonitoredWorkloads();
        PrometheusMetricsSnapshot prometheusStatus = prometheusClient.fetchWorkloadMetrics(
                properties.getSecurity().getAllowedNamespaces().isEmpty() ? "default" : properties.getSecurity().getAllowedNamespaces().get(0),
                null
        );

        return new DashboardOverviewDto(
                total,
                active,
                resolved,
                awaitingApproval,
                escalated,
                failedRemediations,
                k8sHealth,
                prometheusStatus,
                workloads,
                allIncidents.stream().limit(25).map(IncidentSummaryDto::from).toList(),
                allAttempts.stream().limit(25).toList()
        );
    }

    public List<DeploymentSnapshot> listMonitoredWorkloads() {
        return workloadInspector.listDeployments(properties.getSecurity().getAllowedNamespaces());
    }

    public record DashboardOverviewDto(
            long totalIncidents,
            long activeIncidents,
            long resolvedIncidents,
            long awaitingApprovalIncidents,
            long escalatedIncidents,
            long failedRemediationAttempts,
            KubernetesClusterHealth kubernetesHealth,
            PrometheusMetricsSnapshot prometheusStatus,
            List<DeploymentSnapshot> workloads,
            List<IncidentSummaryDto> recentIncidents,
            List<RemediationAttempt> recentRemediations
    ) {
    }
}
