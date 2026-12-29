# 0. Master Data Fundamentals & End-to-End Business Flows

In an enterprise running sales, procurement, warehousing, and finance side by side, the first thing to break is rarely a complex algorithm — it is foundational records calling the same entity by different names: CRM records a customer as "Shanghai Smart Manufacturing Trading Co., Ltd.", SRM registers that same company as a supplier named "Smart Mfg Trading", the warehouse mixes material units across "pc / PCS / ea", and finance cannot reconcile which two documents belong to the same legal entity.

**Master Data Management (MDM)** serves as the authoritative "household registry" across every system in the company. This guide explains the distinction between master data, reference data, and dictionaries from first principles, and traces real business flows to show how trading partner and material records flow across departments to power end-to-end operations and finance.

## 1. Plain-Language Guide: Four Categories of Foundational Data

| Data Category | Plain-Language Analogy | Typical Examples | Omni-Stack Owning Module |
|---|---|---|---|
| **Master Data** | The enterprise's "core ID card and registry", reused long-term across departments | Legal entities (`LE-PILOT-01`), standard material SKUs (`SKU-WIKI-001`), unified business partner records (companies acting as both customer and supplier) | Master Data Hub `omni-master` (8108) |
| **Dictionaries & Codes** | "Standard dropdown option lists" used when filling out forms | Units of measure (`proc_material_unit`), SKU categories (`md_sku_category`), asset categories | Base Platform `omni-base` (8101) |
| **Domain Reference Data** | "Specialized parameter books" owned by a single functional department | Warehouses & bins (Inventory), chart of accounts / FX rates / tax versions / partner payment terms (Finance), work-center rates (Manufacturing) | Maintained autonomously by each owning business microservice |
| **Transactional Data** | Daily "running ledgers and vouchers" | Sales orders, purchase goods receipts, production work orders, general ledger vouchers | Owned by each transaction service; references master data IDs only |

### Why Is a "Three-Layer Business Partner View" Needed?
A large enterprise group (for example, East China Smart Manufacturing Group) may simultaneously trade with both our **East China Branch** and our **South China Subsidiary** — receiving 30-day net payment terms in East China while requiring prepayment in South China — and it may buy our finished goods (customer role) while supplying raw materials to us (supplier role). Cramming all of those fields into a single flat table inevitably causes conflicts:
1. **General Legal Entity Layer**: Registers the single legal identity (legal name, unified social credit code, domestic/overseas indicator, and orthogonal blacklist flag).
2. **Business Role Layer**: Declares whether the partner acts as a `CUSTOMER`, a `SUPPLIER`, or both simultaneously.
3. **Our Legal-Entity Accounting View**: Independently maintains cooperation status, prepayment/credit-term mode, and credit-control routing per `(partner x our legal entity x business role)`.

## 2. End-to-End Master Data Business Flow Panorama

### 2.1 Legal Entity Creation & Automatic Internal Partner Sync Flow

When an administrator creates one of our legal entities in the Master Data Hub (for example, `LE-PILOT-01` with base currency `CNY`), the system automatically creates a corresponding internal partner (`INT-*`) in the partner master within the same local transaction so intercompany transactions are automatically exempted from external credit-limit holds:

```mermaid
flowchart LR
    A["1. MDM Admin Creates Our Legal Entity<br/>LE-PILOT-01 / CNY"] --> B["2. Same-Transaction Internal Partner Sync<br/>is_internal=1 / linked_legal_entity_id"]
    B --> C["3. Publish Internal Partner Sync Event<br/>master-domain-event"]
    C --> D["4. Sales / Procurement / Finance Identify Internal Trade<br/>Auto-Exempt External Credit Limit Holds"]
```

### 2.2 Unified Partner Lifecycle & Downstream Operations/Finance Consumption Flow

Whether a business partner originates from the Master Data creation wizard or converges asynchronously via events from CRM customers / SRM suppliers, it passes through four gates — pre-deduplication, onboarding approval, legal-entity binding, and real-time pre-transaction verification:

```mermaid
sequenceDiagram
    participant U as Business User / Admin
    participant CRM as CRM / SRM Autonomous Domains
    participant MDM as Master Data Hub (omni-master)
    participant WF as Workflow Engine (omni-workflow)
    participant SAL as Sales / Procurement Execution
    participant FIN as Finance Credit Control (omni-finance)

    U->>MDM: 1. Enter name and unified social credit code in creation wizard
    MDM-->>U: 2. Pre-deduplication check (reuse existing entity or append role on hit)
    MDM->>WF: 3. Launch two-stage onboarding approval (MDM initial review -> Finance review)
    WF-->>MDM: 4. Approval completed event -> activate partner and unlock legal-entity binding
    CRM->>MDM: 5. Or converge CRM/SRM changes asynchronously via Outbox to build source mappings
    SAL->>MDM: 6. Synchronously validate onboarding, role, and blacklist before confirming SO / PO
    SAL->>FIN: 7. Synchronously check overdue AR and freeze credit limit using idempotency key
```

### 2.3 Sensitive Change Approval & Conflict Review Flow

- **Sensitive Field Change Approval**: When an active partner needs to change its legal name, tax ID, or core bank account, the tenant governance policy automatically intercepts direct edits, generates a field-level before/after diff change request for approval, and applies the update with a historical snapshot only after approval completes.
- **No Silent Overwrites on Cross-System Mapping Conflicts**: If a CRM customer and an SRM supplier share the same name but carry conflicting tax registrations, the system routes the record into the **Source Mapping & Conflict Review** queue for manual adjudication rather than silently overwriting the existing master record.

![Master data source mapping and conflict review screen: conflict-free mappings converge automatically while conflicting records are routed to the pending review queue](../images/en-US/master-source-mapping.png)

## 3. Continue Reading This Series

- [1. Why Hub-and-Spoke Architecture](mdm-why-hub-and-spoke.en.md): Breaks down why Omni-Stack rejects one mega table in favor of a Hub-and-Spoke design.
- [2. Three-Tier Data Authority Boundaries](mdm-authority-boundaries.en.md): Separates master data, dictionaries/codes, and the four domain reference table boundaries.
- [3. Outbox + Inbox Event Convergence](mdm-event-sync-inbox.en.md): Explains how cross-service master data synchronizes asynchronously with idempotency.
- [4. Missing-Data Fallback Philosophy & Drift Guardrails](mdm-fallback-and-guardrails.en.md): Contrasts strict sales blocking against soft manufacturing warnings.
- [5. Master Data Four-Layer Architecture & Data Model](mdm-four-layer-architecture.en.md): Dives into the complete Business, Application, Data (ER), and Technical architecture.
