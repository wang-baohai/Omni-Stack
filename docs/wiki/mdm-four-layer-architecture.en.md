# 5. Master Data Four-Layer Architecture & Data Model (Business / Application / Data / Technical)

The previous articles explained the "why" behind master data governance from fundamentals, design rationale, authority boundaries, and event convergence. From an architect's perspective, this article unfolds `omni-master` (8108) and the BP-MDM-2026 integrated partner & credit-control system into a complete four-layer panorama: **Business Architecture -> Application Architecture -> Data Architecture -> Technical Architecture**.

## 1. Business Architecture (L4): Capability Map & Orthogonal Governance Boundaries

Omni-Stack consolidates master data business capabilities into **4 core governance domains + 1 non-negotiable financial credit-control boundary**:

```mermaid
flowchart TB
    subgraph CAP["omni-master Four Core Capability Domains"]
        C1["Legal Entity Domain<br/>Our Legal Entities / Base Currency / INT-* Internal Partners"]
        C2["Standard Material SKU Domain<br/>Unified Codes / Controlled UoM Dictionary / Conversions"]
        C3["Unified Business Partner (BP) Domain<br/>General Entity / Dual Roles / Legal-Entity View / 6 Child Resources / Groups"]
        C4["Governance & Convergence Domain<br/>Pre-Dedup / Policy Engine / Field-Diff Approval / Mapping Conflict Review"]
    end
    subgraph EXT["Cross-Domain Collaboration & Explicit Non-Ownership Boundaries"]
        E1["CRM / SRM<br/>Retain Leads, Portals, Performance & Row-Level Ownership"]
        E2["omni-finance<br/>Sole Owner of Credit Pools & Append-Only Credit Ledger"]
        E3["omni-workflow<br/>Hosts Two-Stage Onboarding & Sensitive-Change BPMN Approvals"]
    end
    C3 --- E1
    C3 --- E2
    C4 --- E3
```

### Orthogonal Three-State Partner Admission Matrix

To prevent "approval rejection", "operational suspension", and "risk blacklisting" from overwriting one another, the system models admission using **independent orthogonal states**:

| Dimension | Status Enum | Business Semantics | Blocks New Transactions? |
|---|---|---|---|
| `approval_status` | `DRAFT` / `PENDING` / `APPROVED` / `REJECTED` | Onboarding or change-approval progress | Transactions cannot be activated unless `APPROVED` |
| `business_status` | `ACTIVE` / `SUSPENDED` / `INACTIVE` | Day-to-day operational enable/disable posture | Blocks new orders if not `ACTIVE` |
| `blacklisted` | `0` (Normal) / `1` (Blacklisted) | Independent risk-control blacklist flag | Strictly blocks all new sales/purchase orders when `1` |
| Legal-entity view `cooperation_status` | `ACTIVE` / `SUSPENDED` / `TERMINATED` | Cooperation posture scoped to a single legal entity | Blocks only under that legal entity without affecting others |

## 2. Application Architecture (L5): Hub-and-Spoke & Sync/Async Topology

- **Synchronous Channel (Transaction Defense Line)**: Before `omni-sales` confirms a quotation or `omni-procurement` places a purchase order, it calls `omni-master` synchronously via internal OpenFeign to verify partner roles, legal-entity bindings, and blacklist status; `omni-sales` also synchronously calls `omni-finance` to freeze credit limits idempotently by `sourceActionId`.
- **Asynchronous Channel (Master Data Convergence)**: `omni-crm` (`crm-domain-event`), `omni-srm` (`srm-domain-event`), and `omni-procurement` emit changes through their own database `sys_mq_message` Transactional Outbox tables. `omni-master` deduplicates and converges them via unique keys in `md_sync_inbox`, then broadcasts master updates back downstream over `master-domain-event` to refresh caches and read-only markers.
- **Frontend Reuse Architecture**: `omni-frontend` extracts `PartnerCreateWizard`, `PartnerOverviewDrawer`, and `PartnerFieldDiffViewer` as shared cross-module components so CRM Customers, SRM Suppliers, and the Master Data Hub deliver a single unified Partner 360 experience.
- **Prunable Autonomy Boundary**: When deployed with a lightweight preset (such as `crm` alone without `omni-master`), the master data client in `omni-crm` uses optional injection and degrades gracefully to local autonomy, ensuring lightweight presets always start cleanly.

## 3. Data Architecture (L6): SAP BP Three-Layer ER & Generated-Column Uniqueness Guards

```mermaid
erDiagram
    md_legal_entity ||--o| md_partner : "syncs INT-* internal"
    md_partner ||--o{ md_partner_role : "has roles (CUSTOMER/SUPPLIER)"
    md_partner ||--o{ md_partner_legal_entity : "company code view"
    md_legal_entity ||--o{ md_partner_legal_entity : "scopes"
    md_partner ||--o{ md_partner_address : "addresses"
    md_partner ||--o{ md_partner_tax_profile : "tax profiles"
    md_partner ||--o{ md_partner_bank_account : "bank accounts"
    md_partner ||--o{ md_partner_qualification : "qualifications"
    md_partner ||--o{ md_partner_ext_code : "external codes"
    md_partner_group ||--o{ md_partner_group_member : "contains"
    md_partner ||--o{ md_partner_group_member : "joins"
    md_partner ||--o{ md_source_mapping : "maps CRM/SRM IDs"
    md_partner ||--o{ md_partner_change_request : "approval diff"
```

### Core Table Ownership & Data Invariants

| Table Name | Owning Service | Key Uniqueness Guards & Data Invariants |
|---|---|---|
| `md_partner` | `omni-master` | Stored generated column `active_credit_code_guard` enforces uniqueness only on `deleted=0` domestic entities using normalized uppercase whitespace-trimmed credit codes (soft-deleted rows do not occupy the unique key); `active_internal_entity_guard` guards internal partner uniqueness |
| `md_partner_role` | `omni-master` | Unique on `(tenant_id, partner_id, role_code)`; cross-domain callers may only add/update their own role and may never delete another domain's role |
| `md_partner_legal_entity` | `omni-master` | Unique on `active_ple_guard = partner_id:legal_entity_id:role_code`; carries `owner_user_id` / `owner_unit_id` and a `version` optimistic lock |
| `md_partner_address` / `tax_profile` / `ext_code` | `omni-master` | Generated columns enforce at most one default address per purpose, at most one default tax profile, and tenant-wide uniqueness of external codes by `ext_system:legal_entity_id:ext_code` |
| `md_source_mapping` / `md_sync_inbox` | `omni-master` | Unique mapping on `(tenant_id, source_domain, source_type, source_id)`; unique index on `event_id` guarantees strictly idempotent MQ consumption |
| `fin_credit_pool` / `fin_credit_ledger` | `omni-finance` | **Credit pools belong to Finance, not Master Data**, keeping order credit holds, FIFO invoice occupation, credit memos/reversals, and settlement releases inside a single local MySQL ACID transaction with AR billing; `fin_credit_ledger` is strictly Append-Only |

## 4. Technical Architecture (L7): Security Isolation, Masking, Concurrency Locks & Drift Guardrails

1. **Multi-Tenancy & Row-Level Legal-Entity Isolation**: `omni-master` enables MyBatis-Plus `TenantLine` across all `md_*` tables (excluding `sys_mq_message`). On top of tenant isolation, `MasterDataPermissionHandler` filters legal-entity accounting views (`md_partner_legal_entity`) and change requests (`md_partner_change_request`) by authorized legal entities and row-level scope, while shared header tables (`md_partner` / `md_sku`) remain readable across the tenant.
2. **PII Masking Guard**: `MasterPiiMasker` uniformly masks contact phone numbers and `md_partner_bank_account.account_no`. Only accounts holding the `master:pii:view` permission can request plaintext reveal with an audit trail; standard queries return masked values by default.
3. **Zero-Flowable-Intrusion Approval Orchestration**: `omni-master` carries zero Flowable engine dependencies. Instead, it triggers `partner_onboarding_two_stage` and `partner_change_approval` in `omni-workflow` over internal OpenFeign, and consumes `workflow.process.completed.v1` events to atomically apply field-level diffs.
4. **Concurrency & Anti-Drift Controls**: Partner and legal-entity view updates use `version` optimistic locking to prevent lost updates; source mappings and the sync inbox rely on database unique indexes to absorb retry jitter; `omni-cli` quality gates continuously inspect schema fields and cross-service contracts to prevent drift.

## Further Reading

- Authoritative architectural decision specs (Chinese source): [Cross-Domain Partner & Credit-Control Architecture](../design/partner-mdm-architecture.md) · [Master Data Governance Specification](../design/mdm-governance.md)
- Master Data engineering reference sheet (Chinese source): [Master Data (`omni-master`)](../master.md)
- Back to UI walkthrough: [Master Data & Reference Data Governance Tutorial](usage-master.en.md)
