# Inventory Movements & Moving Weighted Average: Why Negative Stock and Direct Balance Edits Are Forbidden

This article explains `omni-inventory`'s **immutable inventory movement ledger, four-state bucket isolation, and moving weighted average costing**, detailing why enterprise ERPs must forbid negative stock and direct balance overwrites to prevent stock-to-book drift, broken cost calculations, and unauthorized adjustments at the root.

## 1. Why the Balance Table Is Not the Source of Truth: Four-State Inventory Flow

When many beginners build an inventory system, their first instinct is to create a `stock(sku_id, qty)` table: add `qty = qty + 10` on receipt, subtract `qty = qty - 4` on shipment, and manually run `UPDATE stock SET qty = 4` if a physical count finds 2 units missing. It sounds wonderfully simple—until the first month after go-live, when finance walks up with a stack of documents and asks: "Why is 300,000 worth of goods missing from the warehouse, yet the system has zero record of it?"

In Omni-Stack's `omni-inventory`, **inventory balance (`inv_balance`) is never the source of truth—the immutable inventory movement ledger (`inv_movement`) is**. Every batch of goods from purchase receipt, quality release, and reservation lock to formal shipment or stocktake adjustment must leave an immutable movement record along a strictly isolated four-state machine:

```mermaid
stateDiagram-v2
    [*] --> PendingQC: Goods Receipt (pendingQty +6)
    PendingQC --> Available: QC Pass (recalc avg cost)
    PendingQC --> Rejected: QC Fail (rejectedQty +N)
    Available --> Reserved: Order/WO Reserve (reservedQty +4)
    Reserved --> Issued: Deduct stock & post cost
    Available --> Stocktake: Variance immutable movement
```

## 2. Why Strictly Forbid "Negative Stock" and "Direct Balance Updates"?

::: warning The Hidden Disaster of Negative Stock: Moving Weighted Average Cost Explodes Instantly
Suppose stock is allowed to drop to `-5` units with a value of `-500`, and then `5` new units arrive at a unit price of `120` (total value `600`). The quantity becomes `0`, yet the total inventory value becomes `+100`—**there is not a single item in the warehouse, yet the books show 100 in inventory assets out of thin air!** That is why enterprise ERPs must enforce "no negative stock" as a hard red line at both the database and business layers.
:::

1. **Four-State Bucketing Without Mixing**: `inv_balance` is strictly separated into four independent buckets—`pendingQty` (pending QC), `availableQty` (available), `reservedQty` (reserved), and `rejectedQty` (rejected). Goods that have not passed quality inspection can never be claimed by sales orders or shop-floor picking.
2. **Real-Time Moving Weighted Average Recalculation**: At the exact moment qualified goods are received, `avgCost` is recalculated and persisted via `newUnitCost = (previousStockValue + receiptValue) / (previousAvailableQty + receiptQty)`. Shipments and material issues uniformly transfer cost at the `avgCost` of that exact instant, avoiding retroactive historical recalculations.
3. **Dual-Track Audit Trail for Stocktake Variances**: After a physical count is confirmed, the inventory side first generates an immutable stocktake movement (carrying a `sourceDocumentId` idempotency key), then publishes an event to finance that lands in the `fin_stocktake_pending` approval subledger—warehouse clerks are never allowed to quietly adjust balances to cover up shortages.

## 3. Hands-On Walkthrough

To view the four-state balance cards, receipt posting traceability, and stocktake screenshots in a live environment, see the [Warehouse & Inventory Management Tutorial](usage-inventory.en.md).
