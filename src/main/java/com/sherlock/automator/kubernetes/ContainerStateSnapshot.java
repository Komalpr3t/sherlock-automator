package com.sherlock.automator.kubernetes;

public record ContainerStateSnapshot(
        String containerName,
        String image,
        boolean ready,
        int restartCount,
        String waitingReason,
        String waitingMessage,
        String terminatedReason,
        Integer terminatedExitCode,
        String lastTerminatedReason,
        Integer lastTerminatedExitCode,
        Long memoryLimitBytes
) {
}
