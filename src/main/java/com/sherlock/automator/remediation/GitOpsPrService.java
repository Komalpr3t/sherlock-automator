package com.sherlock.automator.remediation;

import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.diagnosis.DiagnosisResult;
import com.sherlock.automator.incident.Incident;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class GitOpsPrService {

    private static final Logger log = LoggerFactory.getLogger(GitOpsPrService.class);

    private final SherlockProperties properties;
    private final RestClient restClient;

    public GitOpsPrService(SherlockProperties properties, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.restClient = restClientBuilder.build();
    }

    @SuppressWarnings("unchecked")
    public Optional<String> createRemediationPullRequest(Incident incident, DiagnosisResult diagnosis, String proposedYaml) {
        SherlockProperties.GitOpsProperties gitops = properties.getGitops();
        if (!gitops.isEnabled()) {
            return Optional.empty();
        }
        if (gitops.getGithubToken() == null || gitops.getGithubToken().isBlank()
                || gitops.getGithubRepo() == null || gitops.getGithubRepo().isBlank()) {
            log.warn("GitOps PR skipped: githubRepo or GITHUB_TOKEN not configured");
            return Optional.empty();
        }
        if (proposedYaml == null || proposedYaml.isBlank()) {
            log.warn("GitOps PR skipped: no suggested YAML patch available for incident {}", incident.getId());
            return Optional.empty();
        }

        String apiBase = gitops.getGithubApiUrl() + "/repos/" + gitops.getGithubRepo();
        String token = gitops.getGithubToken();
        String branchName = "sherlock-fix-" + incident.getId().toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 4);

        try {
            Map<String, Object> refResp = restClient.get()
                    .uri(apiBase + "/git/ref/heads/" + gitops.getBaseBranch())
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github+json")
                    .retrieve()
                    .body(Map.class);
            Map<String, Object> obj = (Map<String, Object>) refResp.get("object");
            String baseSha = (String) obj.get("sha");

            restClient.post()
                    .uri(apiBase + "/git/refs")
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github+json")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("ref", "refs/heads/" + branchName, "sha", baseSha))
                    .retrieve()
                    .toBodilessEntity();

            Map<String, Object> fileResp = restClient.get()
                    .uri(apiBase + "/contents/" + gitops.getTargetFilePath() + "?ref=" + branchName)
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github+json")
                    .retrieve()
                    .body(Map.class);
            String fileSha = (String) fileResp.get("sha");

            restClient.put()
                    .uri(apiBase + "/contents/" + gitops.getTargetFilePath())
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github+json")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "message", "Sherlock Automator advisory fix for " + incident.getId(),
                            "content", Base64.getEncoder().encodeToString(proposedYaml.getBytes(StandardCharsets.UTF_8)),
                            "sha", fileSha,
                            "branch", branchName
                    ))
                    .retrieve()
                    .toBodilessEntity();

            Map<String, Object> prResp = restClient.post()
                    .uri(apiBase + "/pulls")
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github+json")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "title", "Sherlock Fix: " + diagnosis.category() + " for " + incident.getWorkloadName(),
                            "body", "Automated advisory PR generated for incident " + incident.getId()
                                    + "\n\nRoot cause: " + diagnosis.rootCause(),
                            "head", branchName,
                            "base", gitops.getBaseBranch()
                    ))
                    .retrieve()
                    .body(Map.class);

            String prUrl = prResp != null ? (String) prResp.get("html_url") : null;
            log.info("Created GitOps remediation PR for incident {}: {}", incident.getId(), prUrl);
            return Optional.ofNullable(prUrl);
        } catch (Exception ex) {
            log.error("Failed to create GitOps PR for incident {}: {}", incident.getId(), ex.getMessage());
            return Optional.empty();
        }
    }
}
