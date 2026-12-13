package com.sherlock.automator.monitoring;

public record PrometheusMetricsSnapshot(
        boolean prometheusEnabled,
        boolean reachable,
        Double memoryWorkingSetBytes,
        Integer activeFiringAlerts,
        String statusMessage
) {
}
