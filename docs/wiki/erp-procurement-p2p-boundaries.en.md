# Procurement End-to-End (P2P) Architecture, Aggregate Permissions & Cross-Service Boundaries

Procure-to-Pay (P2P) is where enterprise spending concentrates: if requisitions bypass amount-tiered approvals, RFQs skip competitive quote evaluation, or the same employee both receives goods and signs off quality inspection, the business faces budget overruns, bid rigging, and book-to-physical discrepancies.

As the architectural deep dive for procurement execution in the **ERP series (WIKI-14)**, this article breaks down `omni-procurement` (8106) across **L1–L7**, explaining how it builds on **SRM suppliers** and the **Workflow engine** while handing clean documents downstream to **Inventory (`omni-inventory`), Asset (`omni-asset`), and Finance (`omni-finance`)**.

---

## 1. L1–L3 Positioning, End-to-End P2P Flow & Responsibility Boundaries

### 1.1 Seven Core Stages of the P2P Flow

```mermaid
flowchart LR
    M["1. Material & Category Catalog<br/>proc_material / category"] --> REQ["2. Purchase Requisition<br/>proc_requisition (requester_*)"]
    REQ -->|"Route by category + amount"| WF["3. Approval Workflow<br/>omni-workflow (8103)"]
    WF -->|"APPROVED callback"| RFQ["4. RFQ & Quote Comparison<br/>proc_rfq + SRM Portal Quotes"]
    RFQ -->|"Award / or Direct PO"| PO["5. Purchase Order<br/>proc_purchase_order (owner_*)"]
    PO --> GR["6. Goods Receipt & Independent QC<br/>proc_goods_receipt (SoD Recusal)"]
    GR -->|"Outbox event"| INV["7A. Inventory Putaway<br/>omni-inventory"]
    GR -->|"PASS + assetManaged"| AST["7B. Fixed Asset Card Creation<br/>omni-asset"]
    GR -->|"3-Way Match Source"| FIN["7C. AP Accrual & Settlement<br/>omni-finance"]
```

### 1.2 Crisp Cross-Service Trade-Offs

| Stage | Sole Authoritative Service | Why Keep It Out of `omni-procurement`? |
|---|---|---|
| Supplier vetting & portal quoting | `omni-srm` (8105) | Supplier onboarding, performance, and risk scoring form an independent loop; procurement queries only `APPROVED` suppliers and syncs quote snapshots |
| Approval models & runtime | `omni-workflow` (8103) | Never embed Flowable in procurement; procurement resolves model versions via `proc_approval_route`, starts approvals idempotently over internal API, and consumes completion events |
| Physical stock & moving average cost | `omni-inventory` (8109) | Confirmed receipts trigger warehouse putaway and cost recalculation via events; procurement never tracks stock balances |
| Physical fixed-asset cards | `omni-asset` (8107) | Only receipt lines with `qualityStatus=PASS && assetManaged=true` and an exact positive integer quantity spawn asset cards, keeping the asset ledger decoupled |
| Three-way matching, invoices & payouts | `omni-finance` (8110) | PO + GR + Invoice matching and accounting postings belong to the general ledger & AP domain |

---

## 2. L4 Business Architecture: Aggregate Capability Matrix & Independent QC SoD Guard

| Aggregate Module | Core Capabilities | Key Compliance & Risk Controls |
|---|---|---|
| **Config & Approval Routes** | Tenant default currency, category + amount-tier approval model routing | Tenant-shared configuration allowing distinct approval flows per spend tier |
| **Material Catalog** | Multi-level category tree, SKU/material attributes, `assetManaged` flag | Tenant-shared catalog aligned with `omni-master` master references |
| **Purchase Requisition** | Department demand requests, line items, workflow start & retry monitoring | Row-level DataScope keyed on **requester (`requester_*`)** |
| **RFQ & Quoting** | Invites multiple `APPROVED` suppliers, collects SRM portal quotes, awards winners | Freezes quote snapshots & line items; supports line-split or full-order award into POs |
| **Purchase Order & Contract** | Awarded POs, direct POs, framework contracts, opening open-PO imports, closure, and purchase returns/replacements | Locks price and tax-rate snapshots for downstream financial three-way matching |
| **Goods Receipt & Independent QC** | PO receiving, independent quality verdict (`PASS / REJECTED`), return linkage | **Segregation of Duties (SoD)**: the receiver and the QC inspector must never be the same user (violations are rejected and counted in `omni_procurement_receipt_quality_denials_total`) |

---

## 3. L5 Application Architecture: Sync Validation x Async Decoupling Topology

```mermaid
flowchart TB
    UI["omni-frontend<br/>views/procurement/**"] --> GW["omni-gateway :8102"]
    GW -->|"/api/procurement/**"| PROC["omni-procurement :8106<br/>Mgmt 19906 · Executor 9906"]

    PROC -->|"OpenFeign Identity / DataScope"| Auth["omni-auth :8100"]
    PROC -->|"OpenFeign Suppliers / Quotes"| SRM["omni-srm :8105"]
    PROC -->|"OpenFeign Legal Entities / Materials"| Master["omni-master :8108"]
    PROC -->|"OpenFeign Idempotent Approval Start"| WF["omni-workflow :8103"]

    PROC --> DB[("omni_procurement MySQL")]
    PROC --> Outbox["sys_mq_message<br/>(Delivered by mqRelayHandler)"] --> MQ["RocketMQ"]

    WF -->|"workflow.process.completed.v1"| MQ
    MQ -->|"proc_event_inbox idempotent consume"| PROC
    MQ -->|"Passed Asset Receipt Events"| AST["omni-asset :8107"]
    MQ -->|"Receipt QC Putaway Events"| INV["omni-inventory :8109"]
    FIN["omni-finance :8110"] -->|"3-Way Match / Tax Snapshot Verification"| PROC
```

---

## 4. L6 Data Architecture: Core Document-Chain ER Model & Aggregate-Specific Scope Columns

```mermaid
erDiagram
    proc_material_category ||--o{ proc_material : "categorizes"
    proc_approval_route ||--o{ proc_requisition : "routes_model"
    proc_requisition ||--o{ proc_requisition_line : "has_lines"
    proc_requisition ||--o{ proc_rfq : "triggers_rfq"
    proc_rfq ||--o{ proc_rfq_line : "rfq_lines"
    proc_rfq ||--o{ proc_rfq_supplier : "invites_vendors"
    proc_rfq ||--o| proc_purchase_order : "awards_po"
    proc_purchase_order ||--o{ proc_purchase_order_line : "po_lines"
    proc_purchase_order ||--o{ proc_goods_receipt : "receives"
    proc_goods_receipt ||--o{ proc_goods_receipt_line : "gr_lines"

    proc_requisition {
        bigint id PK
        bigint tenant_id
        varchar req_no UK
        bigint requester_user_id "SELF scope column"
        bigint requester_unit_id "DEPT scope column"
        varchar status
        int version
    }
    proc_purchase_order {
        bigint id PK
        bigint tenant_id
        varchar po_no UK
        bigint supplier_id
        bigint owner_user_id "SELF scope column"
        bigint owner_unit_id "DEPT scope column"
        decimal total_amount
        varchar status
        int version
    }
    proc_goods_receipt_line {
        bigint id PK
        bigint tenant_id
        bigint gr_id FK
        bigint po_line_id FK
        varchar quality_status "PENDING/PASS/REJECTED"
        tinyint asset_managed "1=triggers asset card creation"
        decimal received_qty
    }
```

### Aggregate-Specific Row-Level DataScope Mapping

Unlike CRM, where every aggregate uses `owner_*`, procurement documents carry distinct ownership semantics, so `ProcurementDataPermissionHandler` maps columns per aggregate:

| Table / Aggregate | Row-Level DataScope Columns | Rationale |
|---|---|---|
| `proc_requisition` | **`requester_user_id` / `requester_unit_id`** | Department requesters see requisitions they submitted |
| `proc_rfq`, `proc_purchase_order`, `proc_goods_receipt` | **`owner_user_id` / `owner_unit_id`** | Buyers see RFQs, POs, and goods receipts they own and follow up |
| Line-item child tables (`*_line` / `proc_rfq_supplier`) | **Inherited via aggregate root** | Zero redundant owner columns on line tables; header and line visibility stay 100% consistent |
| Materials, categories, approval routes, tenant config | **`TenantLine` only (tenant-shared)** | Company-wide shared material catalog and approval rule tables |
| `sys_mq_message` | **Excluded from `TenantLine` & `DataPermission`** | Enables background Outbox relay scanning across all tenants |

---

## 5. L7 Technical Architecture: Zero-Flowable Guard, Event Compensation & Observability Metrics

1. **Zero-Flowable Hard Constraint**: `omni-procurement/pom.xml` must never add `omni-common-workflow` or Flowable. Controlled workflow-start retries emit `omni_procurement_workflow_start_retries_total`.
2. **Dual-Path Safeguard Against Missing Asset Cards**: Once receipt QC passes, the primary path publishes a reliable Outbox event to `omni-asset`. A controlled internal candidate endpoint also allows `omni-asset` to run idempotent historical reconciliation, while `omni-asset`'s dual unique keys guarantee zero duplicate cards.
3. **Built-In ERP Observability Metrics**: Procurement natively exports low-cardinality Prometheus metrics wired straight into the Grafana `Service RED` dashboard:
   - `omni_procurement_receipt_quality_lines_total{status}` (QC `pending / released / rejected` line counts)
   - `omni_procurement_receipt_quality_denials_total{result}` (independent QC SoD denials: `same_actor / actor_unverified`)
   - `omni_procurement_purchase_returns_total{result}` (purchase return and replacement PO counts)
4. **Monetary Precision Contract**: Unit prices and amounts emitted to Asset and Finance travel strictly as **JSON decimal strings**, eliminating floating-point rounding drift.

---

## Further Reading

- [Procurement P2P Illustrated Tutorial](./usage-procurement.en.md)
- [Fixed Asset Lifecycle & Atomic Occupancy Architecture](./erp-asset-lifecycle-and-occupancy.en.md)
- [SRM Supplier Lifecycle & Portal Saga](./erp-srm-lifecycle-and-portal-saga.en.md)
- [Procurement Engineering Truth Document (Chinese source)](../procurement.md)
