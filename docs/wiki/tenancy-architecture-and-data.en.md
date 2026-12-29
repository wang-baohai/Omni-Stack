# 7. Multi-Tenancy & Data Isolation Four-Layer Architecture and 17-Database Isolation Matrix

The previous six articles walked from the intuitive "shared office building and keycard access" analogy down to MyBatis-Plus interceptor internals, signed gateway assertions, row-level data scope, and background async context propagation. As the capstone architectural reference for the **Multi-Tenancy & Data Isolation series (WIKI-06)**, this article consolidates the platform across **L4 Business Architecture -> L5 Application Architecture -> L6 Data Architecture -> L7 Technical Architecture**, and provides the authoritative isolation matrix for all **18 resident services / 17 business databases** alongside the new-tenant provisioning orchestration.

---

## 1. L2 End-to-End Business Flow: From New-Tenant Provisioning to First Isolated Write

Many teams mistakenly reduce "multi-tenancy" to "adding a `tenant_id` column to tables." In real SaaS and enterprise-group deployments, onboarding a new enterprise from registration to its first persisted business document must traverse five closed-loop stages: **Provisioning Orchestration -> Tenant Login -> Signed Gateway Assertion -> Automatic Interceptor Injection -> Explicit Cross-Service Event Propagation**:

```mermaid
sequenceDiagram
    autonumber
    actor Admin as Platform Super Admin
    participant Auth as omni-auth (8100)
    participant Outbox as sys_mq_message / RocketMQ
    participant Domain as Subscribing Modules (Base/Workflow/CRM/SRM/Procurement)
    participant GW as omni-gateway (8102)
    participant Biz as Business Domain Services (8104-8117)

    Admin->>Auth: POST create new tenant (specifying template tenant)
    Auth->>Auth: Mark PROVISIONING, clone roles, sys_permission, and default admin
    Auth->>Outbox: Write tenant.provision-requested.v1 in same local transaction
    Outbox-->>Domain: Deliver initialization event asynchronously
    Domain->>Domain: Idempotently initialize default config and routes, record receipt
    Domain->>Outbox: Publish tenant.provision-result.v1
    Auth->>Auth: Verify all required receipts (sys_tenant_provision_receipt) → mark ACTIVE
    Note over Auth: Login attempts for non-ACTIVE (PROVISIONING/FAILED) tenants return HTTP 409
    Admin->>GW: Tenant admin signs in to obtain JWT containing tenant_id
    GW->>GW: Verify JWT & blacklist, strip client-supplied headers, sign X-Gateway-Assertion
    GW->>Biz: Forward X-Tenant-Id + X-Gateway-Assertion
    Biz->>Biz: GatewayPreAuthenticationFilter → ServiceIdentityFilter → TenantLine + DataPermission
    Biz-->>GW: Return only rows within current tenant & row-level scope, clear ThreadLocal in finally
```

> [!IMPORTANT]
> **Opening-Balance Boundary for the 7 ERP Business Modules**: Per `scaffold/catalog/modules.yaml`, `auth / base / workflow / crm / srm / procurement` complete asynchronous initialization automatically via `tenant.provision-requested.v1`, whereas `master / inventory / finance / sales / manufacturing / project / hr` explicitly declare `none` (no automatic business seed injection). Once a new tenant reaches `ACTIVE`, the tenant administrator must establish its operational baseline in the formal onboarding order: Legal Entities (Master Data) -> Chart of Accounts / Ledgers -> Warehouses / Materials -> Approval Routes.

---

## 2. L4 Business Architecture: Four Tenant & Data-Permission Defense Lines

Multi-tenant isolation is not a single toggle — it is four progressively narrower business defense lines:

| Defense Layer | Business Semantics | Enforced By | Typical Failure Risk |
|---|---|---|---|
| **Layer 1: Tenant Provisioning Gate** | Only tenants with `provisioning_status = 'ACTIVE'` may log in and obtain tokens | Login/token issuance check against provisioning state | Half-initialized tenants writing corrupted business data prematurely |
| **Layer 2: Enterprise Boundary Isolation (Tenant)** | Company A and Company B must never see each other's data | `TenantLineInnerInterceptor` or explicit `WHERE tenant_id = ?` | Missing tenant context falling back to a default ID, or omitted `tenant_id` causing cross-tenant leaks |
| **Layer 3: Org & Personal Row Scope (DataScope)** | Controls visible rows inside a tenant via `SELF / DEPT / DEPT_AND_BELOW / CUSTOM / TENANT / ALL` | `ServiceDataScopeAspect` + domain `DataPermissionHandler` | Sales reps seeing key accounts from other departments, or wide role scopes bleeding across permissions |
| **Layer 4: Ownership & Segregation of Duties (Ownership & SoD)** | Personal todos, "my assets", personal jobs, and requester recusal rules | `verifyOwnership()` / `current_user_id` / SoD requester exclusion | Same-department peers editing another user's drafts or self-approving their own submissions |

---

## 3. L5 Application Architecture: Cross-Service Tenant Context Propagation Topology

Different entry channels (browser requests, internal Feign calls, MQ consumers, and XXL-JOB executors) establish tenant context through distinct component chains that must never be conflated:

```mermaid
flowchart TB
    subgraph Entry["Four Entry Channels"]
        E1["Browser / SPA Request<br/>Bearer JWT"]
        E2["Internal Microservice Call<br/>X-Internal-Token + X-Tenant-Id"]
        E3["RocketMQ Consumer<br/>Explicit tenantId in Event Payload"]
        E4["XXL-JOB Executor<br/>UserJobMessage.tenantId / Cross-Tenant Scan"]
    end

    subgraph GW["Gateway Anti-Tampering Layer (omni-gateway)"]
        G1["AuthFilter (order=-100)<br/>Strip external headers + Verify JWT + Sign HMAC assertion"]
        G2["TenantHeaderValidationFilter (order=100)<br/>Block /api/** missing X-Tenant-Id -> HTTP 400"]
    end

    subgraph Svc["Domain Service Security & Persistence Chain (omni-common-service)"]
        S1["GatewayPreAuthenticationFilter<br/>Verify X-Gateway-Assertion (+/-300s)"]
        S2["ServiceIdentityFilter<br/>Bind ServiceIdentityContext (clear in finally)"]
        S3["@ServiceDataScope Aspect<br/>Resolve effective scope from omni-auth by permissionCode"]
        S4["MyBatis-Plus Interceptor Chain<br/>TenantLine -> DataPermission -> OptimisticLock -> Pagination"]
    end

    E1 --> G1 --> G2 --> S1 --> S2 --> S3 --> S4
    E2 --> S2
    E3 -->|"Pass explicitly or establish event tenant context"| S4
    E4 -->|"System job cross-tenant scan / User job ownership check"| S4
```

### Key Architectural Differences Across Services

1. **14 Domain Services Integrating `omni-common-service`**: Uniformly run `GatewayPreAuthenticationFilter` -> `ServiceIdentityFilter` -> `ServicePersistenceAutoConfiguration`, failing closed whenever a valid `ServiceIdentityContext` is absent.
2. **`omni-auth` (8100)**: Does not attach the generic `TenantLine` plugin; login and core queries enforce explicit `WHERE tenant_id = #{tenantId}` SQL predicates and maintain a dedicated `DataPermissionHandler` plus the `sys_tenant_provision_receipt` orchestration table.
3. **`omni-base` (8101)**: Dictionaries, operation logs, MQ queries, and personal jobs filter by explicit `tenantId` parameters or request headers; `MyJobController` enforces per-row `verifyOwnership()` (`createBy == currentUser`) instead of `@PreAuthorize`.
4. **`omni-workflow` (8103)**: Configures an independent `Tenant -> Optimistic -> Pagination` chain intercepting `wf_*` tables only; Flowable's native `ACT_*` tables use the engine's built-in tenant column, and raw JDBC `SELECT ... FOR UPDATE` publish locks enforce tenant validation at the service layer.
5. **`omni-gateway` (8102)**: Built on WebFlux + `omni-common-redis-reactive` with no business database connection; handles JWT verification, reactive blacklist checks, stripping forged client headers, and signing HMAC assertions.

---

## 4. L6 Data Architecture: Full-Stack 18-Service / 17-Database Isolation Matrix & ER Model

### 4.1 Authoritative Tenant & DataScope Matrix Across All 18 Resident Services

The table below reflects the actual repository configurations (`application.yml`, `TenantTablePolicy`, and each domain's `DataPermissionHandler`):

| Service | Database | `TenantLine` Status & Prefix | Explicitly Excluded Tables (No `TenantLine`) | `data-scope` & Row-Level Filter Mapping |
|---|---|---|---|---|
| `omni-auth` | `omni_auth` | Explicit SQL `tenant_id` (no global plugin) | `sys_tenant`, `oauth2_registered_client` (global catalog) | Dedicated handler; online-user queries cross-check Redis + DB for tenant and org scope |
| `omni-base` | `omni_base` | Explicit `tenantId` param/header filter | `sys_user_job_type` (shared type catalog), `sys_mq_message` | Per-row `verifyOwnership()` for personal jobs; strict tenant filtering for logs and MQ |
| `omni-gateway` | None | JWT + `TenantHeaderValidationFilter` only | — | Stateless; strips client identity headers and signs `X-Gateway-Assertion` |
| `omni-workflow` | `omni_workflow` | Standalone interceptor, `wf_*` only | `ACT_*` (Flowable engine tables), `sys_mq_message` | Exact filtering by tenant + starter / current assignee |
| `omni-crm` | `omni_crm` | `enabled=true`, `crm_*` only | `sys_mq_message` | `enabled=true`; `owner_user_id` / `owner_unit_id` |
| `omni-srm` | `omni_srm` | `enabled=true`, `srm_*` only | `sys_mq_message` | `enabled=true`; `owner_*` on supplier/evaluation roots, inherited by child tables; portal never writes internal owner columns |
| `omni-procurement` | `omni_procurement` | `enabled=true`, `proc_*` only | `sys_mq_message` | `enabled=true`; `requester_*` on requisitions, `owner_*` on RFQ/PO/GR, inherited by line items; materials/categories are tenant-shared |
| `omni-asset` | `omni_asset` | `enabled=true`, `ast_*` only | `sys_mq_message` | `enabled=true`; `owner_*` for management views; fixed `current_user_id` for My Assets; transfer/disposal/stocktake inherit through `ast_asset` |
| `omni-master` | `omni_master` | `enabled=true`, `md_*` only | `sys_mq_message` | `enabled=true`; `MasterDataPermissionHandler` filters partner legal-entity views and change requests by authorized legal entities and row scope |
| `omni-inventory` | `omni_inventory` | `enabled=true`, `inv_*` only | `sys_mq_message` | `enabled=false`; governed by functional permissions, warehouse/legal-entity boundaries, and document state machines |
| `omni-finance` | `omni_finance` | `enabled=true`, `fin_*` only | `sys_mq_message` | `enabled=true`; `FinanceDataPermissionHandler` intercepts 6 credit-control and settlement tables by authorized legal entities (including shared pool `*`) |
| `omni-sales` | `omni_sales` | `enabled=true`, `sales_*` only | `sys_mq_message` | `enabled=false`; governed by functional permissions, legal-entity boundaries, and the four sales defense gates |
| `omni-manufacturing` | `omni_manufacturing` | `enabled=true`, `manufacturing_*` only | `sys_mq_message` | `enabled=false`; governed by functional permissions, plant/legal entity, and work-order states |
| `omni-project` | `omni_project` | `enabled=true`, `prj_*` only | `sys_mq_message` | `enabled=true`; filters visible projects/tasks via project membership; cross-service profitability uses HMAC-signed `ProjectProfitDelegation` |
| `omni-hr` | `omni_hr` | `enabled=true`, `hr_*` only | `sys_mq_message` | `enabled=true`; `@HrAnyDataScope` multi-permission union; 3 payroll tables restricted to `ALL/TENANT`; non-HR roles narrowed to self and direct reports |
| `omni-flight` | `omni_flight` | `enabled=true`, `flt_*` only | `sys_mq_message` | `enabled=false`; flights, airports, and aircraft types form a tenant-wide shared airline capacity base controlled by functional permissions |
| `omni-pricing` | `omni_pricing` | `enabled=true`, `prc_*` only | `sys_mq_message` | `enabled=false`; rate guides, agreements, quotas, and AWB ranges governed by functional permissions + agent-code boundaries |
| `omni-booking` | `omni_booking` | `enabled=true`, `bkg_*` only | `sys_mq_message` | `enabled=true`; supports internal staff org/owner scopes plus mandatory `agent_code` isolation for the freight-forwarder portal |

### 4.2 Core Data Model for Tenants, Org Tree & Row-Level Data Scope (ER)

```mermaid
erDiagram
    sys_tenant ||--o{ sys_tenant_provision_receipt : "tracks_init_by"
    sys_tenant ||--o{ sys_org_unit : "owns_org_tree"
    sys_tenant ||--o{ sys_user : "owns_accounts"
    sys_tenant ||--o{ sys_role : "defines_roles"
    sys_tenant ||--o{ sys_permission : "clones_perm_tree"
    sys_user ||--o{ sys_user_role : "assigned"
    sys_role ||--o{ sys_user_role : "granted_to"
    sys_role ||--o{ sys_role_permission : "grants"
    sys_role ||--o{ sys_role_data_scope_unit : "custom_scope_units"
    sys_user ||--o{ sys_user_role_scope : "workflow_org_binding"

    sys_tenant {
        bigint id PK
        varchar tenant_code UK
        varchar provisioning_status "PROVISIONING/ACTIVE/FAILED"
    }
    sys_tenant_provision_receipt {
        bigint id PK
        bigint tenant_id FK
        varchar module_code
        varchar status "SUCCESS/FAILED"
    }
    sys_org_unit {
        bigint id PK
        bigint tenant_id FK
        bigint parent_id
        varchar org_path "hierarchy_prefix"
        tinyint status
    }
    sys_role {
        bigint id PK
        bigint tenant_id FK
        varchar role_code
        varchar data_scope "SELF/DEPT/DEPT_AND_BELOW/CUSTOM/TENANT/ALL"
    }
    sys_role_data_scope_unit {
        bigint role_id FK
        bigint unit_id FK
    }
```

### 4.3 Multi-Tenant Cache Keys & Non-Database Isolation Contracts

| Medium & Scenario | Key / Isolation Contract | Eviction & Source-Verification Rules |
|---|---|---|
| Dictionary option cache | `dict:type:{tenantId}:{typeCode}` | Immediately evicted by `tenantId + typeCode` on dictionary mutations; frontend `useDictOptions` also keys by tenant |
| XSS toggle & rules | `xss:enabled:{tenantId}`, `xss:rules:{tenantId}` | `XssConfigServiceImpl` write methods must actively delete both keys — never rely on TTL expiration |
| JWT token blacklist | Keyed by `jti` (globally unique token ID) | Written immediately on logout or force-kick, with TTL aligned to the token's remaining lifetime |
| Online user sessions | `online:{userId}` (value `username\|jti`) | Queries and force-kicks must cross-check the user table for tenant ownership and org scope |
| Transactional Outbox | Explicit `sys_mq_message.tenant_id` column | `ReliableMessageRelay.send(binding, payload, tenantId)` requires explicit `tenantId`; relay scans across all tenants while admin queries strictly filter by `tenantId` |

---

## 5. L7 Technical Architecture: Interceptor Ordering, Thread Cleanup & Pitfall Guardrails

### 5.1 Mandatory MyBatis-Plus Interceptor Registration Order

In every Servlet service with data permissions enabled, `MybatisPlusInterceptor` must register its inner interceptors in this exact order:

```text
1. TenantLineInnerInterceptor       (append tenant_id = ? first)
2. DataPermissionInterceptor        (append owner_user_id / owner_unit_id / legal-entity predicates next)
3. OptimisticLockerInnerInterceptor (verify version on writes)
4. PaginationInnerInterceptor       (compute COUNT and rewrite LIMIT last)
```

If `PaginationInnerInterceptor` is registered ahead of `DataPermissionInterceptor`, the pagination `COUNT(*)` query omits row-level predicates — causing the UI to display "500 total records" when only 3 rows appear on the page, and even leaking tenant-wide record totals.

### 5.2 ThreadLocal Leak & Thread-Reuse Contamination Protection

Servlet containers (Tomcat/Undertow) and async thread pools reuse worker threads. All context holders below strictly follow the `try { set(); proceed(); } finally { clear(); }` pattern:
- `ServiceIdentityContext` (trusted current user and tenant)
- `ServiceDataScopeContext` (resolved `InternalDataScopeDTO` for the active method)
- `TenantInfoHolder` (`omni-workflow` tenant context)

### 5.3 Four Hard Code Guardrails for Cross-Tenant & Child-Table Inheritance

1. **Never append `owner_user_id` to child tables that lack owner columns**: Child tables such as `srm_supplier_contact`, `proc_po_line`, and `ast_transfer_item` must inherit visibility via `EXISTS (SELECT 1 FROM parent ...)` or aggregate-root queries — never blindly add redundant owner columns.
2. **Never let `TenantLine` intercept `sys_mq_message`**: The background `mqRelayHandler` runs without a browser tenant context; intercepting `sys_mq_message` would leave outbound messages for tenants 2, 3, and 4 stuck in `PENDING` forever.
3. **Never implicitly read ThreadLocal tenant state inside async or scheduled tasks**: Every MQ payload and `UserJobMessage` must explicitly serialize `tenantId`, and consumers/executors must validate `tenantId > 0` before writing data.
4. **Never trust a client-supplied `X-Tenant-Id` directly**: Any attempt to bypass the gateway and hit a downstream service directly is rejected (401/403) by `GatewayPreAuthenticationFilter` HMAC assertion verification.

---

## Further Reading

- [Multi-Tenancy Fundamentals & Isolation](./tenancy-principles.en.md)
- [Row-Level Data Scope Control](./tenancy-permissions.en.md)
- [Cache, MQ & Scheduled-Job Tenancy](./tenancy-background.en.md)
- [Unified Auth & Console Four-Layer Architecture](./auth-console-architecture-and-data.en.md)
