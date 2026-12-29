# Manufacturing Execution Service (omni-manufacturing) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | omni-manufacturing / HTTP 8112 (internal governance 19912) |
| Java Package / API Prefix | com.omni.manufacturing / /api/manufacturing |
| Database / Tenant Table Prefix | omni_manufacturing / manufacturing_ (all 17 business tables use the manufacturing_ prefix, not mfg_) |
| Required Dependencies / Optional Modules | platform, auth, base, master, inventory, procurement / optional finance, sales |
| Cross-Service & MQ Boundaries | Zero MQ / Zero sys_mq_message / Zero Outbox; all cross-service collaboration (reading master data SKU mappings, pulling in-transit procurement supply via InternalOpenSupplyController, calling inventory material issue/completion receipt, and calling finance WIP operation/scrap posting) uses synchronous OpenFeign |
| Audit & Security | Write endpoints declare @PreAuthorize; integrates XssConfigProvider SPI; enables TenantLine (`manufacturing_*`), omni.service.data-scope.enabled=false; currently does not depend on omni-common-operlog (zero @OperLog) |

## 2. Core Domain Capabilities and Governance Contracts

- Core Engineering Data (Frontend/Backend Boundary): Maintains multi-version Bills of Materials (BOM), routings, and work center labor/overhead rates (manufacturing_work_center_rate); BOM maintenance and work-order material return currently provide backend APIs only, while the frontend focuses on manufacturing overview, production plans, work orders, work-order cost, and work center rates.
- MRP Material Requirements Planning and Unmapped Fallback Warnings: Computes net requirements and generates production plans from sales demand, on-hand available inventory, and in-transit procurement supply. When an in-transit procurement material lacks an SKU mapping in omni-master, the system does not skip that in-transit supply; instead, it falls back to matching by (materialCode, unit), while ManufacturingPlanServiceImpl emits log.warn and returns the warning list in PlanView.unmappedSupplyWarnings (note: the warning banner is returned only in the current response, is not persisted to the database, and disappears upon page refresh).
- Work Order Execution, Reporting Unit, and Independent QC:
  - Covers material issue/picking, operation reporting (labor duration input unit is minutes), QC completion receipt, and scrap recording;
  - Supports the independent manufacturing QC pilot flag OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID; for enabled tenants, strictly enforces separation of duties between the completion QC actor and the work order operator (same_actor / actor_unverified rejections are recorded in omni_manufacturing_quality_decisions_total).
- WIP Dual-Basis Accumulation and voucherId Scope:
  - Cost events are categorized into 4 types: MATERIAL (material issue), OPERATION (operation labor/overhead), SCRAP (scrap), and COMPLETION (completion receipt), accumulated on a WIP dual-basis; failures during operation/scrap financial posting block and leave an audit trail for recovery;
  - Only OPERATION and SCRAP events write back the financial voucher number voucherId, while voucherId for MATERIAL and COMPLETION is always null (the corresponding inventory vouchers are posted by the inventory service); moreover, on the frontend work-order cost page, voucherId is displayed as plain text without a clickable navigation link.

## 3. Permissions and Frontend Entry Points

- Permission root: manufacturing.
- Dedicated frontend route pages: manufacturing:overview (Manufacturing Execution), manufacturing:plan (Production Plans), manufacturing:work-order (Work Orders), manufacturing:cost (Work Order Cost & Traceability), manufacturing:rate (Work Center Rates).

The screenshot below shows the manufacturing overview interface, bringing together entry points for planning, work-order execution, and WIP cost accounting:

![Manufacturing execution overview interface](images/en-US/manufacturing-overview.png)

## 4. Related Documents

- For business-finance integration mechanisms, see [Manufacturing Execution: MRP Net Shortage, Work Order Flow & WIP Costing](wiki/erp-manufacturing-mrp-wip.en.md); for daily UI operations, see [Manufacturing Usage Tutorial](wiki/usage-manufacturing.en.md); for inventory and finance integration, see [Inventory Service](inventory.en.md) and [Finance Service](finance.en.md).
