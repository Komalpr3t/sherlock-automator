package com.sherlock.automator.diagnosis;

import java.util.List;

public record DiagnosisEvidence(
        String podName,
        String podPhase,
        String waitingReason,
        String terminatedReason,
        Integer exitCode,
        int restartCount,
        int readyReplicas,
        int desiredReplicas,
        int availableReplicas,
        List<String> warningEvents,
        String logExcerpt,
        Double prometheusMemoryUsageBytes,
        Long memoryLimitBytes
) {
}
