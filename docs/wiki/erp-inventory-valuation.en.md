# 3. Inventory Movement Ledger, Three Physical Buckets & Moving-Average Valuation

When beginners build an inventory system, their first instinct is to create a stock(sku_id, qty) table—add on receipt, subtract on issue, and run a manual UPDATE when a physical count comes up short. It sounds effortless until the first month-end after go-live, when Finance arrives with a stack of documents asking: "Why is 300,000 worth of stock missing from the warehouse with zero trace in the system?"

Omni-Stack's Inventory service (omni-inventory, port 8109) uses five structural mechanisms—an immutable stock movement ledger (inv_stock_movement) + three mutually exclusive physical buckets isolated from sales reservations + moving-average unit cost + zero-out rounding tail absorption + two-stage stocktake approval—to eliminate book-to-physical drift, exploding unit costs, and unauthorized adjustments at the root.

## 1. Why the Balance Table Is Not the Source of Truth: Three Physical Buckets & Reservation Flow

In omni-inventory, the stock balance table (inv_stock_balance) is a real-time projection; the immutable stock movement table (inv_stock_movement) is the audit truth. Every receipt, QC release, rejection, sales reservation, delivery issue, manufacturing material issue, completion receipt, or stocktake adjustment must produce an immutable movement record carrying a unique idempotency key sourceActionId:

```mermaid
stateDiagram-v2
    [*] --> PendingBucket_pendingQty: Purchase receipt into pending QC
    PendingBucket_pendingQty --> AvailableBucket_availableQty: QC pass (recompute avgCost)
    PendingBucket_pendingQty --> RejectedBucket_rejectedQty: QC fail to rejected bucket
    AvailableBucket_availableQty --> SalesReserved_reservedQty: Sales order reservation (free = available - reserved)
    SalesReserved_reservedQty --> FormalIssue: Deduct availableQty & reservedQty<br/>Post COGS at current avgCost
    AvailableBucket_availableQty --> MfgMaterialIssue: Sync Feign deduction (negative stock forbidden)
    AvailableBucket_availableQty --> StocktakeAdjustment: Overage/shortage immutable movement → Finance 2-stage approval
```

### Two Commonly Confused Boundaries

1. Three physical buckets + sales reservation occupancy (never mixed): The three mutually exclusive physical buckets on inv_stock_balance are pendingQty (pending QC), availableQty (available), and rejectedQty (rejected). reservedQty is NOT a fourth physical bucket—it is the sales-order reservation occupancy carved inside availableQty (free-to-promise quantity = availableQty - reservedQty; production work-order reservations are not currently included).
2. Current governance boundary of warehouses vs. locations: Physical warehouses (inv_warehouse) and child locations (inv_location) have dedicated reference-data management screens, but locations currently serve as reference master data only and are not yet part of book-balance or movement-valuation dimensions.

![Warehouse and location governance with the create-warehouse dialog](../images/en-US/inventory-warehouse-create-dialog.png)

## 2. Why Negative Stock and Direct Balance Edits Are Strictly Forbidden

::: warning The Hidden Catastrophe of Negative Stock: Moving-Average Cost Explodes Instantly
Suppose stock is allowed to drop to -5 units at -500 value, followed by a new receipt of 5 units at 120 each (600 total). Quantity returns to 0, yet total inventory value becomes +100—zero goods sit on the shelf while 100 of phantom inventory asset remains on the books! That is why enterprise ERP enforces "no negative stock" as both a row-level lock and a hard business red line.
:::

### Moving-Average Costing, Zero-Out Tail Absorption & Controlled Recalculation

- Receipt recalculation formula: On every qualified receipt, avgCost recalculates immediately as newUnitCost = (priorStockValue + receiptValue) / (priorAvailableQty + receiptQty). All quantity, unit cost, and amount columns use DECIMAL in the database and decimal strings in JSON contracts.
- Zero-out issue rounding tail guard (`<= 0.01`): Across split partial issues, decimal rounding can leave a fraction-of-a-cent tail when the final issue brings quantity to zero. The system automatically absorbs tiny tails `<= 0.01` (emitting metric omni_inventory_issue_rounding_total{result="absorbed"}). If the tail exceeds the limit or valuation becomes anomalous, the system rejects the issue and records it in inv_issue_valuation_exception, while also supporting controlled historical valuation recalculation.

![Real-time inventory balances and moving-average unit cost view](../images/en-US/inventory-balance-avg-cost.png)

## 3. Out-of-Order QC Retry, Opening Balances & Two-Stage Stocktake Closure

### 1. Out-of-Order Procurement QC Retry (warehouseReceiptRetryHandler)
In distributed asynchronous flows, a procurement "QC passed" event can occasionally arrive before the corresponding "goods receipt" event. Instead of dropping the message or dead-lettering it, the system parks it safely in waiting_receipt state. omni-inventory's XXL-JOB system handler warehouseReceiptRetryHandler (port 9909) periodically scans parked records and automatically resumes put-away once the receipt lands, observable via omni_inbox_operations_total{destination="inventory-warehouse-receipt"}.

### 2. Finance-Driven Inventory Opening Balances
Pre-go-live stock balances are never written via manual table edits; they are ingested through Finance's unified opening-cutover flow calling /api/internal/inventory/openings into inv_opening_batch, keeping inventory opening levels strictly aligned with the GL opening watermark.

### 3. Two-Stage Stocktake Variance Approval Loop
When a physical count uncovers an overage or shortage, warehouse staff record the counted quantity and reason on the "Stocktake" page:
1. Stage 1 (Inventory confirmation): Immediately generates an immutable stocktake movement (inv_stock_movement) and publishes it via Outbox topic inventory-stock-movement-event to omni-finance, posting a pending suspense voucher into fin_stocktake_pending.
2. Stage 2 (Finance approval & reclassification): Finance initiates the dedicated erp-stocktake-resolution workflow under "Stocktake Variance Accounting"; once approved by ERP_STOCKTAKE_APPROVER, a secondary reclassification voucher clears the suspense balance—eliminating unilateral write-offs by warehouse operators.

![Stocktake entry dialog: recording counted quantity, source document number, and variance reason to create an immutable movement](../images/en-US/inventory-stocktake-dialog.png)

![Stocktake result tracking view: displaying book, counted, and variance quantities, adjustment amount, and linked immutable movement ID](../images/en-US/inventory-stocktake-result.png)

## Further Reading

- Previous: [2. Sales Fulfillment (O2C), Four-Layer Order Guardrails & Partner Credit Control](erp-sales-o2c-credit.en.md)
- Next: [4. Manufacturing Execution: MRP Net Shortage, Work-Order Lifecycle & WIP Costing](erp-manufacturing-mrp-wip.en.md)
- Daily Operations: [Warehouse & Inventory Tutorial](usage-inventory.en.md) · Engineering Truth: [Inventory Service Spec](../inventory.en.md)
