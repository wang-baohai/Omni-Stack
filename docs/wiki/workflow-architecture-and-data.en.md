# 8. Approval Workflow Four-Layer Architecture, Cross-Service Decoupling & Core Data Model

The previous seven articles walked from approval intuition down to Flowable engine internals, dual-version model publishing, candidate resolution, and multi-instance countersignatures. As the architectural capstone of the **Approval Workflow series (WIKI-07)**, this article unpacks the workflow platform across **L4 Business Architecture -> L5 Application Architecture -> L6 Data Architecture -> L7 Technical Architecture**, showing how `omni-workflow` delivers a high-reliability approval loop across 7 business domains and 12 built-in controlled approval models with zero Flowable intrusion into business services.

---

## 1. L4 Business Architecture: 7 Business Domains & 12 Controlled Approval Models

In Omni-Stack, **only `omni-workflow` (8103) runs the Flowable 8.0.0 engine**. Business domains never depend on Flowable and never maintain ad-hoc approval engine tables; instead, they integrate with the workflow center through a unified contract.

### 1.1 Cross-Domain Approval Capability Matrix

| Business Domain | Initiating Service | Built-In Model Key (`model_key`) | Key Approval Characteristics & Compliance Guards |
|---|---|---|---|
| **Supplier Onboarding** | `omni-srm` | `supplier-onboarding` | Enforces `category == businessType`; approval completion triggers SRM activation and Portal Saga |
| **Procurement Requisition / PO** | `omni-procurement` | `procurement-approval` | Requisition/PO approval routing; writes back approval state and drives downstream RFQ/PO |
| **Fixed Asset Changes** | `omni-asset` | `asset-transfer`, `asset-disposal` | Acquires atomic occupancy lock on `ast_asset` before submission; rejection/cancellation restores previous status and clears occupancy in the same transaction |
| **Partner Master Governance** | `omni-master` | `partner_onboarding_two_stage`, `partner_change_approval` | Two-stage flow (MDM initial review -> Finance review); enforces requester recusal (SoD) and real-time legal-entity authorization re-check |
| **Finance Payment & Credit** | `omni-finance` | `erp-payment-approval`, `erp-stocktake-resolution`, `credit_temp_limit_approval` | Freezes amount/legal-entity/ledger/currency snapshot via `intentHash`; blocks extra variables (400) and dynamic add/remove-sign or delegation (409); re-checks `omni-master` legal-entity permissions |
| **HR Leave Approval** | `omni-hr` | `erp-hr-leave-approval` | Resolves direct manager `ERP_LEAVE_MANAGER` via employment org `ABSOLUTE_UNIT`, falling back automatically to `ERP_LEAVE_HR` when absent or recused |
| **Air Cargo Pricing** | `omni-pricing` | `PRICING_AGREEMENT`, `PRICING_AGREEMENT_DELETE` | Agreement rate publish and published-agreement deletion approvals; completion uses dual idempotency (`prc_event_inbox` + `publishTime != null`) to publish the 3-table read model and trigger two-level cache invalidation |

> [!TIP]
> **Why separate 10+ controlled domain models into a "strictly guarded branch"?**
> Generic administrative workflows (such as routine reimbursements or seal requests) allow approvers to dynamically add signers, delegate tasks, or modify form variables. In contrast, high-compliance flows — finance payments, stocktake discrepancy resolution, partner onboarding, temporary credit limits, and HR leave — would break internal controls if an approver could inject hidden variables upon completion or forward a task to someone lacking legal-entity authorization. Therefore `WorkflowApprovalServiceImpl` strictly rejects variable tampering (400), disables dynamic add/remove-sign and delegation (409), and re-verifies role and legal-entity authorization immediately prior to `complete()` (403).

---

## 2. L5 Application Architecture: Zero-Flowable-Intrusion "Sync Start + Async Callback" Topology

Collaboration between business services and `omni-workflow` follows a dual-channel **"synchronous idempotent reservation + asynchronous Outbox completion latch"** architecture:

```mermaid
flowchart TB
    subgraph Biz["Business Microservices (Zero Flowable Dependencies)"]
        B1["omni-srm / omni-procurement / omni-asset"]
        B2["omni-master / omni-finance / omni-hr"]
        B3["omni-pricing (Air Cargo Pricing)"]
    end

    subgraph WF["Approval Engine Center (omni-workflow :8103)"]
        API["InternalWorkflowController<br/>/api/internal/workflow/** (X-Internal-Token)"]
        Model["WorkflowModelServiceImpl<br/>BpmnXmlValidator + SELECT FOR UPDATE"]
        Start["WorkflowProcessStartRequestServiceImpl<br/>Idempotent Reservation + intentHash Digest Check"]
        Engine["Flowable 8.0.0 Runtime / Task / History<br/>ScopedRoleAssignmentListener"]
        Approve["WorkflowApprovalServiceImpl<br/>Generic Approval / Controlled SoD Guards"]
        Latch["WorkflowCompletionEventServiceImpl<br/>completion_event_id Atomic Latch"]
        Outbox["sys_mq_message (Transactional Outbox)"]
    end

    subgraph AuthMaster["Identity & Legal-Entity Authorities"]
        Auth["omni-auth (8100)<br/>Roles / Org Tree / Candidate Queries"]
        Master["omni-master (8108)<br/>Active Legal Entities & User Authorization Check"]
    end

    MQ["RocketMQ<br/>workflow.process.completed.v1"]

    Biz -->|"1. Sync internal API start<br/>(requestId + businessKey + snapshot)"| API
    API --> Start --> Engine
    Model --> Engine
    Engine -->|"2. Dynamically resolve candidates on task start"| Auth
    Approve -->|"3. Re-verify roles before controlled completion"| Auth
    Approve -->|"3. Re-verify legal-entity scope for Finance/Partner/Credit"| Master
    Approve --> Engine
    Engine -->|"4. Trigger latch on completion/termination"| Latch --> Outbox
    Outbox -->|"5. Async delivery via mqRelayHandler"| MQ
    MQ -->|"6. Business consumer Inbox idempotent status writeback"| Biz
```

### Clear Division Between Synchronous and Asynchronous Channels

1. **Synchronous Internal APIs (8 Controlled Endpoints)**: Cover model version lookup, batch version resolution, process diagram preview, idempotent process start, approval eligibility pre-check, and process termination. Authenticated via `X-Internal-Token` + `X-Tenant-Id` — never conflated with end-user JWTs.
2. **Asynchronous Completion Callback (`workflow.process.completed.v1`)**: When an instance completes or is withdrawn by the starter, an atomic latch update on `wf_process_instance_ext.completion_event_id` writes `sys_mq_message` (`workflow-domain-out-0`) within the same local transaction. `mqRelayHandler` delivers the event at least once, and each business consumer deduplicates and applies state transitions through its local `*_event_inbox`.

---

## 3. L6 Data Architecture: Dual-Version Business Extension Tables x Flowable Engine ER Model

The `omni_workflow` database is strictly partitioned into **three zones**: custom `wf_*` governance and projection tables, Flowable 8.0.0 native `ACT_*` engine tables, and the shared reliable messaging table `sys_mq_message`.

```mermaid
erDiagram
    wf_process_model ||--o{ wf_process_model_version : "versions"
    wf_process_model_version ||--o{ wf_process_start_request : "pinned_by"
    wf_process_start_request ||--|| wf_process_instance_ext : "starts"
    wf_process_instance_ext ||--o{ wf_todo_task : "projects_todos"
    wf_process_instance_ext ||--o{ wf_cc_record : "records_cc"
    wf_process_instance_ext ||--o| sys_mq_message : "completion_event_id"

    wf_process_model {
        bigint id PK
        bigint tenant_id UK
        varchar model_key UK "match BPMN process id"
        varchar category
        bigint draft_version_id
        bigint published_version_id
        tinyint status
    }
    wf_process_model_version {
        bigint id PK
        bigint model_id FK
        int version "0=DRAFT, >=1=PUBLISHED/ARCHIVED"
        varchar status "DRAFT/PUBLISHED/ARCHIVED/FAILED"
        mediumtext designer_json
        mediumtext bpmn_xml
        varchar xml_sha256
        varchar flowable_deployment_id
        varchar flowable_proc_def_id
    }
    wf_process_start_request {
        bigint id PK
        bigint tenant_id UK
        varchar request_id UK
        varchar business_type UK
        varchar business_key UK
        bigint model_version_id FK
        varchar intent_hash "SHA-256 of frozen snapshot"
        varchar status "PENDING/STARTED/FAILED"
        varchar process_instance_id
    }
    wf_process_instance_ext {
        bigint id PK
        bigint tenant_id
        varchar process_instance_id UK
        varchar business_type
        varchar business_key
        bigint start_user_id
        tinyint status "1=RUNNING,2=COMPLETED,0=CANCELLED"
        varchar completion_event_id "idempotent_latch"
    }
    wf_todo_task {
        bigint id PK
        bigint tenant_id
        varchar task_id UK
        varchar process_instance_id FK
        bigint assignee_id
    }
    wf_cc_record {
        bigint id PK
        bigint tenant_id
        varchar process_instance_id FK
        bigint recipient_user_id
    }
    sys_mq_message {
        bigint id PK
        bigint tenant_id
        varchar binding_name "workflow-domain-out-0"
        varchar status "PENDING/SENT/FAILED/DEAD_LETTER"
    }
```

### Boundaries of the Three Table Families

| Table Family | Migration & Tenant Interception | Core Responsibilities & Constraints |
|---|---|---|
| **`wf_*` (8 Business Tables)** | Liquibase `database/changelog/workflow/`; protected by `MybatisPlusConfig` tenant interceptor | Bridges gaps in native Flowable: draft/published dual pointers, cross-service idempotent start ledger, lightweight assignee todo projection, and CC records |
| **`ACT_RE_* / ACT_RU_* / ACT_HI_*`** | Flowable 8.0.0 dedicated schema (`database-schema-update: false`); **must never enter the `wf_` tenant plugin** | Stores BPMN deployment definitions, runtime tokens/tasks/multi-instance execution trees, and `history-level: audit` approval trails |
| **`sys_mq_message`** | Shared migration `database/changelog/common/0001-mq-schema.yaml`; **must never enter the tenant plugin** | Persists `workflow.process.completed.v1` atomically alongside instance completion so approval outcomes and downstream notifications stay consistent |

---

## 4. L7 Technical Architecture: Pessimistic Publish Lock, Idempotent Replay & the `MI_END` Pitfall

### 4.1 Pessimistic Publish Lock & Hardened XML Validation

`WorkflowModelServiceImpl.publishModel()` enforces a strict four-step discipline — **"Lock Row -> Validate -> Deploy -> Switch Pointer Atomically"**:
1. **Raw JDBC Pessimistic Lock**: Runs `SELECT ... FROM wf_process_model WHERE id = ? FOR UPDATE` so two admins cannot publish concurrent versions of the same model simultaneously.
2. **Hardened XML Validation (`BpmnXmlValidator`)**: Disables `DOCTYPE`, external entities (preventing XXE), and external DTDs; verifies that `<process id>` matches `wf_process_model.model_key`, valid start/end events exist, every `UserTask` defines an `omni:assignment` extension, and exclusive gateways declare default flows.
3. **Version Switch**: After deploying to Flowable, transitions the previous `PUBLISHED` version to `ARCHIVED`, promotes the new version to `PUBLISHED`, and updates `published_version_id`. Deploying unvalidated BPMN directly to Flowable is strictly forbidden.

### 4.2 Dual Unique Keys & `intentHash` Anti-Drift on Internal Start

Because business callers may retry after network timeouts, `wf_process_start_request` guards concurrency with two unique indexes:
- `uk_tenant_request_id (tenant_id, request_id)`: Retries of the same request hit the existing record; if already `STARTED`, returns the original `processInstanceId` with `replayed = true`; if still in progress, returns business code `409`.
- `uk_tenant_business (tenant_id, business_type, business_key)`: Prevents the same business document from spawning two concurrent approval instances under different `requestId` values.
- **Snapshot Anti-Drift (`intentHash`)**: For controlled flows (payment, leave, stocktake resolution, partner, and temporary credit), the service computes a SHA-256 digest over frozen amount, legal entity, currency, and org snapshots; any replay whose snapshot diverges is immediately rejected.

### 4.3 Multi-Instance (MI) Counters & the `MI_END` History Guard

Parallel multi-instance countersignature (MI) is one of the most error-prone areas in Flowable engineering. Omni-Stack codifies three low-level rules:

| Technical Challenge | Common Pitfall | Omni-Stack Engineering Solution |
|---|---|---|
| **Sequential MI nodes polluting each other's vote counts** | Storing `approvedCount` / `rejectedCount` as global process-instance variables | Initialize counters locally on the current MI root execution (walking up at most 32 levels) with a local `_counters_init` guard so each MI node counts from zero |
| **Misclassifying skipped tasks after veto or early quorum** | Looking up parent `HistoricActivityInstance` or treating skipped tasks as `"deleted"` / normal approvals | When Flowable triggers `completionCondition` to cancel remaining concurrent tasks, it writes `deleteReason = "MI_END"` (not `"deleted"`). Approval outcome determination must read `HistoricTaskInstance.getDeleteReason()` directly to separate genuine approvals from engine skips |
| **All-approve threshold breaking after dynamic add/remove-sign** | Hardcoding `requiredApprovals = initialSize` at start | Recompute `requiredApprovals` dynamically as `approvedCount + remainingActiveTasks` on add/remove-sign, and forbid dynamic add/remove-sign and delegation entirely on controlled domain workflows (409) |

### 4.4 `omni:assignment` Single Candidate-Resolution Pipeline

The designer attaches `ExecutionListener(event="start")` pointing to `${scopedRoleAssignmentListener}` on every user task. At runtime it parses the `omni:assignment` JSON — `anchorType` (10 anchor types), `scopeMode` (`SAME_UNIT` / `UNIT_AND_BELOW` / `CHILDREN_ONLY`), and `fallbackStrategy` (`ERROR` / `ASSIGN_ADMIN` / `ESCALATE_PARENT` up to 20 org levels) — and writes the resolved user IDs into multi-instance `candidateUserIds`. Whenever no eligible approver can be found, every fallback strategy **fails closed** rather than silently auto-approving.

---

## Further Reading

- [Approval Workflow Fundamentals](./workflow-principles.en.md)
- [Dual-Version Modeling & Publishing](./workflow-models.en.md)
- [Initiators, Deduplication & Candidate Resolution](./workflow-assignment.en.md)
- [Approval Actions & Multi-Instance Countersign](./workflow-tasks.en.md)
- [Workflow Engineering Truth & Runtime Boundaries (Chinese source)](../workflow.md)
