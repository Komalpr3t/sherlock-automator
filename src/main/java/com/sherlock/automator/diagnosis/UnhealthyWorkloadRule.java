package com.sherlock.automator.diagnosis;

import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.kubernetes.PodSnapshot;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
public class UnhealthyWorkloadRule implements DiagnosisRule {

    @Override
    public int priority() {
        return 70;
    }

    @Override
    public Optional<DiagnosisResult> evaluate(WorkloadSnapshot snapshot, Incident incident, DiagnosisEvidence evidence) {
        PodSnapshot pod = snapshot.primaryPod();
        if (pod == null) {
            return Optional.empty();
        }
        boolean unhealthyEvent = DiagnosisSupport.hasEventReason(snapshot, "Unhealthy", "ProbeFailed");
        if (!pod.ready() || unhealthyEvent || !"Running".equalsIgnoreCase(pod.phase())) {
            return Optional.of(new DiagnosisResult(
                    DiagnosisCategory.UNHEALTHY_WORKLOAD,
                    0.82,
                    "Pod '" + pod.name() + "' is not Ready (phase=" + pod.phase() + ", ready=" + pod.ready() + ")",
                    "Workload failed readiness/liveness checks or is not in Running/Ready state.",
                    "Recycle failing pod or rollout restart deployment and re-verify readiness probes.",
                    pod.isControlled(),
                    evidence,
                    null,
                    null,
                    Instant.now()
            ));
        }
        return Optional.empty();
    }
}
