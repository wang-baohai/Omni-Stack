# 7. Unified Logging Four-Layer Architecture, Three-Track Governance Matrix & Data Model

The previous six articles distinguished runtime logs, operation logs, and security audit logs, and walked through container log shipping, diff sanitization, and hands-on troubleshooting. As the architectural capstone of the **Unified Logging series (WIKI-11)**, this article consolidates the three-track division of responsibilities, hot/cold archiving, and zero-secret-leakage guardrails across **L4 Business Architecture -> L5 Application Architecture -> L6 Data Architecture -> L7 Technical Architecture**.

---

## 1. L2 End-to-End Business Flow: How One Write Request Emits Three Distinct Log Tracks

Newcomers often ask: "If we already collect container stdout logs, why do we also need `@OperLog` and `sys_audit_log`?" The sequence below traces one authentication and business-mutation journey to show each track's distinct responsibility and persistence path:

```mermaid
sequenceDiagram
    autonumber
    actor User as Tenant Operator
    participant GW as omni-gateway (8102)
    participant Auth as omni-auth (8100)
    participant Biz as Business Service (e.g. omni-crm :8104)
    participant Alloy as Alloy -> Loki
    participant Base as omni-base (8101)

    User->>GW: 1. Password / SSO login
    GW->>Auth: Forward authentication request
    Auth->>Auth: Write sys_audit_log (security audit truth)<br/>Strictly no @OperLog
    Auth-->>Alloy: Emit ECS JSON runtime log to stdout (with traceId)
    User->>GW: 2. Update customer tier (with Bearer JWT)
    GW->>Biz: Propagate X-Tenant-Id + traceparent
    Biz->>Biz: Execute business method + @OperLog aspect captures before/after snapshot
    Biz->>Biz: OperLogSanitizer masks sensitive fields -> write local Outbox
    Biz-->>Alloy: Emit ECS JSON runtime log to stdout (with traceId)
    Biz-->>Base: RocketMQ delivers operlog-out-0 -> operlog-topic asynchronously
    Base->>Base: OperLogConsumer writes sys_oper_log idempotently by eventId
```

---

## 2. L4 Business Architecture: Three-Track Logging Governance Matrix & Service Coverage

| Log Track | Purpose & Target Audience | Storage & Retention Policy | Current Service Coverage & Hard Constraints |
|---|---|---|---|
| **Track 1: Runtime Log** | Engineers & SRE troubleshooting: stack traces, latency, and dependency call context | Container stdout -> Alloy filtered by `OMNI_COMPOSE_PROJECT` -> Loki (7 days local default) | All 18 microservices + migrator emit standardized **ECS 8.11 structured JSON** |
| **Track 2: Operation Log** | Business admins & internal control audits: who changed which document fields and when | `@OperLog` aspect -> Outbox -> RocketMQ -> `omni_base.sys_oper_log` (with hot/cold archiving) | 13 POMs include `omni-common-operlog` (9 actively declare `@OperLog`: `base / crm / srm / procurement / asset / master / inventory / finance / sales`, while `workflow / flight / pricing / booking` carry the library capability); `manufacturing / project / hr` do not yet include it |
| **Track 3: Security Audit Log** | Security compliance & risk review: login success/failure, logout, force-kick, token revocation, social binding | `omni_auth.sys_audit_log` (Login Logs view is a read-only projection) | **Exclusive to `omni-auth`, which strictly forbids `omni-common-operlog` and `@OperLog`** so authentication events never mix semantically with business operation logs |

---

## 3. L5 Application Architecture: Three Non-Interfering Collection & Delivery Pipelines

```mermaid
flowchart TB
    subgraph Pipe1["Pipeline A: Runtime Logs (Zero Business Intrusion)"]
        A1["Microservice Logback ECS JSON stdout<br/>TraceIdFilter manages MDC traceId"] --> A2["Docker Container Logs"]
        A2 --> A3["Grafana Alloy<br/>Filter by com.docker.compose.project=OMNI_COMPOSE_PROJECT"]
        A3 --> A4["Grafana Loki (Storage & LogQL Queries)"]
    end

    subgraph Pipe2["Pipeline B: Operation Logs (AOP + Outbox Async Decoupling)"]
        B1["Controller @OperLog Aspect<br/>Before/After Snapshot + Diff"] --> B2["OperLogSanitizer<br/>27 Sensitive Fields + Phone/Email/Secret Masking"]
        B2 --> B3["OperLogProducer<br/>Prefer ReliableMessageRelay Outbox; fallback to StreamBridge"]
        B3 --> B4["RocketMQ operlog-topic"]
        B4 --> B5["omni-base OperLogConsumer<br/>Idempotent write to sys_oper_log via unique eventId"]
        B5 --> B6["operLogArchiveHandler (XXL-JOB)<br/>Scheduled Hot/Cold Archiving"]
    end

    subgraph Pipe3["Pipeline C: Auth Security Audit (Standalone Auth Loop)"]
        C1["omni-auth Login / OAuth2 / Kick Events"] --> C2["Direct write to omni_auth.sys_audit_log"]
        C2 --> C3["Console Login Logs Read-Only Projection"]
    end
```

### Decoupling Highlights

- **Zero Business Blocking**: `OperLogProducer.send()` catches and downgrades delivery exceptions (`log.warn`); an operation-log dispatch failure never rolls back or delays the primary business response.
- **Zero Cross-Project Noise**: Alloy filters strictly on `com.docker.compose.project`, ensuring logs from unrelated Docker projects on the same host are never ingested.
- **Automatic Trace Alignment**: `TraceIdFilter` populates W3C `traceId` into MDC on every request entry and clears it in `finally`. When tracing is enabled, it shares the exact `traceId` with Tempo for one-click log-to-trace correlation in Grafana.

---

## 4. L6 Data Architecture: ECS Runtime Log Contract x Operation/Audit Table ER Model

```mermaid
erDiagram
    sys_oper_log ||--o| sys_oper_log_archive : "archived_by_xxl_job"
    sys_audit_log ||--o| login_log_projection : "readonly_view"

    sys_oper_log {
        bigint id PK
        bigint tenant_id "Mandatory tenant query isolation"
        varchar event_id UK "OperLogConsumer idempotency key"
        varchar module_name
        varchar business_type "CREATE/UPDATE/DELETE/EXPORT"
        varchar operator_name
        varchar request_uri
        text before_snapshot "Sanitized pre-change JSON"
        text after_snapshot "Sanitized post-change JSON"
        text diff_summary "Field-level change diff"
        tinyint status "1=SUCCESS, 0=FAILED"
        varchar trace_id "Correlates with Loki / Tempo"
        datetime oper_time "yyyy-MM-dd HH:mm:ss"
    }
    sys_oper_log_archive {
        bigint id PK
        bigint tenant_id
        varchar event_id UK
        datetime oper_time
        datetime archived_at
    }
    sys_audit_log {
        bigint id PK
        bigint tenant_id
        varchar event_type "LOGIN_SUCCESS/LOGIN_FAIL/LOGOUT/KICK"
        bigint user_id
        varchar username
        varchar client_ip
        varchar user_agent
        tinyint success
        datetime created_at
    }
```

### ECS 8.11 Runtime Log Field Contract

| ECS Field | Meaning & Origin | Security Constraint |
|---|---|---|
| `@timestamp` | Precise ISO-8601 timestamp | Standardized UTC / configured local timezone for cross-container timeline alignment |
| `service.name` | Spring application name (e.g. `omni-finance`) | Fixed low-cardinality value serving as a primary Loki stream label |
| `log.level` | `INFO / WARN / ERROR` | Defaults to `INFO` in production; never leave `DEBUG` enabled long-term |
| `trace.id` / `span.id` | Injected via Micrometer / OTel MDC | Presence of legacy-compatible `X-Trace-Id` does not guarantee Tempo sampled the trace |
| `message` / `error.stack_trace` | Structured log message and exception stack | **Never log passwords, JWTs, cookies, Authorization headers, full request bodies, or raw secrets** |

---

## 5. L7 Technical Architecture: Pre-Write Sanitization, Idempotent Consumption & Throughput Protection

### 5.1 `OperLogSanitizer` Pre-Write Masking Mechanism

`OperLogSanitizer` performs field-level and regex scrubbing **before** payloads are serialized into the Outbox or MQ, ensuring plaintext secrets never enter `sys_mq_message`, RocketMQ brokers, or `sys_oper_log`:
- **27 Built-In Masked Fields** (case-insensitive matching): Covers authentication credentials (`password / passwd / pwd / credential / authorization / token / accesstoken / refreshtoken / secret / clientsecret`) and personal/commercial privacy fields (`idcard / identityno / address / content / remark(s) / note(s) / description / customername / contactname / leadname / companyname / fullname / opportunityname / subject / reason`).
- **Secondary Regex Fallback**: Automatically masks phone numbers, email addresses, and common Bearer/Secret fragments.
- **Extension Guardrail**: Whenever a new feature introduces PII or confidential financial fields, extend the sanitizer rules and add negative unit tests in the same change.

### 5.2 Four Implementation Rules

1. **No `System.out.println` or `e.printStackTrace()`**: All backend code must use `@Slf4j` with parameterized placeholders so every entry is emitted as valid ECS JSON with `traceId` for Alloy parsing.
2. **No `@OperLog` in `omni-auth`**: Authentication events must write directly to `sys_audit_log` so security login audits remain 100% intact in the authoritative local database even if `omni-base` or RocketMQ is unavailable.
3. **Swallow Only `DuplicateKeyException`**: `OperLogConsumer` relies on the unique `event_id` index for idempotency; duplicate-key collisions indicate harmless at-least-once redelivery and are ACKed silently, whereas database or transient errors must be rethrown so the broker retries.
4. **Hot/Cold Separation Protects Active Tables**: `omni-base` runs the `operLogArchiveHandler` system job to move aged operation logs to the archive table, preventing multi-million-row tables from degrading tenant queries and backups.

---

## Further Reading

- [Distinguishing Runtime, Operation & Audit Logs](./logging-principles.en.md)
- [Container Log & Trace Collection Pipeline](./logging-pipeline.en.md)
- [Operation Log Diffs & Sanitization](./logging-audit.en.md)
- [Log Querying & Root-Cause Tracing](./logging-practice.en.md)
- [Observability Four-Layer Architecture & Three-Pillar Model](./observability-architecture-and-data.en.md)
