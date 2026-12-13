# Sherlock Automator Architecture

## System Overview

```mermaid
flowchart LR
    PROM["Prometheus Rules & Metrics"] -->|Alert| AM["Alertmanager"]
    AM -->|POST /api/v1/alerts/webhook| SEC["WebhookAuthFilter & ResourceNameValidator"]
    SEC --> ING["AlertIngestionService (Deduplication)"]
    ING --> INC["IncidentService & InMemoryIncidentRepository"]
    INC --> ORCH["IncidentWorkflowOrchestrator"]

    ORCH --> DIAG["DiagnosisService"]
    DIAG --> K8S_INSP["RealKubernetesWorkloadInspector"]
    DIAG --> PROM_API["PrometheusClient (/api/v1/query)"]
    DIAG --> RULES["Deterministic DiagnosisRules"]
    DIAG -. optional advisory .-> LLM["LlmAdvisoryService (Ollama)"]

    ORCH --> REM["RemediationService"]
    REM --> POL["RemediationPolicyService (Allow/Block NS, Approval Gate)"]
    REM --> COOL["CooldownTracker & Retry Guard"]
    REM --> K8S_EXEC["RealKubernetesRemediationExecutor"]
    REM -. optional PR .-> GIT["GitOpsPrService (GitHub REST API)"]

    ORCH --> VER["RecoveryVerificationService"]
    VER --> K8S_INSP
    VER -->|Pod Ready + Deployment Available + Failure Cleared| INC

    INC --> UI["Observability Dashboard (/index.html)"]
    INC --> AUD["AuditService & Micrometer (/actuator/prometheus)"]
```

## Incident Lifecycle State Machine

```mermaid
stateDiagram-v2
    [*] --> OPEN: Alert Ingested
    OPEN --> DIAGNOSING: Start Inspection
    DIAGNOSING --> DIAGNOSED: Deterministic Rules Evaluated
    DIAGNOSED --> ESCALATED: Non-Auto-Remediable / Policy Blocked / Retry Limit
    DIAGNOSED --> AWAITING_APPROVAL: Manual Approval Required
    AWAITING_APPROVAL --> REMEDIATING: Operator Approved
    AWAITING_APPROVAL --> ESCALATED: Operator Rejected
    DIAGNOSED --> REMEDIATING: Eligible & Cooldown Clear
    REMEDIATING --> VERIFYING: Mutation Executed
    REMEDIATING --> FAILED: K8s API Error
    VERIFYING --> RESOLVED: Pod Ready & Deployment Available & Failure Cleared
    VERIFYING --> FAILED: Still Unhealthy / Verification Timeout
```
