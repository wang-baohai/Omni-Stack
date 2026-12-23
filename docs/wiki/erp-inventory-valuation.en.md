# Inventory Movements and Moving Weighted Average: Why Negative Stock and Direct Balance Edits Are Forbidden

This article explains `omni-inventory`'s **immutable inventory movement ledger, three physical buckets with reservation occupancy isolation, moving weighted average costing, zero-out rounding tail protection, and two-phase stocktake approval**, showing why an enterprise ERP must forbid negative stock and direct balance overwrites to prevent book-to-physical drift, runaway cost calculations, and unauthorized adjustments at the root.

## 1. Why the Balance Table Is Not the Source of Truth: Three Physical Buckets + Reservation Occupancy Flow

When many beginners build an inventory system, their first instinct is to create a `stock(sku_id, qty)` table: add `qty = qty + 10` on receipt, subtract `qty = qty - 4` on issue, and manually run `UPDATE stock SET qty = 4` if a physical count finds 2 units missing. It sounds wonderfully simple—until the first month after go-live, when finance brings a stack of documents and asks: "Why is 300,000 worth of goods missing from the warehouse, yet the system has no record of it?"

In Omni-Stack's `omni-inventory`, **inventory balance (`inv_stock_balance`) is never the source of truth—the immutable inventory movement ledger (`inv_stock_movement`) is**. Every batch of goods from purchase receipt, quality release, and sales reservation to formal issue or stocktake adjustment must leave an immutable movement carrying an idempotency key `sourceActionId`:

```mermaid
stateDiagram-v2
    [*] --> PendingQC: Goods Receipt (pendingQty +6)
    PendingQC --> Available: QC Pass (availableQty +N, recalc avg unit cost)
    PendingQC --> Rejected: QC Fail (rejectedQty +N)
    Available --> SalesReserved: Sales Order Reserve (reservedQty +4, free=available-reserved)
    SalesReserved --> Issued: Deduct availableQty/reservedQty & transfer cost
    Available --> Stocktake: Surplus/shortage immutable movement → Finance 2-step approval
```

## 2. Why Strictly Forbid "Negative Stock" and "Direct Balance Updates"?

::: warning The Hidden Disaster of Negative Stock: Moving Weighted Average Cost Explodes Instantly
Suppose stock is allowed to drop to `-5` units with a value of `-500`, and then `5` new units arrive at a unit price of `120` (total value `600`). The quantity becomes `0`, yet the total inventory value becomes `+100`—**there is not a single item in the warehouse, yet the books show 100 in inventory assets out of thin air!** That is why enterprise ERPs must enforce "no negative stock" as a hard red line at both the database and business layers.
:::

1. **Three Physical Buckets + Sales Reservation Occupancy (Never Mixed)**: `inv_stock_balance` is physically divided into three mutually exclusive physical buckets—`pendingQty` (pending QC), `availableQty` (available), and `rejectedQty` (rejected); meanwhile, **`reservedQty` is sales-order reservation occupancy inside `availableQty`** (free available quantity = `availableQty - reservedQty`, currently used only for sales reservations and not for production work-order reservations). Goods that have not passed QC release can never be claimed by sales or the shop floor; storage locations (`inv_location`) are currently maintained as reference data only and do not enter book-to-physical accounting dimensions.
2. **Moving Weighted Average, Zero-Out Rounding Protection, and Historical Recalculation**:
   - Each qualified receipt recalculates and persists `avgCost` using `newUnitCost = (previousStockValue + receiptValue) / (previousAvailableQty + receiptQty)`, and issues and material picks uniformly carry cost at the current `avgCost`;
   - When a zero-out issue produces a tiny decimal rounding remainder, remainders `<= 0.01` may be absorbed (recorded in `omni_inventory_issue_rounding_total{result="absorbed"}`), whereas out-of-tolerance valuation anomalies reject the issue and write to `inv_issue_valuation_exception`, while controlled historical valuation recalculation is also supported.
3. **Opening Balances, Out-of-Order QC Retry, and Two-Phase Stocktake Closure**:
   - Opening stock setup lands via `inv_opening_batch` through Finance's unified opening API;
   - Out-of-order purchase QC events first land in `waiting_receipt` and are automatically resumed into stock by the system job `warehouseReceiptRetryHandler`;
   - Stocktakes support slicing by warehouse/batch; upon confirmation they generate immutable stocktake movements and push to Finance's pending subledger (`fin_stocktake_pending`), after which Finance initiates the dedicated `erp-stocktake-resolution` approval workflow to generate the reclassification secondary voucher, preventing unauthorized balance edits.

## 3. Live Verification Entry Points

To view balance cards, receipt posting traceability, and stocktake screenshots from a live environment, read the [Warehouse & Inventory Management Tutorial](usage-inventory.en.md) and [Inventory Engineering Facts](../inventory.en.md).
