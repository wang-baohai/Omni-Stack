# 8. Distributed Scheduling Four-Layer Architecture, Cross-Service Executors & Dual-DB Consistency

The previous seven articles walked from everyday alarm-clock analogies through XXL-JOB dispatch mechanics, the dual-track system/user job model, and workbench hands-on guides. As the architectural capstone of the **Distributed Scheduling series (WIKI-13)**, this article consolidates the platform-wide scheduling map, dual-database compensation state machine, and extension rules across **L4 Business Architecture -> L5 Application Architecture -> L6 Data Architecture -> L7 Technical Architecture**.

---

## 1. L4 Business Architecture: Dual-Track System Job x Personal User Job Matrix

In an enterprise platform, cramming "platform ops batch jobs" and "self-service reminders or export jobs created by business staff" into one scheduling table leads to severe permission leakage. Omni-Stack separates scheduling into two physically and security-isolated tracks:

| Comparison Dimension | Track A: System Jobs | Track B: Personal User Jobs ("My Jobs") |
|---|---|---|
| **Audience & Ownership** | Platform ops and background microservice batch processing (owned by each service) | Tenant employees creating self-service reminders and assistants in the workspace (owned by `tenantId + createBy`) |
| **Registration Path** | Declared in code with dual `@XxlJob` + `@SystemJobMeta` annotations; auto-discovered and registered at startup | Submitted via a form in My Workspace; `omni-base` writes local DB and calls `XxlJobAdminClient` |
| **Permission Guard** | Admin endpoints strictly enforce `job:system-job:list/manage` | **Never add `@PreAuthorize`**; every endpoint enforces per-row `MyJobController.verifyOwnership(id, tenantId, username)` |
| **XXL-JOB Handler** | Each job has its own `handlerName` (isolated per service executor AppName) | **All user jobs share one handler `userJobExecuteHandler`**, routed by `jobType` inside JSON `executorParam` |
| **Execution Logs** | Queried directly from XXL-JOB Admin dispatch logs | Persisted in `omni_base.sys_user_job_log` and surfaced in the workspace under parent job ownership |

### Platform-Wide Built-In System Jobs Catalog

| Owning Service | Executor Handler (`@XxlJob`) | Scheduling Responsibility & Business Role |
|---|---|---|
| **14 Outbox Services** (shared) | `mqRelayHandler` | Scans each service's `sys_mq_message` every 10 seconds (`0/10 * * * * ?`) to drive reliable Transactional Outbox delivery |
| **`omni-base` (8101)** | `operLogArchiveHandler` | Periodically archives cold operation logs to keep hot tables lean and audit queries fast |
| **`omni-inventory` (8109)** | `warehouseReceiptRetryHandler` | Scans pending or stalled warehouse QC continuation events and retries recovery automatically |
| **`omni-finance` (8110)** | `creditReconciliationJobHandler`, `creditTempLimitExpiryJobHandler` | Reconciles partner credit-pool balances periodically and reclaims expired temporary credit limits |
| **`omni-flight` (8115)** | `flightScheduleGenerateHandler` | Rolls forward dynamic flight instances and payload baselines for the next 14 days from seasonal templates |
| **`omni-pricing` (8116)** | `guideGenerateJobHandler`, `quotaFlightAdjustJobHandler`, `quotaCheckCalcJobHandler` | Auto-generates rate guides in batch, recalculates agreement quotas upon flight changes, and computes periodic agent quota assessments |

---

## 2. L5 Application Architecture: XXL-JOB Admin & Microservice Executor Collaboration Topology

The scheduler center (XXL-JOB Admin 3.3.1) is strictly responsible for firing timed HTTP triggers and collecting callback logs — **it hosts zero business code and is never the authority for personal-job ownership**. All execution logic lives inside microservices that include `omni-common-job`:

```mermaid
flowchart TB
    subgraph Admin["XXL-JOB Admin (3.3.1 Scheduler Center)"]
        Sched["Cron Scheduler / Routing Strategy / Failover"]
        RegCenter["Executor Registry (xxl_job_group)"]
        AdminAPI["Admin HTTP API (Cookie Session Auth)"]
    end

    subgraph Base["omni-base (8101 · Scheduling Governance & User Job Hub)"]
        SysCtrl["SystemJobController<br/>job:system-job:*"]
        MyCtrl["MyJobController<br/>verifyOwnership() Per-Row Guard"]
        UserSvc["UserJobServiceImpl<br/>Remote-First / Exact Compensation"]
        Exec["userJobExecuteHandler (Shared Entry)"]
        Router["UserJobHandlerRegistry<br/>Route by type_code to Spring Bean"]
    end

    subgraph CommonJob["omni-common-job (Included by Business Services)"]
        Client["XxlJobAdminClient<br/>volatile In-Memory Cookie + Auto Re-Login"]
        Scanner["SystemJobRegistry<br/>Scan @XxlJob + @SystemJobMeta"]
        AutoReg["XxlJobAutoConfiguration<br/>Auto-Register Missing Jobs on Startup (Preserve Cron)"]
    end

    subgraph Services["Business Executor Cluster (Isolated AppNames)"]
        S1["omni-finance / omni-inventory<br/>Credit Recon · Warehouse QC Retry"]
        S2["omni-flight / omni-pricing<br/>14-Day Schedules · Guides & Quotas"]
        S3["14 Services mqRelayHandler<br/>Async Outbox Message Relay"]
    end

    MyCtrl --> UserSvc --> Client --> AdminAPI
    SysCtrl --> Client
    Scanner --> AutoReg --> Client
    Sched -->|"HTTP trigger userJobExecuteHandler + JSON UserJobMessage"| Exec --> Router
    Sched -->|"Dispatch by AppName + handlerName"| S1
    Sched -->|"Dispatch by AppName + handlerName"| S2
    Sched -->|"Dispatch isolated by AppName"| S3
```

---

## 3. L6 Data Architecture: `omni_base` Business Tables x `xxl_job` Scheduler Dual-DB ER Model

Personal jobs span two physical databases — **`omni_base` (business ownership authority)** and **`xxl_job` (runtime scheduling engine)** — anchored strictly by `xxl_job_id`, never by fuzzy job-name matching:

```mermaid
erDiagram
    sys_user_job_type ||--o{ sys_user_job : "defines_type_and_schema"
    sys_user_job ||--o{ sys_user_job_log : "records_executions"
    sys_user_job ||--|| xxl_job_info : "bound_by_xxl_job_id"
    xxl_job_group ||--o{ xxl_job_info : "routes_executor"
    xxl_job_info ||--o{ xxl_job_log : "triggers_callbacks"

    sys_user_job_type {
        bigint id PK
        varchar type_code UK "Globally unique, must match @Component Bean name"
        varchar type_name
        json param_template "JSON Schema form definition"
        tinyint status "Global shared catalog, no tenant_id"
    }
    sys_user_job {
        bigint id PK
        bigint tenant_id "Mandatory tenant isolation"
        varchar create_by "verifyOwnership authority key"
        varchar job_type FK "References type_code"
        varchar cron_expr
        json job_params
        int xxl_job_id "Remote scheduler job ID"
        tinyint status "1=ENABLED, 0=PAUSED"
    }
    sys_user_job_log {
        bigint id PK
        bigint tenant_id
        bigint job_id FK
        tinyint status "1=SUCCESS, 0=FAILED"
        text execute_result
        datetime execute_time
    }
    xxl_job_info {
        int id PK
        int job_group FK
        varchar executor_handler "Fixed userJobExecuteHandler or system handler"
        text executor_param "UserJobMessage JSON (with jobId/tenantId/jobType)"
        varchar schedule_conf "Cron expression"
        tinyint trigger_status "1=RUNNING, 0=STOPPED"
    }
```

### Tenant Boundaries Across the Three Local Tables

| Table Name | Has `tenant_id`? | Permission & Query Guard |
|---|---|---|
| `sys_user_job_type` | **No** (platform-wide shared catalog) | Admin mutations require `job:user-job-type:*`; all tenants read enabled job types |
| `sys_user_job` | **Yes** (mandatory ownership) | List and summary queries pin current `tenantId + createBy`; single-row actions always invoke `verifyOwnership()` |
| `sys_user_job_log` | **Yes** (written from `UserJobMessage`) | Workspace entry verifies parent `sys_user_job` ownership first, then queries detail logs by `job_id` |

---

## 4. L7 Technical Architecture: Cross-DB Consistency, Cookie Security & Anti-Silent-Routing Rules

### 4.1 Dual-Database Consistency State Machine for Personal-Job CRUD

Because `omni_base` and `xxl_job` reside in separate databases communicating over HTTP, local ACID transactions cannot span both. `UserJobServiceImpl` therefore follows a strict **"Remote-First + Exact Compensation + Preserve-on-Unknown"** protocol:

```mermaid
flowchart LR
    subgraph Create["Create Personal Job"]
        C1["1. Insert sys_user_job<br/>Generate local jobId"] --> C2["2. Call Admin API to register<br/>executorParam with tenantId+jobId"]
        C2 -->|"Success"| C3["3. Backfill xxl_job_id"]
        C2 -->|"Register/Backfill fails"| C4["4. Reverse-lookup & clean remote by group+handler+param"]
        C4 -->|"Confirmed no remote residue"| C5["Delete local row, preventing orphans"]
        C4 -->|"Remote state unknown"| C6["Keep local link & raise error<br/>for reconciliation; never blind-delete or recreate"]
    end

    subgraph Mutate["Edit / Start-Stop / Delete Linked Job"]
        M1["1. Call XXL-JOB Admin API first"] -->|"Remote fails"| M2["Keep local state & link intact, return error"]
        M1 -->|"Remote succeeds (delete verifies no residue across pages)"| M3["2. Commit local sys_user_job change"]
    end
```

### 4.2 Five Core Engineering Guardrails

1. **Both Annotations Required for System Jobs**: Every new system job must carry both `@XxlJob("handlerName")` and `@SystemJobMeta(...)`. Omitting either makes the handler invisible to `SystemJobRegistry`, breaking console display and startup auto-registration.
2. **Exact Bean Name Alignment for User Jobs**: A `UserJobHandler` Spring `@Component("xxx")` bean name must match `sys_user_job_type.type_code` character for character. Any mismatch causes silent routing failure in `UserJobHandlerRegistry` and logs execution errors at runtime.
3. **Single Entry, Multi-Route & Explicit Tenancy**: `UserJobMessage` always carries `{ jobId, tenantId, jobType, jobName, jobParams }`. Handlers must consume `message.getTenantId()` explicitly, never read HTTP ThreadLocal state, and keep side effects idempotent because scheduled cron runs and manual "Run Now" triggers can overlap.
4. **`volatile` In-Memory Session Cookie**: The session cookie acquired by `XxlJobAdminClient` lives solely in JVM memory (`volatile`) and is never persisted to disk, config, or logs. On `code != 200` or `not login`, the client automatically re-authenticates and retries once.
5. **Unified Date-Time Formatting**: All trigger timestamps, execution logs, and query parameters standardize on `yyyy-MM-dd HH:mm:ss`, with frontend `el-date-picker` components declaring `value-format="YYYY-MM-DD HH:mm:ss"`.

---

## Further Reading

- [Distributed Scheduling Principles](./distributed-jobs-principles.en.md)
- [Dual-Track System & User Job Architecture](./distributed-jobs-project.en.md)
- [Scheduler Admin Console Walkthrough](./distributed-jobs-admin.en.md)
- [Failure Recovery & Task Extension](./distributed-jobs-recovery.en.md)
- [Scheduled Task System Engineering Truth (Chinese source)](../scheduling.md)
