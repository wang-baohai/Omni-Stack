# 7. Observability Four-Layer Architecture, Port Isolation & Three-Pillar Data Model

The previous seven articles explained why a single dashboard is never enough and walked through metrics, distributed tracing, log correlation, Alertmanager alerts, and production troubleshooting. As the architectural capstone of the **Observability series (WIKI-10)**, this article consolidates Omni-Stack's observability blueprint, physical management-port isolation, 7 built-in Grafana dashboards, and low-cardinality metric contracts across **L4 Business Architecture -> L5 Application Architecture -> L6 Data Architecture -> L7 Technical Architecture**.

---

## 1. L2 End-to-End Incident Triage Flow: From Alert Fire to Root-Cause Code Line

The ultimate value of observability is not filling screens with charts — it is compressing production incident triage into a **3-minute closed loop**:

```mermaid
sequenceDiagram
    autonumber
    participant Prom as Prometheus (evaluates alerts.yml)
    participant AM as Alertmanager UI (4-language :9093)
    actor OnCall as On-Call Engineer
    participant Graf as Grafana (7 Built-In Dashboards)
    participant Tempo as Grafana Tempo (Traces)
    participant Loki as Grafana Loki (ECS Logs)

    Prom->>AM: 1. Fire alert (e.g. Outbox DLQ / 5xx spike / P95 breach)
    AM-->>OnCall: 2. Route grouped notification (viewable in native ZH/EN/JA/KO UI)
    OnCall->>Graf: 3. Open Platform Overview -> drill into Service RED / MQ & Outbox
    Graf-->>OnCall: 4. Pinpoint affected service, route template, and failure window
    OnCall->>Tempo: 5. Filter traces by error status or high latency to find slow/failing spans
    Tempo-->>OnCall: 6. Copy traceId (for async MQ, also check msgId + producerTraceId)
    OnCall->>Loki: 7. Query by service.name + traceId to inspect exact ECS JSON stack trace & context
```

---

## 2. L4 Business Architecture: SLO Contracts & Map of the 7 Built-In Grafana Dashboards

### 2.1 Business Roles of the 7 Provisioned Read-Only Dashboards

`observability/grafana/dashboards/` auto-loads 7 read-only dashboards via Grafana provisioning, spanning infrastructure through ERP, MQ, and workflow pipelines:

| Dashboard Name | Target Audience | Core Observation Dimensions & Business Panels |
|---|---|---|
| **Platform Overview** | On-Call Lead / Architect | Fleet-wide UP/DOWN service status, global QPS, 5xx error rate, and headline latency summary |
| **Service RED** | Domain Engineers / SRE | **20 panels** (3 generic Rate/Errors/Duration panels + **17 ERP domain panels**: procurement QC/returns, zero-stock rounding variance, opening-balance cutover, stocktake pending/resolution, manufacturing QC/routing cost, payroll runs/payouts, bank reconciliation, external tax verification/posting, and project profitability aggregation) |
| **JVM and Pools** | Performance Engineers | Heap memory/GC pauses, threads and deadlocks, HikariCP active and pending DB connections |
| **Feign Clients** | Microservice Developers | Synchronous inter-service call success rates, latency distributions, and circuit-breaker posture |
| **MQ and Outbox** | Platform & Domain Ops | **5 panels**: Outbox pending/failed/dead-letter backlog, oldest unsent message age, `omni_inbox_operations_total`, and warehouse QC retry recovery state |
| **Workflow** | Process & Admin Ops | Process start/approval throughput, pending backlog (`omni_workflow_approval_backlog`), single-step and end-to-end durations |
| **Database Migrations** | Release Ops & DBAs | One-shot `omni-db-migrator` results, duration, and schema versions pushed via Pushgateway |

### 2.2 Production SLO Calibration Framework

The `5%`, `1s`, `2s`, and `85%` thresholds inside `observability/prometheus/alerts.yml` are local demonstration defaults only. Prior to production go-live, each critical user journey should define its own SLO sheet: specifying **valid-request SLIs** (excluding health checks and client-aborted requests), a **30-day request-based error budget** (never conflating time-based uptime with request error budgets), and **fast-burn (1h / 14.4x) + slow-burn (6h / 6x)** multi-window burn-rate alerts.

---

## 3. L5 Application Architecture: Business vs. Management Port Isolation & Collection Topology

```mermaid
flowchart TB
    subgraph Apps["18 Microservices + 1 Migrator (Container Business Port 8080)"]
        A1["Resident Service Management Ports<br/>MANAGEMENT_SERVER_PORT: 19900-19917<br/>/actuator/prometheus (Internal Network Only)"]
        A2["Micrometer / OTel Tracer<br/>OTLP HTTP (Disabled by Default, Opt-In Sampling)"]
        A3["Logback ECS JSON -> stdout"]
        A4["omni-db-migrator (One-Shot Job)<br/>Pushes Migration Metrics Before Exit"]
    end

    subgraph Collectors["Collection & Aggregation Layer (Enabled via observability Profile)"]
        Prom["Prometheus<br/>Scrapes 199xx Mgmt Ports + Node/cAdvisor"]
        PGW["Pushgateway<br/>Receives One-Shot Migrator Metrics"]
        OTel["OpenTelemetry Collector<br/>4318 Trace Ingestion & Batching"]
        Alloy["Grafana Alloy<br/>Filters Container Logs by OMNI_COMPOSE_PROJECT"]
    end

    subgraph StorageUI["Storage, Visualization & 4-Language Alerting"]
        Tempo["Grafana Tempo<br/>24h Local Retention"]
        Loki["Grafana Loki<br/>7d Local Retention"]
        Grafana["Grafana<br/>7 Read-Only Dashboards + Explore"]
        AM["Alertmanager + Native 4-Language UI (:9093)<br/>/zh-CN /en-US /ja-JP /ko-KR"]
    end

    A1 -->|"Internal periodic scrape"| Prom
    A4 -->|"Push"| PGW --> Prom
    A2 --> OTel --> Tempo --> Grafana
    A3 --> Alloy --> Loki --> Grafana
    Prom --> Grafana
    Prom -->|"Evaluates alerts.yml"| AM
```

### Hard Architectural Isolation Constraints

1. **Physical Separation of Business and Management Ports**: Every microservice serves business traffic on container port `8080` (mapped to host ports `8100-8117`), while Actuator runs on dedicated management ports **`19900-19917`**, **never routed through the Gateway and never published to public host ports**, reachable only by Prometheus over the internal Docker network.
2. **Zero Overhead by Default (Opt-In)**: The observability backend is gated behind the Compose `observability` profile, and services default to `OTLP_EXPORT_ENABLED=false` and `TRACING_SAMPLING_PROBABILITY=0.0` so running without the observability stack incurs zero blocking and zero connection warnings.
3. **Native Four-Language Alertmanager UI (ADR-0006)**: Built from official v0.30.1 Elm source into localized static assets proxying the same `alertmanager:9093` backend; switching languages preserves hash routes and filters while keeping API and status enums 100% upstream-compatible.

---

## 4. L6 Data Architecture: Three-Pillar Correlation Model & Low-Cardinality Metric Guardrails

### 4.1 Metrics x Traces x Logs Correlation Model (ER)

```mermaid
erDiagram
    TRACE_SPAN ||--o{ LOG_ENTRY : "correlates_by_trace_id"
    TRACE_SPAN ||--o| OUTBOX_MESSAGE : "records_producer_trace_id"
    OUTBOX_MESSAGE ||--o{ RELAY_CONSUMER_SPAN : "correlates_by_msg_id"
    METRIC_SERIES ||--o{ ALERT_EVENT : "evaluated_by_promql"

    METRIC_SERIES {
        string metric_name "omni_* / http_server_requests_seconds"
        string service_name "Fixed low-cardinality enum"
        string uri_template "Route template, never raw ID URL"
        string result_enum "Closed enum: success/failed/retry"
    }
    TRACE_SPAN {
        string trace_id PK "W3C traceparent 32-hex"
        string span_id PK
        string parent_span_id
        string service_name
        int duration_ms
    }
    LOG_ENTRY {
        datetime timestamp
        string service_name
        string trace_id FK
        string msg_id "Async message correlation key"
        string message "Sanitized ECS JSON"
    }
    OUTBOX_MESSAGE {
        string msg_id PK
        string producer_trace_id FK
        string destination "bindingName"
    }
```

### 4.2 Metric Label Allowlist vs. Forbidden High-Cardinality Fields

The #1 stability killer in Prometheus time-series databases is **cardinality explosion**. Omni-Stack enforces strict label admission for all custom metrics:

| Category | Allowed Low-Cardinality Labels (Allowlist) | **Forbidden High-Cardinality Fields (Hard Red Line)** |
|---|---|---|
| **Global Dimensions** | `service.name`, `environment`, `instance` | `tenantId`, `userId`, `username` |
| **HTTP Dimensions** | `method`, route template (e.g. `/api/finance/vouchers/{id}`), `status` | Raw URLs containing concrete IDs, request bodies, client IP addresses |
| **Business & MQ Dimensions** | `destination`, closed code enums (`operation / result / status / direction / currency`), controlled `schema version` | `businessKey`, document numbers, external invoice numbers, message `payload`, dynamic SQL, table names, or connection strings |

> [!TIP]
> **How do you track both aggregate trends and individual documents?**
> Follow the golden split: **Metrics handle low-cardinality aggregates and alerting, while Logs & Traces handle concrete documents and details (drilling down in Loki via `service.name + traceId / msgId / documentNo`)**. For example, the Finance tax reconciliation panel counts only `omni_finance_tax_reconciliation_total{result="aligned|review_required"}`, and engineers then inspect individual invoice mismatches in Loki using `inputSha256` and `traceId`.

---

## 5. L7 Technical Architecture: W3C Propagation, Async Trace Bridging & Production Hardening

### 5.1 Synchronous W3C Propagation & Three-Segment Async MQ Tracing

- **Synchronous Calls**: Requests across the Gateway and Feign propagate context using standard **W3C `traceparent`** headers; `X-Trace-Id` is retained solely as a backward-compatible response header surfaced in frontend error dialogs for user support tickets.
- **Asynchronous Calls**: MQ delivery spans queues, backoff retries, and dead-letter recovery, so forging multi-hour parent-child spans is inappropriate. Enqueue saves `producer_trace_id`, the relay creates a standalone `relayTraceId` and transmits `omniMessageId` + `omniProducerTraceId` headers to consumers, and `msgId` bridges all three independent traces cleanly.

### 5.2 Local Verification vs. Production Hardening Checklist

| Hardening Dimension | Local Out-of-the-Box Config (Dev Only) | Mandatory Production Upgrade |
|---|---|---|
| **Container Log Collection** | Alloy mounts Docker socket read-only | Replace with least-privilege log agent / DaemonSet on dedicated collector nodes |
| **Credentials & Access Control** | Default local Grafana account, internal plaintext HTTP | Inject strong secrets via `.env`/Vault, enable SSO/TLS, never expose management ports or observability UIs publicly |
| **Pushgateway Security** | Unauthenticated internal push | Enforce TLS + basic auth / IP allowlist restricted strictly to the migrator |
| **Retention & Sampling** | Prometheus 7d, Loki 7d, Tempo 24h | Configure remote object storage, tail sampling, and per-service sampling rates according to capacity plans |

---

## Further Reading

- [Observability Fundamentals](./observability-principles.en.md)
- [Metrics System & Business Dashboards](./observability-metrics.en.md)
- [Distributed Tracing & Async Correlation](./observability-tracing.en.md)
- [Alerting & 4-Language Alertmanager](./observability-alerts.en.md)
- [Observability Operations & Maintenance Reference (Chinese source)](../observability.md)
