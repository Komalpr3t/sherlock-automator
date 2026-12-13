package com.sherlock.automator.diagnosis;

import com.sherlock.automator.configuration.SherlockProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.Optional;

@Service
public class LlmAdvisoryService {

    private static final Logger log = LoggerFactory.getLogger(LlmAdvisoryService.class);

    private final SherlockProperties properties;
    private final RestClient restClient;

    public LlmAdvisoryService(SherlockProperties properties, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.restClient = restClientBuilder.build();
    }

    @SuppressWarnings("unchecked")
    public Optional<LlmAdvice> generateAdvisory(DiagnosisResult deterministicResult, String deploymentResources) {
        if (!properties.getLlm().isEnabled()) {
            return Optional.empty();
        }
        String prompt = """
                You are a Kubernetes SRE advisor. Do not execute changes; provide only a brief root-cause explanation and, if memory-related, a safe YAML resources snippet.
                Category: %s
                Root Cause: %s
                Pod Logs Excerpt: %s
                Current Deployment Resources: %s
                """.formatted(
                deterministicResult.category(),
                deterministicResult.rootCause(),
                deterministicResult.evidence() != null ? deterministicResult.evidence().logExcerpt() : "",
                deploymentResources != null ? deploymentResources : "unknown"
        );
        try {
            Map<String, Object> body = Map.of(
                    "model", properties.getLlm().getModel(),
                    "prompt", prompt,
                    "stream", false
            );
            Map<String, Object> response = restClient.post()
                    .uri(properties.getLlm().getOllamaUrl())
                    .body(body)
                    .retrieve()
                    .body(Map.class);
            if (response != null && response.get("response") instanceof String text && !text.isBlank()) {
                return Optional.of(new LlmAdvice(text.trim(), null));
            }
        } catch (Exception ex) {
            log.warn("LLM advisory call failed (deterministic diagnosis unaffected): {}", ex.getMessage());
        }
        return Optional.empty();
    }

    public record LlmAdvice(String explanation, String suggestedYamlPatch) {
    }
}
