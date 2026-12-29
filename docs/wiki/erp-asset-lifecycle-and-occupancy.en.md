# Fixed Asset Lifecycle, Atomic Occupancy & Four-Layer Architecture

When millions spent on servers, laptops, and production equipment live only on goods receipts and spreadsheets, enterprises quickly fall into an asset black hole: nobody knows who holds a device, one machine gets submitted for transfer and disposal at the same time, and books still carry residual value long after the physical item vanished.

As the architectural deep dive for asset management in the **ERP series (WIKI-14)**, this article dissects `omni-asset` (8107) across **L1–L7**, covering **automatic procurement receipt ingestion (dual idempotency)**, **separated management vs. personal-use ownership**, and **shared atomic occupancy locks preventing concurrent transfer/disposal conflicts**.

---

## 1. L1–L3 Positioning, Asset Lifecycle & Core Design Philosophy

### 1.1 Complete Lifecycle State Machine of a Physical Asset

```mermaid
stateDiagram-v2
    [*] --> IN_STOCK : Passed procurement receipt / Opening physical import / Manual card
    IN_STOCK --> PENDING_ACCEPT : Admin allocates to custodian
    PENDING_ACCEPT --> IN_USE : Custodian confirms acceptance (current_user_id)
    PENDING_ACCEPT --> IN_STOCK : Recall allocation / Reject
    IN_USE --> IN_STOCK : Custodian initiates return & warehouse confirms
    IN_STOCK --> TRANSFERRING : Submit transfer approval (atomic active_operation)
    IN_USE --> TRANSFERRING : Submit transfer approval (atomic active_operation)
    TRANSFERRING --> IN_STOCK : Approved transfer complete / or rejected restores previous_asset_status
    TRANSFERRING --> IN_USE : Approved transfer (with custodian) / or rejected restores previous_asset_status
    IN_STOCK --> DISPOSING : Submit disposal/scrap approval (atomic active_operation)
    IN_USE --> DISPOSING : Submit disposal/scrap approval (atomic active_operation)
    DISPOSING --> DISPOSED : Approved disposal complete (terminal)
    DISPOSING --> IN_STOCK : Rejected/cancelled restores previous status & clears occupancy in same tx
    DISPOSING --> IN_USE : Rejected/cancelled restores previous status & clears occupancy in same tx
    DISPOSED --> [*]
```

### 1.2 Three Classic Pitfalls Sealed at the Root by Omni-Stack

1. **Pitfall 1: What if RocketMQ delivers the same procurement goods-receipt event twice?**
   - Solution: **Dual Idempotency Guard** — `ast_inbox_event` deduplicates event replays on `(consumer_name, event_id)`, while `ast_asset` enforces a unique index on `(tenant_id, source_gr_line_id, source_unit_sequence)`. Even under a new event ID or historical backfill, each physical unit produces at most one asset card.
2. **Pitfall 2: What happens if asset admins and employee custodians share the same ownership column?**
   - Solution: **Physically Split Management vs. Custodian Columns** — `owner_user_id / owner_unit_id` governs admin ledger DataScope filtering, while `current_user_id / current_unit_id` strictly powers "My Assets", acceptance confirmation, and return requests.
3. **Pitfall 3: What if a department manager submits a transfer while an admin submits disposal on the same machine?**
   - Solution: **Single-Table Atomic Occupancy Lock (`active_operation_*`)** — `ast_asset` carries `active_operation_type`, `active_operation_id`, and `previous_asset_status`. Every transfer or disposal must atomically claim occupancy first, guaranteeing at most one in-flight approval workflow per asset at any moment.

---

## 2. L4 Business Architecture: Six Capability Domains & Cross-Service Book-to-Physical Sync

| Capability Domain | Core Responsibilities | Cross-Service Collaborators |
|---|---|---|
| **Auto Receipt Ingestion** | Consumes passed procurement receipt events; splits cards only for `qualityStatus=PASS && assetManaged=true` with an **exact positive integer quantity** | `omni-procurement` (Outbox events + controlled historical reconciliation) |
| **Asset Ledger & History** | Maintains physical cards (`AST-<id>`), immutable audit log `ast_asset_history`, and supplier name snapshots | `omni-srm` (queries `APPROVED` supplier candidates) |
| **Allocation, Acceptance & Return** | Admin allocates -> employee confirms receipt under "My Assets" -> employee returns upon offboarding/idle | `omni-auth` (user and org-unit ownership validation) |
| **Transfer & Disposal Approvals** | Inter-department transfers (`asset-transfer`) and scrap/disposal (`asset-disposal`) | `omni-workflow` (zero Flowable intrusion; idempotent start + completion callback) |
| **Physical Stocktake & Finance Sync** | `ast_stocktake` physical counts, shortage resolution, and opening physical-asset feeds for Finance fixed-asset sub-ledger depreciation | `omni-master` (authoritative legal entities) + `omni-finance` (sub-ledger depreciation & posting) |

---

## 3. L5 Application Architecture: Microservice Collaboration Topology (Zero Embedded Engine)

```mermaid
flowchart TB
    UI["omni-frontend<br/>views/asset/** (Admin Ledger + My Assets)"] --> GW["omni-gateway :8102"]
    GW -->|"/api/asset/**"| AST["omni-asset :8107<br/>Mgmt 19907 · Executor 9907"]

    AST -->|"Identity / DataScope"| Auth["omni-auth :8100"]
    AST -->|"APPROVED Supplier Candidates"| SRM["omni-srm :8105"]
    AST -->|"Authoritative Legal Entities & Scope"| Master["omni-master :8108"]
    AST -->|"asset-transfer / asset-disposal"| WF["omni-workflow :8103"]
    FIN["omni-finance :8110"] -->|"Read-Only Pull of Opening Physical Assets"| AST

    PROC["omni-procurement :8106"] -->|"Passed Receipt Outbox Events"| MQ["RocketMQ"]
    WF -->|"workflow.process.completed.v1"| MQ
    MQ -->|"ast_inbox_event idempotent consume"| AST
    AST --> DB[("omni_asset MySQL")]
```

---

## 4. L6 Data Architecture: Core Asset ER Model & Decimal-String Monetary Contract

```mermaid
erDiagram
    ast_asset ||--o{ ast_asset_history : "appends_immutable_history"
    ast_asset ||--o{ ast_transfer : "occupies_via_active_op"
    ast_asset ||--o{ ast_disposal : "occupies_via_active_op"
    ast_stocktake ||--o{ ast_stocktake_item : "counts_assets"
    ast_asset ||--o{ ast_stocktake_item : "referenced_by"

    ast_asset {
        bigint id PK
        bigint tenant_id
        varchar asset_no UK "AST-id unique per tenant"
        bigint owner_user_id "Admin view DataScope"
        bigint owner_unit_id
        bigint current_user_id "Fixed column for My Assets / accept / return"
        bigint current_unit_id
        varchar status "IN_STOCK/PENDING_ACCEPT/IN_USE/TRANSFERRING/DISPOSING/DISPOSED"
        varchar previous_asset_status "Lossless restore on cancel or reject"
        varchar active_operation_type "TRANSFER/DISPOSAL/NULL"
        bigint active_operation_id "Atomic occupancy doc ID"
        bigint source_gr_line_id UK "Dual idempotency key with unit_sequence"
        int source_unit_sequence UK
        decimal purchase_amount "DECIMAL(18,2)"
        decimal residual_value "DECIMAL(18,2)"
        int version
    }
    ast_inbox_event {
        bigint id PK
        bigint tenant_id
        varchar consumer_name UK
        varchar event_id UK
        varchar process_status
    }
```

### Four Hard Data & Transport Contracts
1. **Monetary Fields Strictly Travel as JSON Decimal Strings**: `purchaseAmount`, `residualValue`, and inbound receipt event prices must always serialize as **JSON decimal strings** (e.g. `"12999.00"`) — **never as JSON numbers**, eliminating JavaScript IEEE-754 precision loss.
2. **Strict Receipt Ingestion Gate**: Cards are created only when `qualityStatus == "PASS"`, `assetManaged == true`, and `assetQuantity` is an **exact positive integer** (rejecting `1.5` or `0`), splitting into `N` individual cards numbered `source_unit_sequence = 1..N`.
3. **Per-Currency Aggregation**: Asset overview totals group strictly by currency without performing implicit, unapproved FX conversions.
4. **Tenant Interception Allowlist**: `TenantLine` intercepts `ast_*` tables only while excluding `sys_mq_message`; transfer, disposal, and stocktake child rows inherit visibility through `ast_asset`.

---

## 5. L7 Technical Architecture: Atomic Occupancy Restoration & Zero-Engine Guard

### 5.1 Atomic Occupancy & Same-Transaction Restoration

When initiating a transfer or disposal, the service executes a conditional update inside the local transaction:

```sql
UPDATE ast_asset
SET previous_asset_status = status,
    status = 'TRANSFERRING', -- or 'DISPOSING'
    active_operation_type = 'TRANSFER',
    active_operation_id = #{opId},
    version = version + 1
WHERE id = #{assetId}
  AND tenant_id = #{tenantId}
  AND active_operation_type IS NULL
  AND status IN ('IN_STOCK', 'IN_USE')
  AND version = #{version}
```

- If `affectedRows == 0`, the service immediately detects a concurrent approval conflict or invalid state and raises a conflict exception.
- When `omni-workflow` delivers `REJECTED` or the requester submits `CANCELLED`, the handler executes three actions **in the same local transaction**: transitions the operation document to its terminal state, restores `ast_asset.status` back to `previous_asset_status`, and clears `active_operation_type`, `active_operation_id`, and `previous_asset_status` while appending an immutable `ast_asset_history` entry — preventing assets from ever deadlocking in `TRANSFERRING` or `DISPOSING`.

### 5.2 Zero-Flowable & Dual-View Isolation

- `omni-asset` never depends on `omni-common-workflow`.
- Management views and employee "My Assets" run on two separate query paths: management views filter `owner_user_id / owner_unit_id` via `@ServiceDataScope`, whereas "My Assets", acceptance, and return lock strictly on `current_user_id = currentUser`, preventing department admins from forging an employee's physical custody signature.

---

## Further Reading

- [Fixed Asset Management Illustrated Tutorial](./usage-asset.en.md)
- [Procurement P2P Architecture & Approval Boundaries](./erp-procurement-p2p-boundaries.en.md)
- [Approval Workflow Four-Layer Architecture & Data Model](./workflow-architecture-and-data.en.md)
- [Fixed Asset Engineering Truth Document (Chinese source)](../asset.md)
