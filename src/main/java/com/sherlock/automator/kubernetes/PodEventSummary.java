package com.sherlock.automator.kubernetes;

import java.time.Instant;

public record PodEventSummary(
        String type,
        String reason,
        String message,
        int count,
        Instant lastTimestamp
) {
}
