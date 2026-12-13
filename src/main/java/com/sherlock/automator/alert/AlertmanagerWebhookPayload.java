package com.sherlock.automator.alert;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;
import java.util.Map;

public record AlertmanagerWebhookPayload(
        String receiver,
        String status,
        @NotEmpty(message = "alerts list must contain at least one alert")
        List<@Valid AlertItemDto> alerts,
        Map<String, String> groupLabels,
        Map<String, String> commonLabels,
        Map<String, String> commonAnnotations,
        String externalURL,
        String groupKey
) {
}
