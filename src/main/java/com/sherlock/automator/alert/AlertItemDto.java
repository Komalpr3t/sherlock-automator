package com.sherlock.automator.alert;

import jakarta.validation.constraints.NotEmpty;

import java.util.Map;

public record AlertItemDto(
        String status,
        @NotEmpty(message = "alert labels must not be empty")
        Map<String, String> labels,
        Map<String, String> annotations,
        String startsAt,
        String endsAt,
        String generatorURL,
        String fingerprint
) {
    public String effectiveStatus() {
        return (status == null || status.isBlank()) ? "firing" : status.trim().toLowerCase();
    }
}
