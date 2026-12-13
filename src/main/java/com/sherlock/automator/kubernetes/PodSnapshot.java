package com.sherlock.automator.kubernetes;

import java.util.List;

public record PodSnapshot(
        String name,
        String namespace,
        String phase,
        boolean ready,
        String ownerKind,
        String ownerName,
        String resolvedDeploymentName,
        String nodeName,
        String reason,
        String message,
        List<ContainerStateSnapshot> containers,
        String logsExcerpt
) {
    public int totalRestarts() {
        return containers == null ? 0 : containers.stream().mapToInt(ContainerStateSnapshot::restartCount).sum();
    }

    public boolean isControlled() {
        return ownerKind != null && !ownerKind.isBlank() && ownerName != null && !ownerName.isBlank();
    }
}
