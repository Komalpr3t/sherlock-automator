package com.sherlock.automator.remediation;

public enum RemediationActionType {
    ROLLOUT_RESTART_DEPLOYMENT,
    DELETE_FAILED_POD,
    SCALE_DEPLOYMENT_TO_DESIRED,
    REPORT_ONLY,
    CREATE_GITOPS_PR,
    NONE
}
