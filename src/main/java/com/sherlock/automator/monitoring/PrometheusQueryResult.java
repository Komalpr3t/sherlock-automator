package com.sherlock.automator.monitoring;

import java.util.List;
import java.util.Map;

public record PrometheusQueryResult(
        String status,
        Data data
) {
    public record Data(
            String resultType,
            List<ResultSeries> result
    ) {
    }

    public record ResultSeries(
            Map<String, String> metric,
            List<Object> value
    ) {
    }
}
