package com.sherlock.automator.monitoring;

import com.sherlock.automator.kubernetes.DeploymentSnapshot;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/monitoring")
public class MonitoringController {

    private final MonitoringService monitoringService;
    private final PrometheusClient prometheusClient;

    public MonitoringController(MonitoringService monitoringService, PrometheusClient prometheusClient) {
        this.monitoringService = monitoringService;
        this.prometheusClient = prometheusClient;
    }

    @GetMapping("/overview")
    public MonitoringService.DashboardOverviewDto overview() {
        return monitoringService.getOverview();
    }

    @GetMapping("/workloads")
    public List<DeploymentSnapshot> workloads() {
        return monitoringService.listMonitoredWorkloads();
    }

    @GetMapping("/prometheus/query")
    public PrometheusQueryResult queryPrometheus(@RequestParam String query) {
        return prometheusClient.executeQuery(query);
    }
}
