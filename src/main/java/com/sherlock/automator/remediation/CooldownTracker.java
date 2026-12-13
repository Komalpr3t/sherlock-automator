package com.sherlock.automator.remediation;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class CooldownTracker {

    private final Map<String, Instant> lastExecutionByWorkload = new ConcurrentHashMap<>();

    public Optional<Long> remainingCooldownSeconds(String workloadKey, long cooldownSeconds) {
        if (cooldownSeconds <= 0 || workloadKey == null || workloadKey.isBlank()) {
            return Optional.empty();
        }
        Instant last = lastExecutionByWorkload.get(workloadKey);
        if (last == null) {
            return Optional.empty();
        }
        long elapsed = Duration.between(last, Instant.now()).getSeconds();
        if (elapsed < cooldownSeconds) {
            return Optional.of(cooldownSeconds - elapsed);
        }
        return Optional.empty();
    }

    public void recordExecution(String workloadKey) {
        if (workloadKey != null && !workloadKey.isBlank()) {
            lastExecutionByWorkload.put(workloadKey, Instant.now());
        }
    }

    public void clear() {
        lastExecutionByWorkload.clear();
    }
}
