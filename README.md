# Sherlock Automator (Java / Spring Boot)

**Sherlock Automator** is an automated Kubernetes monitoring, diagnosis, and safe remediation agent built with **Java 21**, **Spring Boot 3.4**, **Maven**, and the official **Kubernetes Java Client**.

It receives Prometheus Alertmanager webhooks, deduplicates and tracks incidents, inspects live Kubernetes workloads and Prometheus metrics, applies deterministic SRE diagnosis rules, enforces least-privilege security policies with cooldowns and retry limits, executes controlled remediations, and **verifies actual workload recovery** before marking any incident resolved.

> Migrated from the original Python prototype in `agent/`. See [docs/migration-mapping.md](docs/migration-mapping.md) for the complete Python-to-Java component mapping.

---

## Architecture

```mermaid
flowchart LR
    Prometheus --> Alertmanager --> Webhook["POST /api/v1/alerts/webhook"]
    Webhook --> Ingestion["AlertIngestionService (Validate + Deduplicate)"]
    Ingestion --> Incidents["IncidentService"]
    Incidents --> Diagnosis["DiagnosisService (K8s Inspector + Deterministic Rules)"]
    Diagnosis --> Remediation["RemediationService (Policy + Cooldown + Retry Guard)"]
    Remediation --> K8s["Kubernetes API (Rollout Restart / Delete Pod / Scale)"]
    Remediation --> Verify["RecoveryVerificationService (Re-query K8s)"]
    Verify --> Incidents
    Incidents --> Dashboard["Observability Dashboard (/) & Actuator (/actuator/prometheus)"]
```

Full diagrams and state transitions: [docs/architecture.md](docs/architecture.md).

---

## Key Features & Package Structure

Under `com.sherlock.automator`:

- **`alert`**: Prometheus Alertmanager v4 webhook ingestion (`/api/v1/alerts/webhook` and legacy `/alert`), RFC 1123 validation, `firing`/`resolved` handling, and active-incident deduplication.
- **`incident`**: Unique incident IDs (`INC-*`), timestamps, lifecycle state machine (`OPEN`, `DIAGNOSING`, `DIAGNOSED`, `AWAITING_APPROVAL`, `REMEDIATING`, `VERIFYING`, `RESOLVED`, `FAILED`, `ESCALATED`), and workflow orchestration.
- **`kubernetes`**: Official `io.kubernetes:client-java` integration resolving `Pod -> ReplicaSet -> Deployment`, reading pod statuses, container states/exit codes, restart counts, warning events, container logs, and executing controlled rollout restarts, graceful pod deletions, and scaling.
- **`monitoring`**: Prometheus HTTP API client (`/api/v1/query`, `/api/v1/alerts`, `/-/healthy`), Micrometer metrics (`/actuator/prometheus`), and dashboard overview aggregation.
- **`diagnosis`**: Priority-ordered deterministic rules (`OOMKilled`, `ImagePullBackOff`, `FailedScheduling`, `CrashLoopBackOff`, `InsufficientReplicas`, `ExcessiveRestarts`, `UnhealthyWorkload`) plus optional non-authoritative Ollama LLM advisory (`sherlock.llm.enabled=false` by default).
- **`remediation`**: Eligibility-checked recovery (`ROLLOUT_RESTART_DEPLOYMENT`, `DELETE_FAILED_POD`, `SCALE_DEPLOYMENT_TO_DESIRED`, `REPORT_ONLY`), per-workload cooldowns, retry limits, manual approval gate, and optional GitOps PR creation via GitHub REST API.
- **`verification`**: Post-remediation Kubernetes re-query verifying pod `Ready=True`, deployment `availableReplicas >= desiredReplicas`, and clearance of the original failure condition before marking `RESOLVED`.
- **`security`**: Namespace allowlist/denylist (`kube-system`, `kube-public`, `kube-node-lease`, `monitoring` protected), workload protection, optional bearer/header token authentication (`SHERLOCK_WEBHOOK_TOKEN`, `SHERLOCK_ADMIN_TOKEN`), and input sanitization.
- **`audit`**: Structured SLF4J audit log (`SHERLOCK_AUDIT`) and queryable audit trail (`GET /api/v1/audit`).
- **`configuration`**: Validated `@ConfigurationProperties` (`SherlockProperties`), `RestClientConfig`, `AsyncConfig`, and centralized `@RestControllerAdvice` (`GlobalExceptionHandler`).

---

## REST API & Observability Dashboard

- **Dashboard UI**: `http://localhost:8080/`
- **Alertmanager Webhook**: `POST /api/v1/alerts/webhook` (and legacy `POST /alert`)
- **Incidents**:
  - `GET /api/v1/incidents` (`?status=&namespace=`)
  - `GET /api/v1/incidents/{id}`
  - `GET /api/v1/incidents/{id}/diagnosis`
  - `GET /api/v1/incidents/{id}/remediations`
  - `POST /api/v1/incidents/{id}/diagnose`
  - `POST /api/v1/incidents/{id}/remediate`
  - `POST /api/v1/incidents/{id}/approve`
  - `POST /api/v1/incidents/{id}/reject`
  - `POST /api/v1/incidents/{id}/verify`
- **Monitoring & Audit**:
  - `GET /api/v1/monitoring/overview`
  - `GET /api/v1/monitoring/workloads`
  - `GET /api/v1/monitoring/prometheus/query?query=...`
  - `GET /api/v1/remediations`
  - `GET /api/v1/audit`
  - `GET /actuator/health`, `GET /actuator/prometheus`

---

## Local Development & Testing

### Prerequisites
- Java 21+
- Maven 3.9+
- Docker (optional, for container build)
- Minikube / `kubectl` (optional, for live cluster testing)

### Run Tests (No Kubernetes Cluster Required)
```bash
mvn test
```

### Run Locally
```bash
mvn spring-boot:run
```
Then open `http://localhost:8080` or follow [docs/demo-scenarios.md](docs/demo-scenarios.md).

---

## Docker & Kubernetes Deployment

### Build Container Image
```bash
docker build -t sherlock-automator:2.0.0 .
docker run --rm -p 8080:8080 sherlock-automator:2.0.0
```

### Deploy to Minikube / Kubernetes
```bash
# Load local image into Minikube (if using Minikube)
minikube image load sherlock-automator:2.0.0

# Deploy Sherlock namespace, ServiceAccount, least-privilege RBAC, ConfigMap, Deployment, Service
kubectl apply -f k8s/sherlock/

# Deploy Prometheus & Alertmanager integration configs
kubectl apply -f k8s/monitoring/

# Deploy sample target workloads for testing
kubectl apply -f k8s/target-app/
```

---

## Security & Least Privilege

- `k8s/sherlock/rbac.yaml` grants **read-only** cluster observation (`get`, `list`, `watch` on `namespaces`, `pods`, `pods/log`, `events`, `deployments`, `replicasets`) and **namespace-scoped** remediation (`delete` pods, `patch`/`update` deployments/scale) **only in `default`**.
- No `cluster-admin` binding, no `secrets` read access, and no node/RBAC write permissions.
- Container runs as non-root user (`runAsNonRoot: true`), `readOnlyRootFilesystem: true`, `allowPrivilegeEscalation: false`, and drops `ALL` Linux capabilities.
