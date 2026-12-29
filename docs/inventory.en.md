# Inventory Service (omni-inventory) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | omni-inventory / HTTP 8109 (internal governance 19909) |
| XXL-JOB Executor | omni-inventory / 9909 (2 system jobs: mqRelayHandler and warehouseReceiptRetryHandler) |
| Java Package / API Prefix | com.omni.inventory / /api/inventory |
| Database / Tenant Table Prefix | omni_inventory / inv_ (sys_mq_message is exempt from tenant interception) |
| Required Dependencies | platform, auth, base, master |
| MQ & Synchronous Call Boundaries | No inventory-domain-event topic exists. Actual Outbox published topics are inventory-stock-movement-event (drives finance auto-vouchers and procurement posting receipts) and inventory-supplier-return-event (drives procurement return receipts); only 2 MQ consumers exist (procurement receipt/QC and procurement return). Sales reservation/outbound/sales return and manufacturing material issue/completion receipt all interact via synchronous HTTP Feign, not MQ |
| Audit & Security | Write endpoints declare @PreAuthorize + @OperLog; integrates XssConfigProvider SPI; enables TenantLine (`inv_*`), omni.service.data-scope.enabled=false (no row-level data permission interception) |

## 2. Core Domain Model and Invariants

- Warehouse and Location Reference Data: inv_warehouse and inv_location, maintained by WarehouseController (GET/POST/PUT /api/inventory/warehouses and /locations); locations are currently maintained only as reference master data and have not yet been incorporated into book/physical inventory balance or inbound/outbound costing dimensions.
- Inventory Balance and Moving Weighted Average Cost: Core tables are inv_stock_balance and immutable movement ledger inv_stock_movement (carrying idempotency key sourceActionId). Balances contain 3 physical quantity buckets—available (availableQty), pending inspection (pendingQty), and rejected (rejectedQty)—along with inventory amount and moving weighted average unit cost; reservedQty is not an independent fourth physical bucket, but sales order reservation occupancy within availableQty (free available quantity = availableQty - reservedQty; currently no production work order reservation).
- No Negative Inventory and Zero-Out Rounding Tail Protection: Outbound and reservation enforce row-level locking and available quantity checks to strictly forbid negative inventory; when zeroing out stock produces a fractional rounding tail, tails `<= 0.01` are absorbed and counted in omni_inventory_issue_rounding_total{result="absorbed"}, while excess tails or abnormal valuations reject the issue and record into inv_issue_valuation_exception, with support for controlled historical valuation recalculation.
- Opening Inventory Import: Uses inv_opening_batch and internal entry /api/internal/inventory/openings to handle finance-driven inventory opening ledger setup and control reconciliation.
- Two-Stage Stocktake Closed Loop: inv_stocktake supports warehouse/batch sliced counting; confirming gain/loss immediately generates stocktake movement entries and pushes them to the finance pending sub-ledger (fin_stocktake_pending), after which finance initiates the dedicated erp-stocktake-resolution approval workflow to post the reclassification voucher.
- Out-of-Order QC Auto-Retry: warehouseReceiptRetryHandler periodically scans out-of-order QC events in waiting_receipt state and automatically resumes warehouse receipt posting; status is observed via omni_inbox_operations_total{destination="inventory-warehouse-receipt"}.
- Numeric Precision: All quantity, unit price, and amount fields use DECIMAL in the database and are transported as decimal strings in JSON APIs.

## 3. Permissions and Frontend Entry Points

- Permission root: inventory.
- Dedicated frontend route pages: inventory:overview (Inventory Overview), inventory:balance (Inventory Balance), inventory:stocktake (Stocktake), inventory:receipt-status (Receipt Posting Status), inventory:warehouse (Warehouses & Locations, API permissions inventory:warehouse:list / inventory:warehouse:manage).

The screenshot below shows the overview view of the inventory management module, summarizing inventory metrics and high-frequency business entry points:

![Inventory management overview interface](images/en-US/inventory-overview.png)

## 4. Related Documents

- For valuation algorithms and two-stage stocktake, see [Multi-Bucket Inventory Valuation & Stocktake Closed Loop](wiki/erp-inventory-valuation.en.md); for daily UI operations, see [Inventory Management Usage Tutorial](wiki/usage-inventory.en.md); for MQ Transactional Outbox rules, see [MQ Reliability](mq-reliability.en.md).
