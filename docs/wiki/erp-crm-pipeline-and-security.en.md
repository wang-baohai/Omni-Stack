# CRM Sales Pipeline, Six-Layer Security Defense & Four-Layer Architecture

In an enterprise digital landscape, CRM (Customer Relationship Management) sits at the very front of the Lead-to-Cash / Order-to-Cash (L2C / O2C) funnel. If sales leads, customer profiles, and opportunity values lack ownership boundaries, permission isolation, and stage auditability during presales, downstream sales orders (`omni-sales`), credit control (`omni-finance`), and cargo agent tiering (`omni-booking`) lose their trustworthy source of truth.

As the architectural deep dive for the customer-relationship domain in the **ERP series (WIKI-14)**, this article unpacks `omni-crm` (8104) across **L1 Concepts & Boundaries -> L2 Business Flow -> L3 Design Rationale -> L4 Business Architecture -> L5 Application Architecture -> L6 Data Architecture -> L7 Technical Architecture**, including its six-layer defense-in-depth security pipeline.

---

## 1. L1–L3 Positioning, End-to-End Business Flow & Design Boundaries

### 1.1 Why Does CRM Cover Only "Presales Through Won Deal" — Not Orders or Invoicing?

Omni-Stack intentionally decouples the **presales funnel (CRM)** from **fulfillment & settlement (Sales / Finance)**:
- **`omni-crm` (8104) owns**: Lead capture & deduplication -> follow-up activities -> lead conversion -> Customer/Contact 360 records -> opportunity stage progression -> Won/Lost closing, plus agent-rating support for air cargo booking.
- **Explicitly outside CRM**: Sales orders, outbound shipping, three-way matching, invoicing, and cash application (owned by `omni-sales` and `omni-finance`).

This boundary prevents half an ERP order system from growing inside CRM tables and keeps the sales pipeline nimble.

### 1.2 End-to-End Business Flow: Atomic Lead-to-Opportunity Loop

```mermaid
flowchart LR
    L["1. Lead Capture (crm_lead)<br/>Check tenant_config dedup policy"] --> A["2. Sales Follow-Up (crm_activity)<br/>Polymorphic link to Lead/Customer/Opp"]
    A --> C["3. Lead Conversion (crm_lead_conversion)<br/>Single-tx idempotent Customer + Contact + optional Opp"]
    C --> Cust["4. Customer 360 Profile<br/>crm_customer + crm_contact"]
    C --> Opp["5. Opportunity Progression (crm_opportunity)<br/>Advance via crm_pipeline_stage"]
    Opp --> Hist["6. Immutable Stage History<br/>crm_opportunity_stage_history"]
    Opp --> Result["7. Won / Lost Closure<br/>(Converge to Master Partner & Sales)"]
```

---

## 2. L4 Business Architecture: Core Aggregates & Permission Responsibilities

| Business Aggregate | Core Capabilities | Target Roles & Access Control |
|---|---|---|
| **Lead Management** | Lead capture, duplicate detection (`leadDuplicatePolicy`), pool/owner transfers, one-time idempotent conversion | Marketing / Telesales / SDR; row-scoped by `owner_user_id / owner_unit_id` |
| **Customer & Contact** | Customer records, multi-contact management, Customer 360 aggregate view, cargo agent rating coordination | Sales Reps / Key Account Managers; standard PUT endpoints forbid direct `owner` edits |
| **Opportunity & Pipeline** | Multi-pipeline configuration, stage probabilities & revenue forecast, stage transitions and Won/Lost audit | Sales Managers / Directors; pipeline and stage configs are tenant-shared |
| **Follow-Up Activities** | Planned calls, visits, and emails with completion/cancellation, polymorphically attached via `root_type + root_id` | Pre-write guard verifies the target root exists, shares the tenant, and is accessible to the caller |
| **Ownership Audit** | Every owner transfer is recorded in immutable `crm_owner_change_log` | Prevents handover disputes during staff transitions or account conflicts |

---

## 3. L5 Application Architecture: Standalone Service Boundary & Zero Engine Intrusion

```mermaid
flowchart LR
    UI["omni-frontend<br/>views/crm/**"] --> GW["omni-gateway :8102<br/>JWT Verify + X-Gateway-Assertion"]
    GW -->|"/api/crm/** (No StripPrefix)"| CRM["omni-crm :8104<br/>Mgmt 19904 · Executor 9904"]
    CRM -->|"OpenFeign + X-Internal-Token"| Auth["omni-auth :8100<br/>Users / Org / DataScope / XSS Config"]
    CRM --> DB[("omni_crm MySQL")]
    CRM --> Redis[("Redis DB 0<br/>Shared Auth XSS Cache Keys")]
    CRM --> Outbox["sys_mq_message<br/>(Delivered by mqRelayHandler)"] --> MQ["RocketMQ"]
    MQ --> Base["omni-base :8101<br/>@OperLog Operation Log Aggregation"]
```

- **No `omni-common-workflow` Dependency**: Never embed the Flowable engine inside CRM; CRM focuses strictly on presales pipeline state transitions.
- **No Cross-DB Reads Against `omni_auth`**: Stores only numeric `userId / unitId` keys; display names and org scopes are resolved exclusively via controlled internal OpenFeign APIs.

---

## 4. L6 Data Architecture: 10 Core Tables ER Model & Field Standards

```mermaid
erDiagram
    crm_pipeline ||--o{ crm_pipeline_stage : "defines_stages"
    crm_lead ||--o| crm_lead_conversion : "converted_once_into"
    crm_lead_conversion }o--|| crm_customer : "creates_or_links"
    crm_lead_conversion }o--|| crm_contact : "creates_or_links"
    crm_lead_conversion }o--o| crm_opportunity : "optionally_creates"
    crm_customer ||--o{ crm_contact : "has_contacts"
    crm_customer ||--o{ crm_opportunity : "owns_opportunities"
    crm_opportunity ||--o{ crm_opportunity_stage_history : "logs_stage_changes"
    crm_customer ||--o{ crm_owner_change_log : "audits_owner_transfer"

    crm_lead {
        bigint id PK
        bigint tenant_id
        varchar lead_no UK
        bigint owner_user_id
        bigint owner_unit_id
        int version
        tinyint deleted
    }
    crm_customer {
        bigint id PK
        bigint tenant_id
        varchar customer_no UK
        bigint owner_user_id
        bigint owner_unit_id
        int version
    }
    crm_opportunity {
        bigint id PK
        bigint tenant_id
        varchar opportunity_no UK
        bigint customer_id FK
        bigint stage_id FK
        decimal amount "DECIMAL(18,2)"
        varchar currency_code "ISO 4217"
        bigint owner_user_id
        bigint owner_unit_id
        int version
    }
    crm_activity {
        bigint id PK
        bigint tenant_id
        varchar root_type "LEAD/CUSTOMER/OPPORTUNITY"
        bigint root_id
        bigint owner_user_id
    }
```

### Hard Field & Numbering Constraints
- **Code Generation**: `lead_no`, `customer_no`, and `opportunity_no` derive from database auto-increment / Snowflake IDs and are unique per tenant — never use `SELECT MAX(id) + 1`.
- **Money & Timestamps**: Monetary columns use `DECIMAL(18,2)` / `BigDecimal` with ISO 4217 3-letter currency codes; timestamps standardize on `yyyy-MM-dd HH:mm:ss`.
- **No Stealth State Edits via Generic PUT**: Standard update endpoints ignore or reject direct mutations to `owner_user_id`, `status`, or `stage_id`; callers must use dedicated transfer, conversion, and stage-advance command endpoints.

---

## 5. L7 Technical Architecture: Six-Layer Security Defense & Fail-Closed Discipline

CRM serves as the reference implementation for multi-tenancy plus row-level DataScope. Every request passes through six non-bypassable security gates:

```text
1. Gateway RS256 JWT verification + external header stripping + X-Gateway-Assertion signing
2. omni-common-service: GatewayPreAuthenticationFilter + ServiceIdentityFilter
3. Controller: @PreAuthorize("crm:xxx:action") functional permission check
4. Aspect: @ServiceDataScope(permissionCode) queries Auth in real time for the effective scope
5. MyBatis-Plus chain: TenantLine (crm_* only) -> DataPermission (owner_*) -> OptimisticLock -> Pagination
6. Service write guard: CrmRecordAccessGuard explicitly validates row write ownership + optimistic lock version
```

### Fail-Closed Invariants (Never Degrade to Open Access)
- Missing valid tenant context -> immediate `401`.
- Missing resolved DataScope -> SQL automatically injects `1 = 0` (`id = -1`, zero rows visible).
- `omni-auth` unavailable -> immediate `503`; **never fall back to an unfiltered full-table scan**.
- External endpoints must never call bare `selectById / updateById / deleteById`, while `sys_mq_message` is explicitly excluded from both interceptors so the Outbox relay scans all tenants cleanly.

---

## Further Reading

- [CRM Sales Pipeline Illustrated Tutorial](./usage-crm.en.md)
- [Multi-Tenancy & Data Isolation Four-Layer Architecture](./tenancy-architecture-and-data.en.md)
- [ERP Panorama & Seven-Service Ops-Finance Loop](./erp-architecture-panorama.en.md)
- [CRM Engineering Truth Document (Chinese source)](../crm.md)
