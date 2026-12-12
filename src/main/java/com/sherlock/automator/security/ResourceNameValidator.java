package com.sherlock.automator.security;

import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

@Component
public class ResourceNameValidator {

    private static final Pattern K8S_NAME_PATTERN = Pattern.compile("^[a-z0-9]([-a-z0-9.]*[a-z0-9])?$");
    private static final int MAX_K8S_NAME_LENGTH = 253;

    public boolean isValidKubernetesName(String name) {
        if (name == null || name.isBlank() || name.length() > MAX_K8S_NAME_LENGTH) {
            return false;
        }
        return K8S_NAME_PATTERN.matcher(name).matches();
    }

    public String requireValidKubernetesName(String name, String fieldName) {
        if (!isValidKubernetesName(name)) {
            throw new IllegalArgumentException(
                    "Invalid Kubernetes identifier for '" + fieldName + "': must match RFC 1123 lowercase format");
        }
        return name;
    }

    public String sanitizeAlertText(String input, int maxLength) {
        if (input == null) {
            return "";
        }
        String cleaned = input.replaceAll("[\\r\\n\\t]+", " ").trim();
        if (cleaned.length() > maxLength) {
            return cleaned.substring(0, maxLength) + "...";
        }
        return cleaned;
    }
}
