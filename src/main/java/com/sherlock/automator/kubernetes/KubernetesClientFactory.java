package com.sherlock.automator.kubernetes;

import com.sherlock.automator.configuration.SherlockProperties;
import io.kubernetes.client.openapi.ApiClient;
import io.kubernetes.client.openapi.Configuration;
import io.kubernetes.client.openapi.apis.AppsV1Api;
import io.kubernetes.client.openapi.apis.CoreV1Api;
import io.kubernetes.client.util.Config;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Component
public class KubernetesClientFactory {

    private static final Logger log = LoggerFactory.getLogger(KubernetesClientFactory.class);

    private final SherlockProperties properties;
    private volatile ApiClient apiClient;
    private volatile CoreV1Api coreV1Api;
    private volatile AppsV1Api appsV1Api;
    private volatile String initError;

    public KubernetesClientFactory(SherlockProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    public void initialize() {
        if (!properties.getKubernetes().isEnabled()) {
            this.initError = "Kubernetes client integration is disabled by configuration";
            log.info(this.initError);
            return;
        }
        try {
            ApiClient client;
            String customPath = properties.getKubernetes().getKubeconfigPath();
            if (customPath != null && !customPath.isBlank() && Files.exists(Path.of(customPath))) {
                client = Config.fromConfig(customPath);
                log.info("Initialized Kubernetes client from kubeconfig path: {}", customPath);
            } else {
                client = Config.defaultClient();
                log.info("Initialized Kubernetes client using default cluster/kubeconfig discovery");
            }
            int timeoutSeconds = properties.getKubernetes().getRequestTimeoutSeconds();
            client.setHttpClient(client.getHttpClient().newBuilder()
                    .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
                    .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
                    .build());
            Configuration.setDefaultApiClient(client);
            this.apiClient = client;
            this.coreV1Api = new CoreV1Api(client);
            this.appsV1Api = new AppsV1Api(client);
            this.initError = null;
        } catch (IOException | RuntimeException ex) {
            this.initError = ex.getMessage();
            log.warn("Kubernetes client could not connect at startup ({}). Cluster inspection will report unavailable until configured.", ex.getMessage());
        }
    }

    public boolean isAvailable() {
        return properties.getKubernetes().isEnabled() && apiClient != null && coreV1Api != null && appsV1Api != null;
    }

    public Optional<CoreV1Api> coreV1Api() {
        return Optional.ofNullable(coreV1Api);
    }

    public Optional<AppsV1Api> appsV1Api() {
        return Optional.ofNullable(appsV1Api);
    }

    public Optional<ApiClient> apiClient() {
        return Optional.ofNullable(apiClient);
    }

    public String getInitError() {
        return initError;
    }
}
