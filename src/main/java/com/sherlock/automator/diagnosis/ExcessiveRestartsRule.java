package com.sherlock.automator.diagnosis;

import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.kubernetes.PodSnapshot;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
public class ExcessiveRestartsRule implements DiagnosisRule {

    private final SherlockProperties properties;

    public ExcessiveRestartsRule(SherlockProperties properties) {
        this.properties = properties;
    }

    @Override
    public int priority() {
        return 60;
    }

    @Override
    public Optional<DiagnosisResult> evaluate(WorkloadSnapshot snapshot, Incident incident, DiagnosisEvidence evidence) {
        PodSnapshot pod = snapshot.primaryPod();
        if (pod == null) {
            return Optional.empty();
        }
        int threshold = properties.getRemediation().getExcessiveRestartThreshold();
        int restarts = pod.totalRestarts();
        if (restarts >= threshold) {
            return Optional.of(new DiagnosisResult(
                    DiagnosisCategory.EXCESSIVE_RESTARTS,
                    0.85,
                    "Pod '" + pod.name() + "' recorded " + restarts + " container restarts (threshold=" + threshold + ")",
                    "Workload exhibits instability with excessive container restarts.",
                    "Perform controlled rollout restart or recycle affected pod to restore clean runtime state.",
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
