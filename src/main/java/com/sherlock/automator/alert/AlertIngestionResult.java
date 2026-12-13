package com.sherlock.automator.alert;

import java.util.List;

public record AlertIngestionResult(
        int processedAlerts,
        int createdIncidents,
        int deduplicatedIncidents,
        int resolvedAlertsHandled,
        int ignoredAlerts,
        List<String> incidentIds,
        String message
) {
}
