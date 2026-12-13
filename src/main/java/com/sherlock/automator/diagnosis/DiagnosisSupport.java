package com.sherlock.automator.diagnosis;

import com.sherlock.automator.kubernetes.ContainerStateSnapshot;
import com.sherlock.automator.kubernetes.PodEventSummary;
import com.sherlock.automator.kubernetes.PodSnapshot;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

public final class DiagnosisSupport {

    private DiagnosisSupport() {
    }

    public static Optional<ContainerStateSnapshot> findFirstUnhealthyContainer(PodSnapshot pod) {
        if (pod == null || pod.containers() == null) {
            return Optional.empty();
        }
        return pod.containers().stream()
                .filter(c -> !c.ready()
                        || c.waitingReason() != null
                        || c.terminatedReason() != null
                        || c.lastTerminatedReason() != null
                        || c.restartCount() > 0)
                .findFirst()
                .or(() -> pod.containers().stream().findFirst());
    }

    public static List<String> warningEventMessages(WorkloadSnapshot snapshot) {
        if (snapshot == null || snapshot.events() == null) {
            return Collections.emptyList();
        }
        return snapshot.events().stream()
                .filter(e -> "Warning".equalsIgnoreCase(e.type()) || isSignificantReason(e.reason()))
                .map(e -> "[" + e.reason() + "] " + e.message())
                .limit(10)
                .toList();
    }

    public static boolean hasEventReason(WorkloadSnapshot snapshot, String... reasons) {
        if (snapshot == null || snapshot.events() == null) {
            return false;
        }
        for (PodEventSummary event : snapshot.events()) {
            if (event.reason() == null) {
                continue;
            }
            for (String reason : reasons) {
                if (reason.equalsIgnoreCase(event.reason())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isSignificantReason(String reason) {
        if (reason == null) {
            return false;
        }
        return reason.equalsIgnoreCase("FailedScheduling")
                || reason.equalsIgnoreCase("OOMKilling")
                || reason.equalsIgnoreCase("BackOff")
                || reason.equalsIgnoreCase("Failed")
                || reason.equalsIgnoreCase("Unhealthy");
    }
}
