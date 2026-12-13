package com.sherlock.automator.diagnosis;

import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.kubernetes.ContainerStateSnapshot;
import com.sherlock.automator.kubernetes.PodSnapshot;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

@Component
public class ImagePullBackOffRule implements DiagnosisRule {

    private static final Set<String> IMAGE_ERRORS = Set.of(
            "ImagePullBackOff", "ErrImagePull", "InvalidImageName", "RegistryUnavailable"
    );

    @Override
    public int priority() {
        return 20;
    }

    @Override
    public Optional<DiagnosisResult> evaluate(WorkloadSnapshot snapshot, Incident incident, DiagnosisEvidence evidence) {
        PodSnapshot pod = snapshot.primaryPod();
        if (pod == null || pod.containers() == null) {
            return Optional.empty();
        }
        for (ContainerStateSnapshot container : pod.containers()) {
            if (container.waitingReason() != null && IMAGE_ERRORS.contains(container.waitingReason())) {
                return Optional.of(new DiagnosisResult(
                        DiagnosisCategory.IMAGE_PULL_BACK_OFF,
                        0.98,
                        "Container '" + container.containerName() + "' failed to pull image '" + container.image()
                                + "' (" + container.waitingReason() + ")",
                        "Kubernetes cannot pull container image: " + container.waitingMessage(),
                        "Verify image name, tag, registry credentials (imagePullSecrets), and network access. Automatic restart cannot fix an invalid image.",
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
