# SRM Supplier Lifecycle, Portal Saga & Four-Layer Architecture

In manufacturing and modern supply chains, **SRM (Supplier Relationship Management) is the foundation of the entire source-to-pay chain**. If an unvetted vendor can receive orders without onboarding approval, or if an external supplier registering on the portal can tamper with internal buyer ownership, downstream purchase orders (`omni-procurement`), goods receipts (`omni-inventory`), and AP payouts (`omni-finance`) inherit severe fraud risk.

As the architectural deep dive for supplier governance in the **ERP series (WIKI-14)**, this article unpacks `omni-srm` (8105) across **L1–L7**, detailing its lifecycle state machine, **cross-service Portal Enrollment Saga**, evaluation & risk models, and child-table DataScope inheritance.

---

## 1. L1–L3 Positioning, Portal Enrollment Saga & Design Trade-Offs

### 1.1 Clear Division Between SRM, Procurement & Asset

- **`omni-srm` (8105) owns**: Supplier master records, qualifications & bank accounts, invite-based enrollment, the external Supplier Portal (`/supplier-portal`), onboarding approval integration, performance evaluation templates & scoring, dynamic risk scoring & blacklisting/elimination, and portal quote submissions for procurement RFQs.
- **Explicit Boundaries**: Requisitions/POs/goods receipts belong to `omni-procurement`, fixed-asset ledgers belong to `omni-asset`, and workflow execution belongs to `omni-workflow`.

### 1.2 Cross-Service Supplier Portal Self-Enrollment Saga

A self-registered account starts with only the baseline `USER` role — it must neither access the internal console nor impersonate an approved supplier without invitation verification. `omni-srm` and `omni-auth` coordinate safe role elevation and onboarding via an idempotent Saga:

```mermaid
sequenceDiagram
    autonumber
    actor Buyer as Internal Buyer
    actor Vendor as External Supplier Account (USER Role)
    participant SRM as omni-srm (8105)
    participant Auth as omni-auth (8100)
    participant WF as omni-workflow (8103)

    Buyer->>SRM: 1. Generate supplier invite (returns one-time inviteToken, DB stores SHA-256 only)
    Vendor->>SRM: 2. Submit enrollment with inviteToken + idempotent client requestId + credit code
    SRM->>SRM: 3. Validate invite expiry/quota (atomic version increment)<br/>Check active_user_guard to prevent concurrent duplicate enrollments
    SRM->>SRM: 4. Create srm_supplier (internal owner NULL!) + srm_supplier_enrollment
    SRM->>Auth: 5. Saga step: internal API grants SUPPLIER role to the account
    SRM->>SRM: 6. Bind srm_supplier_portal_user (unique tenant_id + user_id)
    SRM->>WF: 7. Launch supplier-onboarding approval workflow
    WF-->>SRM: 8. RocketMQ delivers workflow.process.completed.v1 (srm_event_inbox idempotent)
    SRM->>SRM: 9. Approved → promote supplier to APPROVED for quoting and POs
```

> [!CAUTION]
> **Never Mix Portal Identity with Internal Ownership**: A Supplier Portal user ID may **only** be stored in `srm_supplier_portal_user` and must **never** be written into `srm_supplier.owner_user_id / owner_unit_id`. Newly enrolled portal suppliers start with `NULL` internal owners until an internal procurement admin claims or assigns them, preventing external vendors from ever crossing into internal organizational data scopes.

---

## 2. L4 Business Architecture: Six Business Aggregates & Lifecycle Rules

| Business Aggregate | Core Responsibilities | Key Business Rules |
|---|---|---|
| **Supplier Master** | Onboarding, classification/tiering, suspension/resume, blacklisting/restore, elimination, and owner transfer | Normalized `credit_code` is unique per tenant; at most 1 active primary contact and 1 default bank account |
| **Performance Evaluation** | Evaluation templates, scoring dimensions, periodic evaluations, and line-item scores | Evaluation `owner` inherits from the supplier and updates atomically upon supplier reassignment without altering historical scores |
| **Dynamic Risk** | Risk indicator types, scoring rules, threshold configs, indicator entries, and composite risk assessments | Risk config tables are tenant-shared resources governed by functional permissions rather than internal owner filters |
| **Invites & Portal** | One-time invite tokens, enrollment Saga ledger, portal user bindings | Default `USER` role may only enroll; portal profile and evaluation endpoints require both the `SUPPLIER` role and an active `srm_supplier_portal_user` binding |
| **Collaborative Quoting** | Receives RFQ invitations from `omni-procurement` and captures portal quote snapshots & lines | Quote requests keep permanent audit records; monetary fields travel strictly as decimal strings |
| **Idempotent Inbox** | Consumes Workflow completion callbacks and procurement coordination events | `srm_event_inbox` deduplicates via event unique keys |

---

## 3. L5 Application Architecture: Cross-Service Topology & Zero-Flowable Principle

```mermaid
flowchart TB
    UI["omni-frontend<br/>Internal SRM Menus + /supplier-portal"] --> GW["omni-gateway :8102"]
    GW -->|"/api/srm/**"| SRM["omni-srm :8105<br/>Mgmt 19905 · Executor 9905"]
    SRM -->|"OpenFeign + X-Internal-Token"| Auth["omni-auth :8100<br/>SUPPLIER Role Grant / DataScope"]
    SRM -->|"Internal start supplier-onboarding"| WF["omni-workflow :8103"]
    PROC["omni-procurement :8106"] <-->|"Supplier Validation / RFQ Quote Sync"| SRM
    ASSET["omni-asset :8107"] -->|"Query APPROVED Supplier Candidates"| SRM
    SRM --> DB[("omni_srm MySQL")]
    WF -->|"workflow.process.completed.v1"| MQ["RocketMQ"] --> SRM
```

- `omni-srm` strictly forbids `omni-common-workflow`; approval runtime lives entirely in `omni-workflow`.
- Integration with `omni-procurement` and `omni-asset` relies on controlled internal HTTP APIs plus Outbox/Inbox events — never cross-database foreign keys.

---

## 4. L6 Data Architecture: 18 Core Tables ER Model & Database Guards

```mermaid
erDiagram
    srm_supplier ||--o{ srm_supplier_contact : "contacts"
    srm_supplier ||--o{ srm_supplier_qualification : "qualifications"
    srm_supplier ||--o{ srm_supplier_bank_account : "bank_accounts"
    srm_supplier ||--o{ srm_evaluation : "evaluated_by"
    srm_supplier ||--o{ srm_risk_indicator : "tracks_indicators"
    srm_supplier ||--o{ srm_risk_assessment : "assesses_risk"
    srm_supplier ||--o{ srm_supplier_enrollment : "enrolled_via"
    srm_supplier ||--o{ srm_supplier_portal_user : "bound_portal_user"
    srm_supplier ||--o{ srm_quotation : "submits_quotes"
    srm_evaluation_template ||--o{ srm_evaluation_dimension : "dimensions"
    srm_evaluation_template ||--o{ srm_evaluation : "uses_template"
    srm_evaluation ||--o{ srm_evaluation_item : "scores"
    srm_quotation ||--o{ srm_quotation_line : "quote_lines"

    srm_supplier {
        bigint id PK
        bigint tenant_id
        varchar supplier_no UK
        varchar credit_code UK "normalized_unique_in_tenant"
        varchar status "DRAFT/PENDING/APPROVED/SUSPENDED/BLACKLISTED/ELIMINATED"
        bigint owner_user_id "internal_only_nullable_for_portal"
        bigint owner_unit_id
        int version
    }
    srm_supplier_invite {
        bigint id PK
        bigint tenant_id
        varchar token_sha256 UK "never_store_raw_token"
        int used_count
        int max_uses
        int version "atomic_usage_increment"
    }
    srm_supplier_portal_user {
        bigint id PK
        bigint tenant_id UK
        bigint user_id UK
        bigint supplier_id FK
        tinyint status
    }
```

### Precision Database Guards
1. **Single Primary Contact & Default Bank Account**: Generated-column unique indexes (`tenant_id + primary_supplier_guard`) enforce at most one primary contact and one default bank account per supplier directly in MySQL, avoiding fragile in-memory locks.
2. **Zero Plaintext Invite Tokens**: Raw `inviteToken` values are returned once at creation and stored solely as `SHA-256` digests; redemption uses a version-checked conditional update to atomically increment `used_count`.
3. **Single Active Enrollment Guard**: `srm_supplier_enrollment` enforces idempotency via `(tenant_id, request_id)` while `active_user_guard` blocks one user from submitting concurrent open enrollments.

---

## 5. L7 Technical Architecture: Child-Table DataScope Inheritance & Nested Context Recovery

### 5.1 Why Must Child Tables Never Blindly Add `owner_user_id`?

SRM has only **two authorization roots** carrying `owner_user_id / owner_unit_id`: `srm_supplier` and `srm_evaluation`. Contacts, qualifications, bank accounts, risk indicators, and quotation headers inherit visibility via `EXISTS (SELECT 1 FROM srm_supplier ...)`, evaluation items inherit through `srm_evaluation`, and quotation lines inherit two hops via `srm_quotation -> srm_supplier`.

This eliminates massive write amplification and consistency bugs where transferring one supplier owner would otherwise have to cascade-update eight child tables.

### 5.2 Interceptor Chain & Nested Scope Restoration

- **Fixed Interceptor Order**: `TenantLine (srm_* only) -> DataPermission -> OptimisticLock -> Pagination`, with `sys_mq_message` explicitly excluded.
- **Safe Nested Context Restoration**: Whenever internal logic temporarily enters a portal or scoped execution block, `SrmPermissionScopeExecutor` and `SrmPortalScope` restore the previous scope inside `finally`, while the outermost filter/aspect performs final `clear()` — guaranteeing zero ThreadLocal residue across pooled threads.

---

## Further Reading

- [SRM & Supplier Portal Illustrated Tutorial](./usage-srm.en.md)
- [Procurement P2P Architecture & Approval Boundaries](./erp-procurement-p2p-boundaries.en.md)
- [Approval Workflow Four-Layer Architecture & Data Model](./workflow-architecture-and-data.en.md)
- [SRM Engineering Truth Document (Chinese source)](../srm.md)
