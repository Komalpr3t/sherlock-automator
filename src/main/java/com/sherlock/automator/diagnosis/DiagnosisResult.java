package com.sherlock.automator.diagnosis;

import java.time.Instant;

public record DiagnosisResult(
        DiagnosisCategory category,
        double confidence,
        String rootCause,
        String summary,
        String recommendedAction,
        boolean autoRemediable,
        DiagnosisEvidence evidence,
        String llmExplanation,
        String llmSuggestedPatch,
        Instant diagnosedAt
) {
    public DiagnosisResult withLlmAdvisory(String explanation, String suggestedPatch) {
        return new DiagnosisResult(
                category,
                confidence,
                rootCause,
                summary,
                recommendedAction,
                autoRemediable,
                evidence,
                explanation,
                suggestedPatch,
                diagnosedAt
        );
    }
}
