package com.sherlock.automator.diagnosis;

import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.kubernetes.PodSnapshot;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
public class FailedSchedulingRule implements DiagnosisRule {

    @Override
    public int priority() {
        return 30;
    }

    @Override
    public Optional<DiagnosisResult> evaluate(WorkloadSnapshot snapshot, Incident incident, DiagnosisEvidence evidence) {
        PodSnapshot pod = snapshot.primaryPod();
        if (pod == null) {
            return Optional.empty();
        }
        boolean isPending = "Pending".equalsIgnoreCase(pod.phase());
        boolean failedSchedulingEvent = DiagnosisSupport.hasEventReason(snapshot, "FailedScheduling");
        boolean unschedulableReason = "Unschedulable".equalsIgnoreCase(pod.reason());

        if ((isPending && failedSchedulingEvent) || unschedulableReason) {
            String details = evidence.warningEvents().isEmpty()
                    ? "Pod stuck in Pending state due to scheduler constraints."
                    : String.join("; ", evidence.warningEvents());
            return Optional.of(new DiagnosisResult(
                    DiagnosisCategory.FAILED_SCHEDULING,
                    0.95,
                    "Pod '" + pod.name() + "' cannot be scheduled onto any cluster node: " + details,
                    "Kubernetes scheduler failed to place pod onto available nodes.",
                    "Inspect node CPU/memory capacity, taints/tolerations, nodeSelectors, and PVC bindings before scaling or rescheduling.",
                    false,
                    evidence,
                    null,
                    null,
                    Instant.now()
            ));
        }
        return Optional.empty();
    }
}
