# 1. ERP Architecture Panorama and Seven-Service Collaboration Boundaries

If you usually work on single-purpose apps, reading enterprise ERP docs for the first time can feel overwhelming with acronyms like O2C, P2P, M2I, R2R, MRP, WIP, Hub-and-Spoke, and Transactional Outbox. Strip away the jargon and ERP answers six plain operational questions every real business faces daily: **what to sell, what to buy, what to make, where stock sits, whether cash was collected, and whether the company actually made money this month.**

This article first introduces ERP fundamentals and the four business-finance loops in plain language, then maps Omni-Stack's ERP microservices, cross-service collaboration boundaries, four-layer architecture, and common architectural misconceptions.

> This article is the global architectural overview of the **ERP Topic (WIKI-14)**, bridging the 3 foundation guides above to the 11 domain architectural deep dives below (CRM / SRM / Procurement / Asset / Sales / Inventory / Manufacturing / General Ledger / AP-AR & Credit / Project / HR). Authoritative runtime contracts for each domain live in their respective engineering truth docs ([CRM](../crm.en.md), [SRM](../srm.en.md), [Procurement](../procurement.en.md), [Asset](../asset.en.md), [Master](../master.en.md), [Inventory](../inventory.en.md), [Finance](../finance.en.md), [Sales](../sales.en.md), [Manufacturing](../manufacturing.en.md), [Project](../project.en.md), [HR](../hr.en.md)); capabilities described for modules excluded from a trimmed preset project do not apply.

## 0. Before You Start: What ERP Manages, the Four Flows & Why Rules Are Strict

### 1. Why Enterprises Need ERP: From Siloed Spreadsheets to Four Unified Flows
A tiny shop can run on spreadsheets and chat threads, but once a company grows into multiple legal entities, warehouses, and hundreds of SKUs, disconnected books break down fast: stock exists on paper but not on the shelf, sales keeps shipping to overdue customers, and finance spends month-end nights chasing ledgers that never balance. ERP binds four flows into one consistent truth: **physical flow (where goods move), document flow (written evidence at each step), cash flow (money in and out), and information flow (shared real-time state).**

### 2. Plain-Language Guide to the Four Core Business-Finance Chains

| Acronym | Full Name | What It Does in One Line | Business & Financial Outcome |
|---|---|---|---|
| O2C | Order to Cash | Quote customer -> check credit & confirm order -> ship stock -> invoice & collect cash | Turns customer demand into verifiable receivables and collected cash |
| P2P | Procure to Pay | Issue purchase order -> receive & inspect goods -> 3-way match invoice -> approve payment | Stops paying before inspection or overpaying inflated supplier invoices |
| M2I | Make to Inventory | Compute MRP net shortage -> issue materials & report labor -> independent QC -> receive finished goods | Tracks exact material shortages and work-in-process (WIP) production cost |
| R2R | Record to Report | Auto-generate balanced GL vouchers from business events -> replay exceptions -> reconcile sub-ledgers -> lock period & publish statements | Replaces manual month-end keying with auditable, tamper-proof financial statements |

### 3. Why ERP Enforces So Many "Strict" Guardrails
Rules that look heavy at first — unified partner master data, synchronous credit freezing on order confirmation, forbidding negative inventory, two-stage stocktake approval, blocking direct GL reversal on 7 protected sub-ledger voucher types, HTTP 423 cutover locking, keeping project timesheets out of statutory GL, and 3-stage 3-fingerprint payroll handoffs — exist to stop cross-department conflicts from causing bad debt, broken moving-average costs, ledger drift, or privacy leaks. Architecturally, enterprise ERP evolved from manual ledgers, departmental silos, and monolithic suites into **domain-autonomous microservices + Hub-and-Spoke master data + synchronous OpenFeign guardrails + asynchronous Transactional Outbox posting**, avoiding cross-DB XA lock bottlenecks while preserving end-to-end accounting integrity.

> Want the complete 100-unit order storyline, quick arithmetic proofs (such as how negative stock breaks moving-average cost), the five-generation ERP evolution, and honest capability boundaries? Start with the 3 foundation guides right above this page: [1. ERP Basics & the Four Flows](erp-fundamentals-basics.en.md) · [2. Why ERP Guardrails Work This Way](erp-fundamentals-mechanics.en.md) · [3. ERP Evolution & Future Direction](erp-fundamentals-evolution.en.md).

## 1. Independent Data and Boundaries Across the Seven Core ERP Services

| Service | HTTP Port / Independent DB | Table Prefix & Permission Boundary | MQ & Synchronous Collaboration Pattern | Further Reading in This Section |
|---|---|---|---|---|
| omni-master | 8108 / omni_master | `md_*`; enables MasterDataPermissionHandler (3-layer isolation across legal-entity bindings & change requests) | 4 independent consumer groups converge upstream events; Outbox broadcasts master-domain-event | [Master Data Governance (WIKI-15)](mdm-why-hub-and-spoke.en.md) |
| omni-sales | 8111 / omni_sales | `sal_*`; no row-level interceptor — enforces legal-entity authorization + four-layer business guardrails | Zero Outbox publishing; consumes only 3 read-only projections; all cross-service writes/checks use synchronous Feign | [2. Sales Fulfillment, Four Guardrails & Credit Control](erp-sales-o2c-credit.en.md) |
| omni-inventory | 8109 / omni_inventory | `inv_*`; no row-level interceptor — enforces immutable movements + row locks forbidding negative stock | Outbox emits inventory-stock-movement-event / inventory-supplier-return-event; sales & manufacturing stock moves use synchronous Feign | [3. Inventory Ledger & Moving-Average Valuation](erp-inventory-valuation.en.md) |
| omni-manufacturing | 8112 / omni_manufacturing | `manufacturing_*`; zero @OperLog | Zero MQ / zero Outbox; material issue, completion receipt, open supply, and operation/scrap posting all use synchronous Feign | [4. Manufacturing MRP, Work Orders & WIP Costing](erp-manufacturing-mrp-wip.en.md) |
| omni-finance | 8110 / omni_finance | `fin_*`; enables FinanceDataPermissionHandler (6-table isolation across credit control, payment terms & partner FX) | Consumes inventory/procurement events for auto-posting, synchronously pulls sales fulfillments for AR invoicing, and publishes tax configs | [5. GL Auto-Posting & Period Closing](erp-auto-posting-closing.en.md) · [6. AP/AR, Credit Control & Bank/Tax](erp-finance-apar-treasury.en.md) |
| omni-project | 8113 / omni_project | `prj_*`; enables ProjectDataPermissionHandler (project-member filtering); zero @OperLog | Zero MQ / zero Outbox; timesheets record management cost; profitability calls Finance via HMAC ProjectProfitDelegation | [7. Project WBS, Timesheets & Profitability Trimming](erp-project-profitability.en.md) |
| omni-hr | 8114 / omni_hr | `hr_*`; enables @HrAnyDataScope + DEPT_LEADER direct-report narrowing; zero @OperLog | Consumes only workflow-domain-event (leave callbacks); payroll handoff to Finance uses a synchronous 3-stage protocol | [8. HR Privacy Isolation & Three-Stage Payroll](erp-hr-privacy-payroll.en.md) |

All 19 databases across the full stack — including the 7 ERP services above (17 business databases plus the two infrastructure databases for Nacos and XXL-JOB, with 14 business services each maintaining an independent Outbox) — are registered in MigrationTargetCatalog and governed uniformly by Liquibase incremental migrations:

![Unified migration catalog across all 19 databases and Outbox business database boundaries evidence](../images/en-US/evidence-erp-outbox-topology.png)

In the Cloud Console Workspace "App Directory", every ERP application is grouped by business domain so business users never need to know underlying service boundaries:

![Workspace App Directory panorama: the seven ERP microservices grouped by Finance & Tax, Supply Chain & Sales, Manufacturing & Projects, HR & Organization, and Platform & Governance](../images/en-US/platform-workspace-apps.png)

## 2. Three Core Cross-Service Collaboration Lanes

```mermaid
flowchart LR
    CRM["CRM / SRM / Procurement"] -- "Outbox convergence" --> MDM["omni-master (8108)<br/>Legal Entity / SKU / Unified Partner"]
    MDM -- "master-domain-event" --> DOWN["Downstream read-only projections"]
    SAL["omni-sales (8111)<br/>Quotes & Sales Orders"] -- "Sync Feign 4-layer guardrails" --> MDM
    SAL -- "Sync Feign freeze/unfreeze" --> FIN["omni-finance (8110)<br/>GL / AP-AR / Credit / Closing"]
    SAL -- "Sync Feign reserve/deliver/return" --> INV["omni-inventory (8109)<br/>3 Physical Buckets + Moving Avg"]
    MFG["omni-manufacturing (8112)<br/>MRP / Work Orders / WIP"] -- "Sync Feign issue/completion" --> INV
    MFG -- "Sync Feign operation/scrap" --> FIN
    INV -- "Outbox: stock-movement" --> FIN
    FIN -- "Sync pull fulfillment to invoice" --> SAL
    PRJ["omni-project (8113)"] -. "HMAC ProjectProfitDelegation" .-> FIN
    HR["omni-hr (8114)"] -- "3-stage 3-fingerprint handoff" --> FIN
```

1. Master-data convergence & broadcast lane: Upstream CRM, SRM, and Procurement write to their local Outbox; `omni-master` deduplicates on `md_sync_inbox (tenant_id, event_id)`, invokes `importSources` to merge or route records to the `PENDING` manual-review queue, and `MasterDomainEventPublisher` broadcasts v2 envelope events downstream.
2. Synchronous strong-consistency guardrail lane: Sales quote creation 409 mapping checks, order confirmation four-layer guardrails and credit freezing, inventory reservation/delivery/sales return, manufacturing material issue/completion receipt, and HR payroll accrual handoff all use synchronous OpenFeign for immediate pass/reject decisions — eliminating async windows that cause overselling, credit breaches, or negative stock.
3. Asynchronous reliable posting & replay lane: Inventory stock movements and supplier returns are delivered via the `sys_mq_message` Transactional Outbox to `omni-finance` to generate immutable GL vouchers. Missing accounts, missing FX rates, or locked periods isolate entries into `fin_posting_exception` for idempotent replay under the original key once configuration is fixed.

![Finance Management overview: upstream business documents converge here into GL vouchers, posting exceptions, and AP/AR settlement entry points](../images/en-US/finance-overview.png)

## 3. Four Common Misconceptions Architects Hit

| Common Misconception | Actual Engineering Truth |
|---|---|
| Every cross-domain write goes through MQ Outbox | False. `omni-sales`, `omni-manufacturing`, and `omni-project` publish zero business Outbox events; actions requiring immediate stock deduction, credit freezing, or oversell protection all use synchronous OpenFeign plus explicit compensation |
| Sales delivery automatically pushes AR invoices to Finance via Outbox | Sales delivery triggers `omni-inventory` to emit an Outbox event for Finance to post the inventory COGS voucher; sales AR invoices and credit memos are synchronously pulled by `omni-finance` from sales fulfillments |
| Every JSON numeric field is always serialized as a string | Only monetary amounts, unit prices, and high-precision quantity fields in Finance/Asset/Inventory contracts use decimal strings — do not generalize this to ordinary counts or integer fields |
| `sourceActionId` is a universal cross-service idempotency key | Each domain maintains its own local unique indexes and Inbox constraints; replay semantics and concurrency isolation boundaries must be verified per service |

## 4. L4–L7 Four-Layer Architecture Panorama: 11-Service Capability Map, Cross-DB Lineage & Guardrails

### 4.1 L4 Business Architecture: From 4 Front-Office & Supply-Chain Services to 7 Core ERP Services (11-Service Panorama)

In Omni-Stack, the full enterprise ERP suite comprises **4 customer, supply-chain, and asset front-office services** (`omni-crm`, `omni-srm`, `omni-procurement`, `omni-asset`) and **7 core operations-and-finance services** (`omni-master`, `omni-sales`, `omni-inventory`, `omni-manufacturing`, `omni-finance`, `omni-project`, `omni-hr`) — 11 independent-database microservices in total:

| Business-Finance Chain | Connected Microservices | Business Outcome & Authoritative Boundaries |
|---|---|---|
| **L2C / O2C (Lead -> Sales -> Cash)** | `crm -> master -> sales -> inventory -> finance` | Lead-to-won opportunity -> unified partner convergence -> sales four-layer guardrails & credit freeze -> inventory outbound -> Finance fulfillment pull, AR invoicing & collection |
| **S2P / P2P (Source -> Procure -> Asset/Stock -> Pay)** | `srm -> procurement -> inventory / asset -> finance` | Supplier portal onboarding -> requisition approval & RFQ award -> independent QC receipt -> auto asset card creation or inventory putaway -> zero-tolerance 3-way match & approved payout |
| **M2I (Plan -> Make -> Putaway -> Cost)** | `sales / inventory -> manufacturing -> inventory -> finance` | Compute MRP net shortage from demand & safety stock -> material issue / labor report / independent QC -> finished-goods receipt & WIP settlement -> routing & scrap cost posting |
| **R2R & Org Operations (GL / Project / HR)** | `master + project + hr -> finance` | Four-dimensional opening cutover & period closing lock; management-basis project WBS timesheets + HMAC 4-layer profitability trimming; HR privacy narrowing + 3-stage 3-fingerprint payroll handoff |

### 4.2 L6 Data Architecture: Cross-DB Documents -> Three Physical Buckets -> Immutable GL Lineage (ER)

```mermaid
erDiagram
    MD_PARTNER_AND_SKU ||--o{ SALES_AND_PROC_DOCS : "referenced_by_id"
    SALES_AND_PROC_DOCS ||--o{ INV_LEDGER_AND_BUCKETS : "mutates_physical_stock"
    INV_LEDGER_AND_BUCKETS ||--o{ FIN_POSTING_INBOX : "outbox_stock_movement"
    FIN_POSTING_INBOX ||--|| FIN_GL_VOUCHER : "posts_immutable_gl"
    FIN_POSTING_INBOX ||--o| FIN_POSTING_EXCEPTION : "queues_on_missing_rule"
    FIN_GL_VOUCHER ||--o{ FIN_SUBLEDGER_AR_AP : "reconciles_subledger"

    MD_PARTNER_AND_SKU {
        bigint tenant_id
        bigint legal_entity_id
        varchar unified_code UK
    }
    INV_LEDGER_AND_BUCKETS {
        bigint tenant_id
        decimal on_hand_qty "On-hand bucket"
        decimal reserved_qty "Reserved bucket"
        decimal in_transit_qty "In-transit bucket"
        decimal moving_avg_cost "Moving-average unit cost"
    }
    FIN_GL_VOUCHER {
        bigint id PK
        bigint tenant_id
        varchar period_key "yyyy-MM period close lock"
        varchar source_action_id UK "Idempotent source key"
        tinyint immutable "Never mutate after posting; red-ink reversal only"
    }
```

### 4.3 L7 Technical Architecture: Five Hard Guardrails for Business-Finance Integration

1. **No Cross-DB XA Distributed Transactions**: High-concurrency oversell, credit-overdraft, and negative-stock protections rely on synchronous OpenFeign + row locks + optimistic locking; GL posting, asset card creation, and master-data sync rely on Transactional Outbox + downstream Inbox unique-key idempotency.
2. **Immutable Posted Vouchers + Red-Ink Reversals**: The 7 protected sub-ledger voucher classes can never be reversed or deleted directly inside the General Ledger — reversals must originate from source business red-ink documents so GL and sub-ledgers stay reconciled permanently.
3. **Four-Dimensional Opening Cutover Lock**: Opening inventory, AP/AR balances, fixed assets, and open orders must pass trial-balance checks and execute `/cutover/{key}/activate` to lock baselines; retroactive opening edits are blocked once locked.
4. **Decimal-String Monetary Contract**: Cross-service JSON payloads for Finance, Asset, and Procurement unit prices and monetary amounts must travel as decimal strings — never JSON floating-point numbers.
5. **Replayable Posting Exception Queue**: Whenever auto-posting encounters a missing account, missing FX rate, or closed period, events are never dropped — they land in `fin_posting_exception` for one-click idempotent replay under the original key.

## 5. Eleven Deep-Dive Architectural Guides in This Series

### Customer Relationship, Supply Chain & Fixed Assets
1. [CRM Sales Pipeline, Six-Layer Security Defense & Four-Layer Architecture](erp-crm-pipeline-and-security.en.md) (paired tutorial: [CRM Sales Pipeline Tutorial](usage-crm.en.md))
2. [SRM Supplier Lifecycle, Portal Saga & Four-Layer Architecture](erp-srm-lifecycle-and-portal-saga.en.md) (paired tutorial: [SRM & Supplier Portal Tutorial](usage-srm.en.md))
3. [Procurement End-to-End (P2P) Architecture, Aggregate Permissions & Cross-Service Boundaries](erp-procurement-p2p-boundaries.en.md) (paired tutorial: [Procurement P2P Tutorial](usage-procurement.en.md))
4. [Fixed Asset Lifecycle, Atomic Occupancy & Four-Layer Architecture](erp-asset-lifecycle-and-occupancy.en.md) (paired tutorial: [Fixed Asset Management Tutorial](usage-asset.en.md))

### Seven Core Operations-and-Finance Mechanisms
5. [2. Sales Fulfillment (O2C), Four-Layer Order Guardrails & Partner Credit Control](erp-sales-o2c-credit.en.md) (paired tutorial: [Sales Management Tutorial](usage-sales.en.md))
6. [3. Inventory Movement Ledger, Three Physical Buckets & Moving-Average Valuation](erp-inventory-valuation.en.md) (paired tutorial: [Warehouse & Inventory Management Tutorial](usage-inventory.en.md))
7. [4. Manufacturing Execution: MRP Net Shortage, Work-Order Lifecycle & WIP Costing](erp-manufacturing-mrp-wip.en.md) (paired tutorial: [Manufacturing Execution Tutorial](usage-manufacturing.en.md))
8. [5. General Ledger: Auto-Posting, Immutable Vouchers, Opening Cutover & Period Closing](erp-auto-posting-closing.en.md) (paired tutorial: [Finance & Period Closing Tutorial](usage-finance.en.md))
9. [6. AP/AR Settlement, Zero-Tolerance Three-Way Match, Credit Pools & Bank/Tax Reconciliation](erp-finance-apar-treasury.en.md) (paired tutorial: [Finance & Period Closing Tutorial](usage-finance.en.md))
10. [7. Project Accounting: WBS, Management-Basis Timesheets & HMAC Four-Layer Profitability Trimming](erp-project-profitability.en.md) (paired tutorial: [Project Management Tutorial](usage-project.en.md))
11. [8. Human Resources: Account Decoupling, Privacy Narrowing & Three-Stage Three-Fingerprint Payroll](erp-hr-privacy-payroll.en.md) (paired tutorial: [Human Resources Tutorial](usage-hr.en.md))
