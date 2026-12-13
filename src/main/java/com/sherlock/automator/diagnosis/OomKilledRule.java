package com.sherlock.automator.diagnosis;

import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.kubernetes.ContainerStateSnapshot;
import com.sherlock.automator.kubernetes.PodSnapshot;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
public class OomKilledRule implements DiagnosisRule {

    @Override
    public int priority() {
        return 10;
    }

    @Override
    public Optional<DiagnosisResult> evaluate(WorkloadSnapshot snapshot, Incident incident, DiagnosisEvidence evidence) {
        PodSnapshot pod = snapshot.primaryPod();
        if (pod == null || pod.containers() == null) {
            return Optional.empty();
        }

        for (ContainerStateSnapshot container : pod.containers()) {
            boolean oomReason = "OOMKilled".equalsIgnoreCase(container.terminatedReason())
                    || "OOMKilled".equalsIgnoreCase(container.lastTerminatedReason());
            boolean exit137 = Integer.valueOf(137).equals(container.terminatedExitCode())
                    || Integer.valueOf(137).equals(container.lastTerminatedExitCode());
            boolean oomEvent = DiagnosisSupport.hasEventReason(snapshot, "OOMKilling");

            if (oomReason || exit137 || oomEvent) {
                String limitInfo = container.memoryLimitBytes() != null
                        ? " (configured memory limit: " + (container.memoryLimitBytes() / (1024 * 1024)) + "Mi)"
                        : "";
                return Optional.of(new DiagnosisResult(
                        DiagnosisCategory.OOM_KILLED,
                        0.97,
                        "Container '" + container.containerName() + "' terminated due to OOMKilled / exit code 137" + limitInfo,
                        "Pod " + pod.name() + " exceeded memory limit and was killed by the kernel OOM killer.",
                        "Increase container memory limits in deployment manifest (via GitOps PR or manual review); pod restart alone will repeat the OOM crash.",
                        false,
                        evidence,
                        null,
                        null,
                        Instant.now()
                ));
            }
        }
        return Optional.empty();
    }
}
