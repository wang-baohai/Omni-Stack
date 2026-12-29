# Master Data Service (omni-master) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | omni-master / HTTP 8108 (internal governance 19908) |
| Java Package / API Prefix | com.omni.master / /api/master |
| Database / Tenant Table Prefix | omni_master / md_ (sys_mq_message is exempt from tenant interception) |
| Workbench Business Domain | platform-gov (Platform & Governance) |
| Required Dependencies | platform, auth, base |
| MQ Capabilities | Three independent consumer groups: omni-master-crm-sync-group (crm-domain-event), omni-master-srm-sync-group (srm-domain-event), and omni-master-proc-sync-group (procurement-domain-event), plus omni-master-workflow-group (workflow-domain-event); produces to master-domain-event and operlog-topic |
| Audit & Security | Write endpoints declare @PreAuthorize + @OperLog; enables @ServiceDataScope row and legal-entity data permissions; integrates XssConfigProvider SPI; PII masking governed by master:pii:view; JWT tenant isolation |

## 2. Core Domain Model and Data Tables

- md_legal_entity: Legal entity master data (including functional currency and active/inactive status); pilot legal entity is LE-PILOT-01.
- md_sku & md_unit_conversion: Cross-module standard SKU and unit-of-measure conversions; base_unit, from_unit, and to_unit are governed by dictionary proc_material_unit, category_code is governed by dictionary md_sku_category, and server-side MasterRequests enforces uppercase code regex validation.
- md_partner & md_partner_role: Unified business partner master data supporting a single entity holding both CUSTOMER and SUPPLIER roles simultaneously.
- md_source_mapping & md_match_review: Hub-and-Spoke source mapping table (recording authoritative bindings from CRM customers, SRM suppliers, and procurement materials to md_partner / md_sku) and manual conflict review queue (tax ID or code conflicts automatically route to PENDING and never silently overwrite existing master data).
- md_sync_inbox: RocketMQ consumption idempotency inbox with unique index (tenant_id, event_id) to prevent duplicate delivery.

## 3. Permissions and Frontend Entry Points

- Permission root: master (menus: master:overview, master:legal-entity, master:sku, master:partner, master:partner-review, master:partner-policy, master:partner-group, master:source-mapping).
- Key write endpoint: POST /api/master/source-mappings/import is integrated into the frontend source mapping page (supporting batch/single backfill creation and URL query parameter pre-filling).

The screenshot below shows the unified business partner management interface in the master data service, presenting multi-role customer/supplier links and legal entity governance:

![Master data unified business partner management interface](images/en-US/master-partner.png)

## 4. Key Engineering Constraints and Related Documents

- Strictly forbidden to tear down crm_customer, srm_supplier, or proc_material for cross-database forced merging; maintain authoritative mappings uniformly via RocketMQ event-driven sync + md_sync_inbox idempotent convergence.
- When consuming MQ messages or executing internal background calls, browser request identity is not inherited. Explicitly managed paths use ServiceIdentityContext / MasterSystemScope and restore or clear the context in finally; this does not establish that every MQ entry point is automatically guarded.
- For detailed governance boundaries, see [Master Data Governance Specification](design/mdm-governance.md) and [Partner MDM & Credit Control Architecture](design/partner-mdm-architecture.md); for general development constraints, see [Backend Patterns](backend-patterns.en.md) and [System Architecture](architecture.en.md).

## 5. BP-MDM-2026 Enterprise Partner, Governance, and Credit Control Extensions

- New Tables: md_partner_policy (governance policies), md_partner_change_request / md_partner_change_log (sensitive change approval and field-level diffs), md_partner_legal_entity (partner × legal entity × role bindings), md_partner_address, md_partner_tax_profile, md_partner_bank_account, md_partner_qualification, md_partner_ext_code, md_partner_group / md_partner_group_member; md_partner adds credit code, domicile type, short name, phonetic code, orthogonal tri-state columns, internal partner flag, partner category, and business segment.
- Primary APIs: /api/master/partners/{id}/legal-entities, /addresses, /tax-profiles, /bank-accounts, /qualifications, /ext-codes, /overview; `/api/master/partner-groups/**`; `/api/master/partner-policies/**`; `/api/master/partner-changes/**` (submit, list, cancel, finance supplement, and change logs); /api/master/partners/{id}/blacklist and /restore-blacklist; /enterprise-suggest, /verify, and /preflight-duplicate.
- Row-Level Data Scope and PII Masking: Enables omni.service.data-scope.enabled: true with MasterDataPermissionHandler and MasterLegalEntityScopeAspect for row and legal-entity scope on md_partner_legal_entity and md_partner_change_request. Only entries annotated with @ServiceDataScope enter this permission chain; do not infer that every partner maintenance entry point is automatically guarded. Sensitive tax IDs, phones, bank accounts, and emails are masked via MasterPiiMasker according to master:pii:view (internal service credentials receive plaintext).
- Internal Contracts: InternalMasterDataController (/api/internal/master) exposes GET /skus/{id}/summary, GET /inventory-identity, GET /inventory-opening-scope, GET /partners/{id}/summary, GET /partners/{id}/legal-entity-binding (including creditPoolMode, creditGroupId, default tax/bank snapshots), POST /partners/batch-summary, GET /partners/{id}/active-reference-count, GET /source-mappings/resolve, and GET /partner-groups/{groupId}/member-ids. InternalLegalEntityController (/api/internal/master/legal-entities) exposes GET /{id}/summary, /{id}/access, /financial-access, /access-by-code, and /authorized-codes. Sales, procurement, and finance use these contracts for admission, data scope, and credit routing. The old shorthand paths /batch-summary and /groups/{groupId}/member-ids are not actual endpoints.
- Events and Observability: Produces master-domain-event (v2 envelope: master.partner.updated.v1, master.partner.internal-synced.v1, master.partner.approved.v1, etc.); exports low-cardinality metrics omni_master_partner_sync_total{domain,action}, omni_master_partner_review_pending, and omni_master_partner_change_total{mode,result}.
