# Master Data Service (`omni-master`) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | `omni-master` / HTTP `8108` (internal governance `19908`) |
| Java Package / API Prefix | `com.omni.master` / `/api/master` |
| Database / Tenant Table Prefix | `omni_master` / `md_` (`sys_mq_message` is exempt from tenant interception) |
| Workbench Business Domain | `platform-gov` (Platform & Governance) |
| Required Dependencies | `platform`, `auth`, `base` |
| MQ Capabilities | Consumer group `omni-master-sync-group`, subscribing to `crm-domain-event`, `srm-domain-event`, `procurement-domain-event` |
| Audit & Security | Write endpoints declare `@PreAuthorize` + `@OperLog`; integrates `XssConfigProvider` SPI; JWT tenant isolation |

## 2. Core Domain Model and Data Tables

- `md_legal_entity`: Legal entity master data (including functional currency and active/inactive status); pilot legal entity is `LE-PILOT-01`.
- `md_sku` & `md_unit_conversion`: Cross-module standard SKU and unit-of-measure conversions; `base_unit`, `from_unit`, and `to_unit` are governed by dictionary `proc_material_unit`, `category_code` is governed by dictionary `md_sku_category`, and server-side `MasterRequests` enforces uppercase code regex validation.
- `md_partner` & `md_partner_role`: Unified business partner master data supporting a single entity holding both `CUSTOMER` and `SUPPLIER` roles simultaneously.
- `md_source_mapping` & `md_match_review`: Hub-and-Spoke source mapping table (recording authoritative bindings from CRM customers, SRM suppliers, and procurement materials to `md_partner` / `md_sku`) and manual conflict review queue (tax ID or code conflicts automatically route to `PENDING` and never silently overwrite existing master data).
- `md_sync_inbox`: RocketMQ consumption idempotency inbox with unique index `(tenant_id, event_id)` to prevent duplicate delivery.

## 3. Permissions and Frontend Entry Points

- Permission root: `master` (menus: `master:overview`, `master:legal-entity`, `master:sku`, `master:partner`, `master:source-mapping`).
- Key write endpoint: `POST /api/master/source-mappings/import` is integrated into the frontend source mapping page (supporting batch/single backfill creation and URL query parameter pre-filling).

## 4. Key Engineering Constraints and Related Documents

- Strictly forbidden to tear down `crm_customer`, `srm_supplier`, or `proc_material` for cross-database forced merging; maintain authoritative mappings uniformly via RocketMQ event-driven sync + `md_sync_inbox` idempotent convergence.
- When consuming MQ messages, `ServiceIdentityContext` must be explicitly set and cleared via `clear()` in a `finally` block.
- For detailed governance boundaries, see [Master Data Governance Specification](design/mdm-governance.md); for general development constraints, see [Backend Patterns](backend-patterns.en.md) and [System Architecture](architecture.en.md).
