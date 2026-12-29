# 7. Reliable Async Messaging Four-Layer Architecture, 14-Service Event Catalog & State Machine

The previous six articles dissected the Transactional Outbox pattern, exponential backoff, idempotent consumption, and manual dead-letter recovery. As the architectural capstone of the **Reliable Async Messaging series (WIKI-12)**, this article consolidates Omni-Stack's event collaboration across 14 business databases, atomic state transitions, and production troubleshooting guardrails through **L4 Business Architecture -> L5 Application Architecture -> L6 Data Architecture -> L7 Technical Architecture**.

---

## 1. L2 End-to-End Business Flow: From Local Commit to Downstream Idempotent Posting

Using "Purchase Goods Receipt confirmation triggering Asset card creation & Inventory putaway" as an example, here is how a single write achieves cross-database eventual consistency with zero distributed transactions (2PC/Seata):

```mermaid
sequenceDiagram
    autonumber
    participant Proc as omni-procurement (8106)
    participant DB as omni_procurement DB
    participant Relay as mqRelayHandler (XXL-JOB every 10s)
    participant Broker as RocketMQ Broker
    participant Ast as omni-asset (8107)

    Proc->>DB: BEGIN local transaction
    Proc->>DB: 1. Update proc_goods_receipt to confirmed
    Proc->>DB: 2. ReliableMessageRelay.send(binding, payload, tenantId)<br/>Insert PENDING (status=0) into sys_mq_message
    Proc->>DB: COMMIT (business state and outbound message commit atomically)
    Relay->>DB: 3. Scan due PENDING/FAILED or expired-lease PROCESSING rows (max 100)
    Relay->>DB: 4. CAS-claim atomically to PROCESSING (status=5, 120s lease)
    Relay->>Broker: 5. RocketMqMessageSender delivers via StreamBridge<br/>with omniMessageId and omniProducerTraceId headers
    Broker-->>Relay: Broker ACK
    Relay->>DB: 6. CAS-update to SENT (status=1)
    Broker-->>Ast: 7. Push to consumer group
    Ast->>Ast: 8. Deduplicate via local ast_event_inbox unique key, create asset cards & commit
```

> [!NOTE]
> **Commit success does not equal consumption completion**: Outbox provides **At-Least-Once** delivery semantics. If the node crashes after the Broker persists the message in step 5 but before step 6 updates `SENT`, the relay re-delivers the same `msgId` once the 120-second lease expires. Therefore **every downstream consumer must enforce idempotency using a local `*_event_inbox` unique index or business unique key**.

---

## 2. L4 Business Architecture: 14-Service Outbox Topology & Base Aggregation Boundary

Currently **14 business services** in the parent POM depend directly on `omni-common-mqlog`, and Liquibase `database/changelog/common/0001-mq-schema.yaml` automatically provisions `sys_mq_message` in each service's dedicated database:

| Domain Group | Services Integrating `omni-common-mqlog` | Representative Reliable Events & Downstream Consumers |
|---|---|---|
| **Platform Base & Auth** | `omni-auth`, `omni-base`, `omni-workflow` | `tenant.provision-requested.v1` (new-tenant orchestration), `operlog-out-0` (async operation-log persistence), `workflow.process.completed.v1` (approval callbacks across 7 business domains) |
| **Customer, Supply Chain & Asset** | `omni-crm`, `omni-srm`, `omni-procurement`, `omni-asset` | Supplier onboarding & Portal Saga events, procurement goods-receipt confirmations (driving asset creation and warehouse receiving), asset change receipts |
| **Core ERP Ops & Finance** | `omni-master`, `omni-inventory`, `omni-finance`, `omni-sales` | Partner/SKU master broadcasts, inventory movements & stocktake events (driving Finance auto-posting), sales delivery & credit events, Finance reconciliation receipts |
| **Air Cargo Booking** | `omni-flight`, `omni-pricing`, `omni-booking` | Flight schedule & aircraft-capacity change events (triggering allotment rebuilds and quota recalculation), booking status & pull-goods events |

> [!IMPORTANT]
> **Current Aggregation Scope of the `omni-base` Admin UI**: `MqMessageAggregationServiceImpl` in `omni-base` currently aggregates queries and manual resend/skip actions across **`omni-base` and `omni-crm`** by default — it does not automatically aggregate all 14 services. When diagnosing Outbox backlogs or dead letters in the other 12 services, inspect the Grafana `MQ and Outbox` dashboard metrics, the target service's internal Outbox endpoint, or its `sys_mq_message` table directly.

---

## 3. L5 Application Architecture: SPI Decoupling, Relay Strategy & Per-Service Executor Isolation

`omni-common-core` and `omni-common-mqlog` maintain strict **zero-framework-coupling SPI separation**:

```mermaid
flowchart LR
    subgraph Core["omni-common-core (No Spring Dependency)"]
        SPI["ReliableMessageRelay Interface<br/>send(bindingName, payload, tenantId)"]
    end

    subgraph MqLog["omni-common-mqlog (Auto-Configured)"]
        Tpl["ReliableMessageTemplate<br/>Generate msgId + Validate tenantId>0 + Write Outbox"]
        Reg["MqRelayJobRegistrar<br/>Auto-register mqRelayHandler in XXL-JOB on startup"]
        Svc["MqMessageRelayService<br/>CAS Claim -> Route Sender -> Backoff/DLQ State Machine"]
        Sender["MessageSender Strategy Interface"]
        RMQ["RocketMqMessageSender<br/>Spring Cloud StreamBridge"]
        Met["MqLogMetrics<br/>omni_mq_outbox_* Low-Cardinality Metrics"]
        Ctrl["MqMessageInternalController<br/>/internal/mq-message/** (with tenantId)"]
    end

    subgraph BaseUI["omni-base (8101) Admin Aggregation"]
        Ext["MqMessageController<br/>X-Tenant-Id + resend / skip"]
    end

    SPI -.implements.-> Tpl
    Reg --> Svc
    Svc --> Sender --> RMQ
    Svc --> Met
    Ext -->|"X-Internal-Token + tenantId"| Ctrl
```

### Why Can All 14 Services Register `mqRelayHandler` Without Colliding?

XXL-JOB routes dispatches by the tuple `(Executor AppName, JobHandler)`. Each microservice sets a distinct `xxl.job.executor.appname` in `application.yml` (such as `omni-procurement-executor` or `omni-booking-executor`), so every service's auto-registered `mqRelayHandler` naturally belongs to its own executor group and scans only its own `sys_mq_message` table.

---

## 4. L6 Data Architecture: `sys_mq_message` & Downstream Inbox ER Model and State Machine

### 4.1 Outbox & Inbox Dual-Table Contract (ER)

```mermaid
erDiagram
    sys_mq_message ||--o| domain_event_inbox : "deduplicated_by_msg_id"

    sys_mq_message {
        bigint id PK
        varchar msg_id UK "UUID idempotency correlation key"
        bigint tenant_id "Explicit positive integer, never implicit"
        varchar broker_type "Fixed rocketmq (strategy routing key)"
        varchar topic "Stores Stream bindingName"
        mediumtext payload "JSON payload"
        tinyint status "0=PENDING,1=SENT,2=FAILED,3=DEAD_LETTER,4=SKIPPED,5=PROCESSING"
        int retry_count "Atomic DB increment"
        int max_retry "Default 3"
        datetime next_retry_time "Exponential backoff due time"
        datetime lease_expire_time "PROCESSING 120s lease deadline"
        varchar producer_trace_id "Enqueue-time MDC traceId (nullable)"
        text last_error "Truncated latest failure reason"
    }
    domain_event_inbox {
        bigint id PK
        bigint tenant_id
        varchar event_id UK "Matches msg_id or business eventId"
        varchar consumer_group
        varchar process_status "PROCESSED/RETRYING/FAILED"
        datetime processed_at
    }
```

### 4.2 Six-State CAS State Machine

```mermaid
stateDiagram-v2
    [*] --> PENDING : Enqueued in local transaction (status=0)
    PENDING --> PROCESSING : CAS claim succeeds (status=5, 120s lease)
    PROCESSING --> SENT : Broker ACK + CAS succeeds (status=1)
    PROCESSING --> FAILED : Send error and retryCount < maxRetry (status=2)<br/>Backoff 2^retryCount * 10s
    PROCESSING --> DEAD_LETTER : Failed on retry maxRetry (status=3)<br/>Clear next_retry_time
    PROCESSING --> PROCESSING : Reclaimed via CAS by another node after 120s lease expiry
    FAILED --> PROCESSING : CAS-claimed directly once next_retry_time is due
    FAILED --> PENDING : Admin manual resend (reset retry_count=0)
    DEAD_LETTER --> PENDING : Admin manual resend (base:mqmessage:resend)
    DEAD_LETTER --> SKIPPED : Admin confirms skip (base:mqmessage:skip, status=4)
    SENT --> [*]
    SKIPPED --> [*]
```

### Concrete Backoff Schedule (Default `max_retry = 3`)

| Failure Attempt | `retry_count` Transition | `next_retry_time` Calculation | Resulting Status |
|---|---|---|---|
| 1st failure | `0 -> 1` | `2^1 x 10s = 20s` | `FAILED (2)` |
| 2nd failure | `1 -> 2` | `2^2 x 10s = 40s` | `FAILED (2)` |
| 3rd failure | `2 -> 3` (reaches `max_retry`) | Clears `next_retry_time` (does not wait 80s) | `DEAD_LETTER (3)` |

---

## 5. L7 Technical Architecture: Strict Isolation Guards, Trace Correlation & Troubleshooting

### 5.1 Four Architectural Guardrails

1. **Explicit `tenantId` Rule**: Callers of `ReliableMessageRelay.send(bindingName, payload, tenantId)` must pass a positive `tenantId` explicitly and never read from ThreadLocal. Simultaneously, every domain service's `TenantLine` must exclude `sys_mq_message` so the background relay can scan pending records across all tenants.
2. **Never Hand-Write DDL**: Liquibase `database/changelog/common/0001-mq-schema.yaml` is the sole authoritative DDL owner for `sys_mq_message`; legacy `schema.sql` is retained for historical compatibility only and is no longer a schema creation path.
3. **CAS Prevention of Duplicate Sends & Terminal Overwrites**: Under multi-instance deployments, workers atomically claim `PENDING/FAILED` batches using conditional SQL `WHERE id = ? AND status IN (0, 2)` into `PROCESSING (5)`. Instances that lose the CAS race must never invoke `MessageSender`.
4. **Async Trace Correlation Without Forged Parent Spans**: Enqueue captures `producer_trace_id`; the relay starts a fresh `relayTraceId` and passes `omniMessageId` + `omniProducerTraceId` headers to consumers, stitching Producer -> Relay -> Consumer traces in Loki via `msgId` without ever placing `tenantId`, `businessKey`, or `payload` into Prometheus labels.

### 5.2 Quick Troubleshooting Reference

| Symptom | Root-Cause Checklist | Standard Resolution |
|---|---|---|
| Messages stay in `PENDING (0)` indefinitely | 1. Service `deliveryEnabled` is false; 2. `mqRelayHandler` is not registered in XXL-JOB; 3. Domain `TenantLine` mistakenly intercepts `sys_mq_message` | Verify runtime `deliveryEnabled`, XXL-JOB executor heartbeat, and `TenantTablePolicy` exclusions |
| Messages enter `DEAD_LETTER (3)` | Broker unreachable, unmatched `broker_type` strategy, or serialization error | Inspect `last_error`, fix the underlying issue, then invoke `/resend` to reset to `PENDING` or `/skip` to acknowledge abandonment |
| Consumer throws `DuplicateKeyException` | Broker redelivered the same `msgId` under at-least-once delivery | Expected idempotent guard: `OperLogConsumer` and domain Inboxes swallow duplicate-key exceptions only and rethrow all other errors for broker retry |

---

## Further Reading

- [Async Messaging & Reliability Principles](./mq-principles.en.md)
- [Transactional Outbox Persistence](./mq-outbox.en.md)
- [Exponential Backoff & Idempotent Consumption](./mq-relay.en.md)
- [Dead-Letter Management & Manual Recovery](./mq-practice.en.md)
- [MQ Reliability Engineering Truth (Chinese source)](../mq-reliability.md)
