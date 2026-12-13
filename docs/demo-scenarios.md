# Demonstration Scenarios

You can demonstrate Sherlock Automator either **standalone with simulated Alertmanager payloads** or **against a real Minikube Kubernetes cluster**.

## Scenario 1: Local Standalone Verification (Simulated Payloads)

1. Start Sherlock Automator:
   ```bash
   mvn spring-boot:run
   ```
2. Open the Observability Dashboard at `http://localhost:8080`.
3. Send a simulated Alertmanager payload (or use the Dashboard "Simulate Alertmanager Webhook" panel):
   ```bash
   curl -X POST "http://localhost:8080/api/v1/alerts/webhook?sync=true" \
     -H "Content-Type: application/json" \
     -d @samples/alerts/crashloop-alert.json
   ```
4. Send the exact same payload a second time to verify **alert deduplication** (`deduplicatedIncidents: 1`, `occurrenceCount: 2`).
5. Inspect incidents, diagnosis, remediation logs, and audit events:
   ```bash
   curl http://localhost:8080/api/v1/incidents
   curl http://localhost:8080/api/v1/monitoring/overview
   curl http://localhost:8080/api/v1/audit
   ```

## Scenario 2: Live Minikube Self-Healing vs Non-Recoverable Escalation

1. Start Minikube and deploy Sherlock RBAC & app (or run locally connected to your active `kubectl` context):
   ```bash
   minikube start
   kubectl apply -f k8s/target-app/healthy-demo-app.yaml
   kubectl apply -f k8s/target-app/broken-deployment.yaml
   kubectl apply -f k8s/target-app/imagepull-broken.yaml
   ```
2. **OOMKilled (`broken-app`) — Safe Escalation**:
   - Trigger an alert targeting the `broken-app` pod (which uses 200M under a 20Mi memory limit).
   - Sherlock inspects pod container termination (`OOMKilled`, exit code `137`), diagnoses `OOM_KILLED` (`autoRemediable=false`), **refuses** to blindly loop restarts, and marks the incident `ESCALATED` with a memory-limit increase recommendation.
3. **ImagePullBackOff (`bad-image-app`) — Safe Escalation**:
   - Trigger an alert targeting the `bad-image-app` pod.
   - Sherlock diagnoses `IMAGE_PULL_BACK_OFF` (`autoRemediable=false`) and escalates without futile restarts.
4. **Controlled Recovery (`web-demo`) — Rollout Restart + Verification**:
   - Scale `web-demo` down or inject a transient pod failure, then send `POST /api/v1/alerts/webhook`.
   - Sherlock diagnoses `INSUFFICIENT_REPLICAS` or `CRASH_LOOP_BACK_OFF`, checks `RemediationPolicyService`, executes controlled remediation, polls Kubernetes via `RecoveryVerificationService`, and marks the incident `RESOLVED` only after confirming pod readiness and deployment availability.

## Scenario 3: Manual Approval Gate

Enable approval for rollout restarts:
```bash
SHERLOCK_REQUIRE_APPROVAL_SINGLE_REPLICA=true mvn spring-boot:run
```
Incoming single-replica restart incidents pause at `AWAITING_APPROVAL` until an operator approves via the Dashboard button or:
```bash
curl -X POST http://localhost:8080/api/v1/incidents/<INCIDENT_ID>/approve \
  -H "Content-Type: application/json" \
  -d '{"operator":"sre-lead","comment":"Approved maintenance restart"}'
```
