package com.sherlock.automator.configuration;

public class KubernetesOperationException extends RuntimeException {
    public KubernetesOperationException(String message, Throwable cause) {
        super(message, cause);
    }

    public KubernetesOperationException(String message) {
        super(message);
    }
}
