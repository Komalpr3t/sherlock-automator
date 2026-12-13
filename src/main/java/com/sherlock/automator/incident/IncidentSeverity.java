package com.sherlock.automator.incident;

public enum IncidentSeverity {
    CRITICAL,
    HIGH,
    MEDIUM,
    LOW,
    INFO;

    public static IncidentSeverity fromLabel(String value) {
        if (value == null || value.isBlank()) {
            return MEDIUM;
        }
        return switch (value.trim().toLowerCase()) {
            case "critical", "page", "p1" -> CRITICAL;
            case "high", "error", "p2" -> HIGH;
            case "warning", "warn", "medium", "p3" -> MEDIUM;
            case "low", "p4" -> LOW;
            default -> INFO;
        };
    }
}
