package com.sherlock.automator.diagnosis;

import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.kubernetes.DeploymentSnapshot;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
public class InsufficientReplicasRule implements DiagnosisRule {

    private final SherlockProperties properties;

    public InsufficientReplicasRule(SherlockProperties properties) {
        this.properties = properties;
    }

    @Override
    public int priority() {
        return 50;
    }

    @Override
    public Optional<DiagnosisResult> evaluate(WorkloadSnapshot snapshot, Incident incident, DiagnosisEvidence evidence) {
        DeploymentSnapshot dep = snapshot.deployment();
        if (dep == null) {
            return Optional.empty();
        }
        int expected = incident.getExpectedReplicas() != null
                ? incident.getExpectedReplicas()
                : Math.max(dep.desiredReplicas(), properties.getRemediation().getDefaultExpectedReplicas());

        if (dep.desiredReplicas() < expected || dep.availableReplicas() < dep.desiredReplicas()) {
            return Optional.of(new DiagnosisResult(
                    DiagnosisCategory.INSUFFICIENT_REPLICAS,
                    0.90,
                    "Deployment '" + dep.name() + "' has " + dep.availableReplicas() + "/" + expected
                            + " available replicas (spec.replicas=" + dep.desiredReplicas() + ")",
                    "Deployment replica availability is below expected count.",
                    dep.desiredReplicas() < expected
                            ? "Scale deployment back to expected replica count (" + expected + ")."
                            : "Trigger controlled rollout restart to replace unavailable pods.",
                    true,
                    evidence,
                    null,
                    null,
                    Instant.now()
            ));
        }
        return Optional.empty();
    }
}
