package com.sherlock.automator;

import com.sherlock.automator.kubernetes.KubernetesClusterHealth;
import com.sherlock.automator.kubernetes.KubernetesRemediationExecutor;
import com.sherlock.automator.kubernetes.KubernetesWorkloadInspector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "sherlock.kubernetes.enabled=false",
        "sherlock.security.webhook-token=secret-webhook-token",
        "sherlock.security.admin-token=secret-admin-token",
        "sherlock.remediation.require-approval-for-actions=ROLLOUT_RESTART_DEPLOYMENT",
        "sherlock.verification.initial-delay-millis=0",
        "sherlock.verification.poll-interval-millis=100",
        "sherlock.remediation.cooldown-seconds=0"
})
@AutoConfigureMockMvc
class SecurityAndApprovalIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private KubernetesWorkloadInspector workloadInspector;

    @MockitoBean
    private KubernetesRemediationExecutor remediationExecutor;

    @BeforeEach
    void setUp() {
        when(workloadInspector.checkHealth())
                .thenReturn(new KubernetesClusterHealth(true, true, "minikube", "Mocked"));
        when(workloadInspector.listDeployments(org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(List.of());
    }

    @Test
    void enforcesWebhookAndAdminTokensAndExecutesApprovalWorkflow() throws Exception {
        when(workloadInspector.inspectWorkload("default", "payments-1", "payments"))
                .thenReturn(TestFixtures.crashLoopSnapshot("default", "payments-1", "payments"))
                .thenReturn(TestFixtures.healthySnapshot("default", "payments-2", "payments", 2));
        when(remediationExecutor.rolloutRestartDeployment("default", "payments"))
                .thenReturn("Patched deployment default/payments");

        String payload = """
                {
                  "receiver": "sherlock-webhook",
                  "status": "firing",
                  "alerts": [
                    {
                      "status": "firing",
                      "labels": {
                        "alertname": "PodCrashed",
                        "namespace": "default",
                        "pod": "payments-1",
                        "deployment": "payments",
                        "severity": "critical"
                      }
                    }
                  ]
                }
                """;

        // 1. Missing webhook token is rejected with 401
        mockMvc.perform(post("/api/v1/alerts/webhook?sync=true")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized());

        // 2. Valid webhook token creates incident paused at AWAITING_APPROVAL
        MvcResult webhookRes = mockMvc.perform(post("/api/v1/alerts/webhook?sync=true")
                        .header("Authorization", "Bearer secret-webhook-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andReturn();

        String incidentId = com.jayway.jsonpath.JsonPath.read(
                webhookRes.getResponse().getContentAsString(), "$.incidentIds[0]");

        mockMvc.perform(get("/api/v1/incidents/" + incidentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("AWAITING_APPROVAL")));

        // 3. Approve without admin token is rejected with 401
        mockMvc.perform(post("/api/v1/incidents/" + incidentId + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"operator\":\"alice\"}"))
                .andExpect(status().isUnauthorized());

        // 4. Approve with admin token executes remediation & verifies recovery
        mockMvc.perform(post("/api/v1/incidents/" + incidentId + "/approve")
                        .header("X-Sherlock-Token", "secret-admin-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"operator\":\"alice\",\"comment\":\"Safe to restart\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("RESOLVED")))
                .andExpect(jsonPath("$.verificationResult.status", is("VERIFIED_HEALTHY")));
    }
}
