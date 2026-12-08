# Manufacturing Execution Service (`omni-manufacturing`) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | `omni-manufacturing` / HTTP `8112` (internal governance `19912`) |
| Java Package / API Prefix | `com.omni.manufacturing` / `/api/manufacturing` |
| Database / Tenant Table Prefix | `omni_manufacturing` / `mfg_` (`sys_mq_message` is exempt from tenant interception) |
| Required Dependencies | `platform`, `auth`, `base`, `master`, `inventory`, `procurement`, `sales`, `finance` |
| Cross-Service Interactions | Reads master data SKU mappings, sales demand, and in-transit procurement supply; coordinates material issue/finished-goods receipt with inventory and WIP cost settlement with finance via events |
| Audit & Security | Write endpoints declare `@PreAuthorize` + `@OperLog`; integrates `XssConfigProvider` SPI; tenant isolation |

## 2. Core Domain Capabilities and Governance Contracts

- **Core Engineering Data**: Maintains multi-version Bills of Materials (BOM), routings, and work center labor/overhead rates (`mfg_work_center_rate`).
- **MRP Material Requirements Planning and Explicit Unmapped Warnings**: Computes net requirements and generates production plans from sales order demand, on-hand available stock, and in-transit procurement supply. When a procurement material lacks an SKU mapping in `omni-master`, the system does not block the entire planning run; instead, `ManufacturingPlanServiceImpl` explicitly emits an `@Slf4j` `log.warn` and returns the list in `PlanView.unmappedSupplyWarnings`, which the frontend production plan page displays as a dismissible `<el-alert type="warning">` with a direct link to `/admin/master/source-mapping`.
- **Work Order Execution and Cost Accumulation**: Supports releasing production work orders from plans, covering material issue/picking, operation reporting, QC completion receipt, scrap recording, actual material/labor/overhead cost accumulation per work order, and Work-in-Progress (WIP) settlement to the financial general ledger.

## 3. Permissions and Frontend Entry Points

- Permission root: `manufacturing`.
- Dedicated frontend route pages: `manufacturing:overview` (Manufacturing Overview), `manufacturing:plan` (Production Plans), `manufacturing:work-order` (Work Orders), `manufacturing:cost` (Work Order Cost & Traceability), `manufacturing:rate` (Work Center Rates).

## 4. Related Documents

- For master data mapping governance, see [Master Data Governance Specification](design/mdm-governance.md); for inventory and finance integration, see [Inventory Service](inventory.en.md) and [Finance Service](finance.en.md).
