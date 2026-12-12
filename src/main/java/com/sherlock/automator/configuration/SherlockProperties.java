package com.sherlock.automator.configuration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Validated
@ConfigurationProperties(prefix = "sherlock")
public class SherlockProperties {

    @NotBlank
    private String clusterName = "minikube";

    @Min(1)
    private long deduplicationWindowSeconds = 300;

    @Valid
    private KubernetesProperties kubernetes = new KubernetesProperties();

    @Valid
    private PrometheusProperties prometheus = new PrometheusProperties();

    @Valid
    private RemediationProperties remediation = new RemediationProperties();

    @Valid
    private VerificationProperties verification = new VerificationProperties();

    @Valid
    private SecurityProperties security = new SecurityProperties();

    @Valid
    private LlmProperties llm = new LlmProperties();

    @Valid
    private GitOpsProperties gitops = new GitOpsProperties();

    public String getClusterName() { return clusterName; }
    public void setClusterName(String clusterName) { this.clusterName = clusterName; }

    public long getDeduplicationWindowSeconds() { return deduplicationWindowSeconds; }
    public void setDeduplicationWindowSeconds(long deduplicationWindowSeconds) { this.deduplicationWindowSeconds = deduplicationWindowSeconds; }

    public KubernetesProperties getKubernetes() { return kubernetes; }
    public void setKubernetes(KubernetesProperties kubernetes) { this.kubernetes = kubernetes; }

    public PrometheusProperties getPrometheus() { return prometheus; }
    public void setPrometheus(PrometheusProperties prometheus) { this.prometheus = prometheus; }

    public RemediationProperties getRemediation() { return remediation; }
    public void setRemediation(RemediationProperties remediation) { this.remediation = remediation; }

    public VerificationProperties getVerification() { return verification; }
    public void setVerification(VerificationProperties verification) { this.verification = verification; }

    public SecurityProperties getSecurity() { return security; }
    public void setSecurity(SecurityProperties security) { this.security = security; }

    public LlmProperties getLlm() { return llm; }
    public void setLlm(LlmProperties llm) { this.llm = llm; }

    public GitOpsProperties getGitops() { return gitops; }
    public void setGitops(GitOpsProperties gitops) { this.gitops = gitops; }

    public static class KubernetesProperties {
        private boolean enabled = true;
        private String kubeconfigPath = "";
        @Min(5) @Max(500)
        private int logTailLines = 40;
        @Min(1) @Max(60)
        private int requestTimeoutSeconds = 10;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getKubeconfigPath() { return kubeconfigPath; }
        public void setKubeconfigPath(String kubeconfigPath) { this.kubeconfigPath = kubeconfigPath; }
        public int getLogTailLines() { return logTailLines; }
        public void setLogTailLines(int logTailLines) { this.logTailLines = logTailLines; }
        public int getRequestTimeoutSeconds() { return requestTimeoutSeconds; }
        public void setRequestTimeoutSeconds(int requestTimeoutSeconds) { this.requestTimeoutSeconds = requestTimeoutSeconds; }
    }

    public static class PrometheusProperties {
        private boolean enabled = false;
        private String baseUrl = "http://prometheus-k8s.monitoring.svc.cluster.local:9090";
        private boolean pollEnabled = false;
        @Min(5)
        private int pollIntervalSeconds = 60;
        @Min(1)
        private int connectTimeoutSeconds = 5;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public boolean isPollEnabled() { return pollEnabled; }
        public void setPollEnabled(boolean pollEnabled) { this.pollEnabled = pollEnabled; }
        public int getPollIntervalSeconds() { return pollIntervalSeconds; }
        public void setPollIntervalSeconds(int pollIntervalSeconds) { this.pollIntervalSeconds = pollIntervalSeconds; }
        public int getConnectTimeoutSeconds() { return connectTimeoutSeconds; }
        public void setConnectTimeoutSeconds(int connectTimeoutSeconds) { this.connectTimeoutSeconds = connectTimeoutSeconds; }
    }

    public static class RemediationProperties {
        private boolean autoRemediate = true;
        private boolean requireApprovalForSingleReplica = false;
        private Set<String> requireApprovalForActions = new HashSet<>();
        @Min(1) @Max(10)
        private int maxRetriesPerIncident = 2;
        @Min(0)
        private long cooldownSeconds = 120;
        @Min(1)
        private int defaultExpectedReplicas = 1;
        @Min(1) @Max(50)
        private int maxAllowedReplicas = 10;
        @Min(1)
        private int excessiveRestartThreshold = 5;

        public boolean isAutoRemediate() { return autoRemediate; }
        public void setAutoRemediate(boolean autoRemediate) { this.autoRemediate = autoRemediate; }
        public boolean isRequireApprovalForSingleReplica() { return requireApprovalForSingleReplica; }
        public void setRequireApprovalForSingleReplica(boolean requireApprovalForSingleReplica) { this.requireApprovalForSingleReplica = requireApprovalForSingleReplica; }
        public Set<String> getRequireApprovalForActions() { return requireApprovalForActions; }
        public void setRequireApprovalForActions(Set<String> requireApprovalForActions) { this.requireApprovalForActions = requireApprovalForActions; }
        public int getMaxRetriesPerIncident() { return maxRetriesPerIncident; }
        public void setMaxRetriesPerIncident(int maxRetriesPerIncident) { this.maxRetriesPerIncident = maxRetriesPerIncident; }
        public long getCooldownSeconds() { return cooldownSeconds; }
        public void setCooldownSeconds(long cooldownSeconds) { this.cooldownSeconds = cooldownSeconds; }
        public int getDefaultExpectedReplicas() { return defaultExpectedReplicas; }
        public void setDefaultExpectedReplicas(int defaultExpectedReplicas) { this.defaultExpectedReplicas = defaultExpectedReplicas; }
        public int getMaxAllowedReplicas() { return maxAllowedReplicas; }
        public void setMaxAllowedReplicas(int maxAllowedReplicas) { this.maxAllowedReplicas = maxAllowedReplicas; }
        public int getExcessiveRestartThreshold() { return excessiveRestartThreshold; }
        public void setExcessiveRestartThreshold(int excessiveRestartThreshold) { this.excessiveRestartThreshold = excessiveRestartThreshold; }
    }

    public static class VerificationProperties {
        private boolean enabled = true;
        @Min(0)
        private long initialDelayMillis = 3000;
        @Min(1) @Max(20)
        private int maxAttempts = 5;
        @Min(100)
        private long pollIntervalMillis = 3000;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public long getInitialDelayMillis() { return initialDelayMillis; }
        public void setInitialDelayMillis(long initialDelayMillis) { this.initialDelayMillis = initialDelayMillis; }
        public int getMaxAttempts() { return maxAttempts; }
        public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
        public long getPollIntervalMillis() { return pollIntervalMillis; }
        public void setPollIntervalMillis(long pollIntervalMillis) { this.pollIntervalMillis = pollIntervalMillis; }
    }

    public static class SecurityProperties {
        private List<String> allowedNamespaces = new ArrayList<>(List.of("default", "demo", "staging"));
        private List<String> blockedNamespaces = new ArrayList<>(List.of("kube-system", "kube-public", "kube-node-lease", "monitoring", "sherlock-system"));
        private List<String> allowedWorkloads = new ArrayList<>();
        private List<String> blockedWorkloads = new ArrayList<>(List.of("sherlock-automator", "prometheus", "alertmanager"));
        private String webhookToken = "";
        private String adminToken = "";

        public List<String> getAllowedNamespaces() { return allowedNamespaces; }
        public void setAllowedNamespaces(List<String> allowedNamespaces) { this.allowedNamespaces = allowedNamespaces; }
        public List<String> getBlockedNamespaces() { return blockedNamespaces; }
        public void setBlockedNamespaces(List<String> blockedNamespaces) { this.blockedNamespaces = blockedNamespaces; }
        public List<String> getAllowedWorkloads() { return allowedWorkloads; }
        public void setAllowedWorkloads(List<String> allowedWorkloads) { this.allowedWorkloads = allowedWorkloads; }
        public List<String> getBlockedWorkloads() { return blockedWorkloads; }
        public void setBlockedWorkloads(List<String> blockedWorkloads) { this.blockedWorkloads = blockedWorkloads; }
        public String getWebhookToken() { return webhookToken; }
        public void setWebhookToken(String webhookToken) { this.webhookToken = webhookToken; }
        public String getAdminToken() { return adminToken; }
        public void setAdminToken(String adminToken) { this.adminToken = adminToken; }
    }

    public static class LlmProperties {
        private boolean enabled = false;
        private String ollamaUrl = "http://localhost:11434/api/generate";
        private String model = "tinyllama";
        @Min(1)
        private int timeoutSeconds = 15;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getOllamaUrl() { return ollamaUrl; }
        public void setOllamaUrl(String ollamaUrl) { this.ollamaUrl = ollamaUrl; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public int getTimeoutSeconds() { return timeoutSeconds; }
        public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
    }

    public static class GitOpsProperties {
        private boolean enabled = false;
        private String githubApiUrl = "https://api.github.com";
        private String githubRepo = "";
        private String baseBranch = "main";
        private String targetFilePath = "k8s/target-app/broken-deployment.yaml";
        private String githubToken = "";

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getGithubApiUrl() { return githubApiUrl; }
        public void setGithubApiUrl(String githubApiUrl) { this.githubApiUrl = githubApiUrl; }
        public String getGithubRepo() { return githubRepo; }
        public void setGithubRepo(String githubRepo) { this.githubRepo = githubRepo; }
        public String getBaseBranch() { return baseBranch; }
        public void setBaseBranch(String baseBranch) { this.baseBranch = baseBranch; }
        public String getTargetFilePath() { return targetFilePath; }
        public void setTargetFilePath(String targetFilePath) { this.targetFilePath = targetFilePath; }
        public String getGithubToken() { return githubToken; }
        public void setGithubToken(String githubToken) { this.githubToken = githubToken; }
    }
}
