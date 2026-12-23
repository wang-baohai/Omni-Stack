# Procurement Execution Engineering Facts & Runtime Boundaries

> This document maintains the current active service boundaries, schema structure, permission matrix, core flows, cross-service integrations, and API contracts of `omni-procurement`; the Chinese version is the single source of truth. Original MVP design background and historical decisions are preserved in [Procurement Design Baseline](design/procurement-design.en.md), and daily operations and UI instructions are documented in [Procurement Management Usage Tutorial](wiki/usage-procurement.en.md).

---

## 1. Service and Persistence Boundaries

| Item | Current Value |
|---|---|
| Maven Module / Service Name | `omni-procurement` |
| Business Port / Management Port | `8106` / `19906` |
| XXL-JOB Executor | `omni-procurement` / `9906` |
| Database | `omni_procurement` (migrations `0001`–`0012`) |
| Gateway Route | `/api/procurement/**` → `lb://omni-procurement` (no `StripPrefix`) |
| Approval Runtime | Standalone `omni-workflow` (**forbidden** to add Flowable or `omni-common-workflow` to `omni-procurement`) |
| Shared Libraries | `omni-common-service`, `omni-common-core`, `omni-common`, `omni-common-mybatis`, `omni-common-redis`, `omni-common-operlog`, `omni-common-job`, `omni-common-mqlog` |

### 1.1 Multi-Tenancy and Data Permission Boundaries

- `TenantLineInnerInterceptor` **intercepts only `proc_*` tables**; system/projection tables such as `sys_mq_message` and `erp_tax_configuration_projection` follow their own rules, and Outbox is never included in tenant interception so the relay can scan across all tenants.
- **Aggregate-Level DataScope**:
  - Requisitions (`proc_requisition`) are filtered by requester / requesting unit (`requester_user_id` / `requester_unit_id`);
  - RFQs (`proc_rfq`), purchase orders (`proc_purchase_order`), goods receipts (`proc_goods_receipt`), and purchase returns (`proc_purchase_return`) are filtered by owner / owning unit (`owner_user_id` / `owner_unit_id`);
  - All detail line tables inherit visibility through their aggregate root; never append owner SQL to child tables that lack owner columns;
  - Materials (`proc_material`), material categories (`proc_material_category`), approval routes (`proc_approval_route`), and tenant configs are tenant-shared resources.

---

## 2. Data Model Evolution (Migrations `0001`–`0012`)

Beyond the MVP base tables (material, category, requisition, approval route, RFQ/invitation/quotation snapshot, PO, GR, Inbox), migrations `0004`–`0012` delivered the full enterprise procurement suite:

| Migration | Added Capabilities and Tables/Columns |
|---|---|
| `0004-direct-purchase` | Direct purchase orders (supporting four PO sources: `RFQ_AWARD` / `DIRECT` / `REPLACEMENT` / `OPENING`) |
| `0005-purchase-return` | Purchase return `proc_purchase_return` and line table, supporting return-for-refund and replacement |
| `0006-contract` | Purchase contract `proc_contract` (backend CRUD/state-transition APIs are live; dedicated frontend management page pending) |
| `0007-stock-posting` | Stock posting receipt projection `proc_stock_posting` (displayed on frontend receipt/return pages via `StockPostingResults`) |
| `0008-receipt-quality-actors` | Independent QC actor audit columns supporting receipt vs. QC separation of duties (SoD) |
| `0009-closed-order-replacement` | Automatically creates a `REPLACEMENT` draft PO (deletion forbidden) when initiating a replacement return against a closed purchase order |
| `0010-order-line-project` | End-to-end line-level `project_id` attribution and `(materialId, projectId)` line uniqueness constraint |
| `0011-order-line-tax` | Purchase order line tax snapshot and read-only finance tax configuration projection `erp_tax_configuration_projection` |
| `0012-order-opening` | Opening import of open purchase orders (`POST /api/procurement/purchase-order/opening`) |

---

## 3. Core Business Rules and Active Capabilities

1. **Four Purchase Order Sources**:
   - `RFQ_AWARD`: generated from RFQ award;
   - `DIRECT`: created directly via `POST /api/procurement/purchase-order/direct` (no preceding RFQ required);
   - `REPLACEMENT`: replacement draft PO automatically generated when executing a replacement return on a closed purchase order—**direct deletion is forbidden**;
   - `OPENING`: open purchase order generated via opening import at `POST /api/procurement/purchase-order/opening`.
2. **Order Closing (Close)**: Supports closing partially received or discontinued purchase orders via `POST /api/procurement/purchase-order/{id}/close`, releasing associated financial budget occupancy.
3. **Purchase Return and Automatic Replacement Re-issue**: Creates, submits, and advances purchase returns via `PurchaseReturnController` with bidirectional MQ integration with inventory (emits `procurement.supplier-return.requested.v1`, consumes `InventorySupplierReturnConsumer` receipts); if the original PO is closed and replacement is selected, automatically creates a `REPLACEMENT` draft PO.
4. **Independent QC and Separation of Duties (SoD)**: Splits goods receipt confirmation from QC release/rejection; QC endpoints require dedicated permission `procurement:goods-receipt:quality`; for tenants with independent QC enabled, the same actor is forbidden from both confirming receipt and submitting QC conclusions (`same_actor` / `actor_unverified` rejections are recorded in `omni_procurement_receipt_quality_denials_total`).
5. **Strict Cross-Service Validations**:
   - **Master Partner Governance Integration**: `RfqServiceImpl` and `PurchaseOrderServiceImpl` validate supplier legal-entity binding and blacklist status in real time before sending RFQs, creating orders, and confirming orders;
   - **Finance Budget Integration**: Executes procurement budget reservation and close/cancel release via `FinanceBudgetClient`;
   - **Project Attribution Validation**: When an order line carries `project_id`, validates project attribution via `ProjectOrderClient` and enforces the `(materialId, projectId)` line uniqueness constraint;
   - **Tax Configuration Freezing**: Freezes effective tax rates and tax calculation basis from `erp_tax_configuration_projection` onto order lines.
6. **Purchase Contract Boundary**: `ContractController` already provides complete backend contract APIs and permission checks; a dedicated frontend contract management page has not yet been created.

---

## 4. API and Permission Contract Overview

`omni-procurement` currently exposes **63 external endpoints** (9 external Controllers) and **9 internal endpoints** (5 internal Controllers, accessible only via `X-Internal-Token` + `X-Tenant-Id` and blocked by Gateway `no://op`):

| External Controller | Covered Capabilities and Key Permissions |
|---|---|
| `OverviewController` | Procurement overview and return entry aggregation (`procurement:overview:list`) |
| `MaterialController` | Material catalog and category maintenance (`procurement:material:*`) |
| `ApprovalRouteController` | Requisition approval route configuration (`procurement:approval-route:*`) |
| `RequisitionController` | Requisition CRUD, submit/withdraw/approval retry (`procurement:requisition:*`) |
| `RfqController` | RFQs, invited suppliers, quote comparison, and award (`procurement:rfq:*`) |
| `PurchaseOrderController` | PO list/detail, direct `/direct`, confirm, close `/{id}/close`, opening `/opening` (`procurement:purchase-order:*`) |
| `GoodsReceiptController` | Receipt creation/confirmation, independent QC release/rejection (`procurement:goods-receipt:create/confirm/quality`), and posting receipt query |
| `PurchaseReturnController` | Purchase return creation/confirmation/replacement re-issue and posting results (`procurement:purchase-return:*`) |
| `ContractController` | Purchase contract backend APIs (`procurement:contract:*`) |

**Internal Controllers (5 Controllers / 9 Endpoints)**: `InternalRfqInvitationController` (SRM portal invitation lookup), `InternalAssetCandidateController` (Asset card candidate lookup), `InternalPurchaseOrderController` (Finance three-way match and AP reconciliation), `InternalOpenSupplyController` (Manufacturing MRP in-transit procurement supply lookup), and `InternalSupplierPerformanceController` (SRM supplier procurement fulfillment statistics).

---

## 5. Cross-Service MQ Contracts (15 Published / 7 Consumed)

- **Outbox Publishing** (written to `sys_mq_message` via `ReliableMessageRelay.send(..., tenantId, eventId)`): covers **15 event types** across requisitions (`submitted`/`approved`/`rejected`/`cancelled`), RFQs (`sent`/`awarded`), purchase orders (`created`/`confirmed`), goods receipts & warehouse QC (`goods-receipt.confirmed`/`quality-passed`, `warehouse-receipt.confirmed`/`quality-released`/`quality-rejected`), supplier return requests (`supplier-return.requested.v1`), and tenant initialization results.
- **Consumer Functions (7)**: consumes workflow completion events (`WorkflowProcessCompletedConsumer`), SRM portal quotation submissions (`QuotationSubmittedConsumer`), inventory stock posting receipts (`ProcStockPostingConsumer`), inventory supplier return completion (`InventorySupplierReturnConsumer`), master data / finance tax configuration projections, and tenant provisioning request events. All consumers guarantee idempotency via local Inbox or unique keys.

---

## 6. Frontend Entry Points and Source Navigation

- Frontend pages are located under `omni-frontend/src/views/procurement/` (Overview, Material Catalog, Requisitions, Requisition Approval Routes, RFQ & Quote Comparison, Purchase Orders, Goods Receipts; **purchase return entry points are integrated at the bottom of the overview page and document flow, and posting receipts reuse `StockPostingResults.vue`**).
- For source entry points, see [Source Map](reference/source-map.en.md); for complete UI step-by-step instructions, see [Procurement Management Usage Tutorial](wiki/usage-procurement.en.md).
