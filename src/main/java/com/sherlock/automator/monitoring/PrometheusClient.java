package com.sherlock.automator.monitoring;

import com.sherlock.automator.configuration.SherlockProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class PrometheusClient {

    private static final Logger log = LoggerFactory.getLogger(PrometheusClient.class);

    private final SherlockProperties properties;
    private final RestClient restClient;

    public PrometheusClient(SherlockProperties properties, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.restClient = restClientBuilder.build();
    }

    public boolean isHealthy() {
        if (!properties.getPrometheus().isEnabled()) {
            return false;
        }
        try {
            String response = restClient.get()
                    .uri(properties.getPrometheus().getBaseUrl() + "/-/healthy")
                    .retrieve()
                    .body(String.class);
            return response != null;
        } catch (Exception ex) {
            log.debug("Prometheus health probe failed: {}", ex.getMessage());
            return false;
        }
    }

    public Optional<Double> queryInstantScalar(String promQl) {
        if (!properties.getPrometheus().isEnabled() || promQl == null || promQl.isBlank()) {
            return Optional.empty();
        }
        try {
            PrometheusQueryResult result = restClient.get()
                    .uri(properties.getPrometheus().getBaseUrl() + "/api/v1/query?query={query}", promQl)
                    .retrieve()
                    .body(PrometheusQueryResult.class);
            if (result == null || !"success".equals(result.status())
                    || result.data() == null || result.data().result() == null
                    || result.data().result().isEmpty()) {
                return Optional.empty();
            }
            List<Object> valuePair = result.data().result().get(0).value();
            if (valuePair != null && valuePair.size() >= 2) {
                return Optional.of(Double.parseDouble(String.valueOf(valuePair.get(1))));
            }
        } catch (Exception ex) {
            log.debug("Prometheus PromQL query failed for '{}': {}", promQl, ex.getMessage());
        }
        return Optional.empty();
    }

    public PrometheusQueryResult executeQuery(String promQl) {
        if (!properties.getPrometheus().isEnabled()) {
            return new PrometheusQueryResult("disabled", new PrometheusQueryResult.Data("vector", List.of()));
        }
        return restClient.get()
                .uri(properties.getPrometheus().getBaseUrl() + "/api/v1/query?query={query}", promQl)
                .retrieve()
                .body(PrometheusQueryResult.class);
    }

    @SuppressWarnings("unchecked")
    public PrometheusMetricsSnapshot fetchWorkloadMetrics(String namespace, String podName) {
        if (!properties.getPrometheus().isEnabled()) {
            return new PrometheusMetricsSnapshot(false, false, null, null, "Prometheus HTTP API disabled");
        }
        boolean healthy = isHealthy();
        if (!healthy) {
            return new PrometheusMetricsSnapshot(true, false, null, null, "Prometheus HTTP API unreachable");
        }
        Double memBytes = null;
        if (podName != null && !podName.isBlank()) {
            String query = String.format(
                    "sum(container_memory_working_set_bytes{namespace=\"%s\",pod=\"%s\",container!=\"\"})",
                    namespace, podName);
            memBytes = queryInstantScalar(query).orElse(null);
        }
        Integer firingCount = null;
        try {
            Map<String, Object> alertsResp = restClient.get()
                    .uri(properties.getPrometheus().getBaseUrl() + "/api/v1/alerts")
                    .retrieve()
                    .body(Map.class);
            if (alertsResp != null && alertsResp.get("data") instanceof Map<?, ?> dataMap) {
                Object alertsObj = dataMap.get("alerts");
                if (alertsObj instanceof List<?> list) {
                    firingCount = list.size();
                }
            }
        } catch (Exception ex) {
            log.debug("Failed to fetch /api/v1/alerts: {}", ex.getMessage());
        }
        return new PrometheusMetricsSnapshot(true, true, memBytes, firingCount, "Connected");
    }
}
