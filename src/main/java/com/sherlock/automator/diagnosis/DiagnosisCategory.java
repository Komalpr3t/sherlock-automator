package com.sherlock.automator.diagnosis;

public enum DiagnosisCategory {
    OOM_KILLED,
    CRASH_LOOP_BACK_OFF,
    IMAGE_PULL_BACK_OFF,
    FAILED_SCHEDULING,
    INSUFFICIENT_REPLICAS,
    EXCESSIVE_RESTARTS,
    UNHEALTHY_WORKLOAD,
    CONFIG_ERROR,
    HEALTHY_OR_UNKNOWN
}
