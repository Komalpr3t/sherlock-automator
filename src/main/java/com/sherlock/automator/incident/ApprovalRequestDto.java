package com.sherlock.automator.incident;

import jakarta.validation.constraints.NotBlank;

public record ApprovalRequestDto(
        @NotBlank(message = "operator is required")
        String operator,
        String comment
) {
}
