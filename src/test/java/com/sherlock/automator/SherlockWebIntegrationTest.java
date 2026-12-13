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

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "sherlock.kubernetes.enabled=false",
        "sherlock.verification.initial-delay-millis=0",
        "sherlock.verification.poll-interval-millis=100",
        "sherlock.remediation.cooldown-seconds=0"
})
@AutoConfigureMockMvc
class SherlockWebIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private KubernetesWorkloadInspector workloadInspector;

    @MockitoBean
    private KubernetesRemediationExecutor remediationExecutor;

    @BeforeEach
    void setUp() {
        when(workloadInspector.checkHealth())
                .thenReturn(new KubernetesClusterHealth(true, true, "minikube", "Mocked test cluster"));
        when(workloadInspector.listDeployments(org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(List.of());
    }

    @Test
    void fullEndToEndWebhookDiagnoseRemediateAndVerifyFlow() throws Exception {
        when(workloadInspector.inspectWorkload("default", "web-crash-1", "web-crash"))
                .thenReturn(TestFixtures.crashLoopSnapshot("default", "web-crash-1", "web-crash"))
                .thenReturn(TestFixtures.healthySnapshot("default", "web-crash-2", "web-crash", 2));
        when(remediationExecutor.rolloutRestartDeployment("default", "web-crash"))
                .thenReturn("Patched deployment default/web-crash");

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
                        "pod": "web-crash-1",
                        "deployment": "web-crash",
                        "severity": "critical"
                      },
                      "annotations": {
                        "summary": "Pod web-crash-1 is crashing"
                      }
                    }
                  ]
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/alerts/webhook?sync=true")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdIncidents", is(1)))
                .andExpect(jsonPath("$.incidentIds", hasSize(1)))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        String incidentId = com.jayway.jsonpath.JsonPath.read(body, "$.incidentIds[0]");

        mockMvc.perform(get("/api/v1/incidents/" + incidentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("RESOLVED")))
                .andExpect(jsonPath("$.diagnosis.category", is("CRASH_LOOP_BACK_OFF")))
                .andExpect(jsonPath("$.remediationAttempts[0].status", is("EXECUTED")))
                .andExpect(jsonPath("$.verificationResult.status", is("VERIFIED_HEALTHY")));

        mockMvc.perform(get("/api/v1/monitoring/overview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalIncidents", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.resolvedIncidents", greaterThanOrEqualTo(1)));

        mockMvc.perform(get("/api/v1/audit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(3))));
    }

    @Test
    void supportsLegacyAlertEndpointAndReturnsStructuredErrorForBadPayload() throws Exception {
        when(workloadInspector.inspectWorkload("default", "broken-app-xyz", null))
                .thenReturn(TestFixtures.oomKilledSnapshot("default", "broken-app-xyz", "broken-app"));

        String legacyPayload = """
                {
                  "alerts": [
                    {
                      "labels": {
                        "alertname": "PodCrashed",
                        "pod": "broken-app-xyz",
                        "namespace": "default"
                      }
                    }
                  ]
                }
                """;

        mockMvc.perform(post("/alert?sync=true")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(legacyPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdIncidents", is(1)));

        mockMvc.perform(post("/api/v1/alerts/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"alerts\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("Bad Request")));

        mockMvc.perform(get("/api/v1/incidents/INC-DOES-NOT-EXIST"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status", is(404)));
    }
}
