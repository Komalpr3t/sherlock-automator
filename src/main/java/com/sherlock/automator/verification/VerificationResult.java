package com.sherlock.automator.verification;

import java.time.Instant;

public record VerificationResult(
        VerificationStatus status,
        Instant verifiedAt,
        int attempts,
        boolean podReady,
        boolean deploymentAvailable,
        boolean failureCleared,
        String message,
        String observedPodPhase,
        int observedReadyReplicas,
        int observedDesiredReplicas
) {
}
