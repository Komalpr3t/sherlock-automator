package com.sherlock.automator.diagnosis;

import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.kubernetes.ContainerStateSnapshot;
import com.sherlock.automator.kubernetes.PodSnapshot;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
public class CrashLoopBackOffRule implements DiagnosisRule {

    @Override
    public int priority() {
        return 40;
    }

    @Override
    public Optional<DiagnosisResult> evaluate(WorkloadSnapshot snapshot, Incident incident, DiagnosisEvidence evidence) {
        PodSnapshot pod = snapshot.primaryPod();
        if (pod == null || pod.containers() == null) {
            return Optional.empty();
        }

        for (ContainerStateSnapshot container : pod.containers()) {
            String waiting = container.waitingReason();
            if ("CreateContainerConfigError".equalsIgnoreCase(waiting)
                    || "CreateContainerError".equalsIgnoreCase(waiting)) {
                return Optional.of(new DiagnosisResult(
                        DiagnosisCategory.CONFIG_ERROR,
                        0.95,
                        "Container '" + container.containerName() + "' failed configuration: " + waiting,
                        "Missing ConfigMap, Secret, or invalid container runtime configuration.",
                        "Fix missing ConfigMap/Secret or container spec; automatic restart will not repair configuration errors.",
                        false,
                        evidence,
                        null,
                        null,
                        Instant.now()
                ));
            }
            if ("CrashLoopBackOff".equalsIgnoreCase(waiting)) {
                boolean hasResolvedDeployment = snapshot.deployment() != null || (pod.resolvedDeploymentName() != null && !pod.resolvedDeploymentName().isBlank());
                String action = hasResolvedDeployment
                        ? "Perform controlled deployment rollout restart or delete failed pod for controller recreation."
                        : "Delete failed controlled pod so controller recreates it.";
                return Optional.of(new DiagnosisResult(
                        DiagnosisCategory.CRASH_LOOP_BACK_OFF,
                        0.92,
                        "Container '" + container.containerName() + "' is in CrashLoopBackOff (restarts=" + container.restartCount() + ")",
                        "Pod is repeatedly crashing and entering exponential CrashLoopBackOff.",
                        action,
                        pod.isControlled(),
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
