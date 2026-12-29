# Warehouse & Inventory Management Tutorial: Warehouses, Locations, Inbound Receipts, Weighted Average Cost & Stocktake

The three things most likely to go wrong in a warehouse are: books say stock exists while nobody can find the bin, two batches bought at different prices get mixed with no way to calculate cost, and a stocktake shortage gets quietly wiped out by manually editing inventory. Omni-Stack Inventory Management (inventory) enforces four ironclad rules: Immutable Inventory Ledger + No Negative Stock + Moving Weighted Average Cost + Approved Stocktake Variance Posting.

After reading this tutorial, you will learn how to maintain warehouses and locations, track procurement receipt inbound postings, query real-time balances and weighted average costs, and execute stocktakes with Finance variance approval.

## Target Roles & Core Capabilities

- Target Roles: Warehouse Administrator, Warehouse Keeper, Inventory Accounting Specialist, Super Administrator.
- Workbench Entry: My Workbench → App Directory → Supply Chain & Commerce → Inventory Management.

| Core Page | Primary Capabilities | Key Constraints & Value |
|---|---|---|
| Inventory Overview | Summarizes core warehouse entries, recent inbound postings, and stocktake records for the warehouse | Daily inspection and quick navigation for warehouse keepers |
| Warehouses & Locations | Maintains physical warehouse status and manages subordinate locations in a right drawer (e.g., WH-WIKI-01 / LOC-A01) | Physical warehouse lifecycle and location reference-data governance (note: locations are currently reference data only and not yet part of book-stock accounting dimensions) |
| Inbound Posting Status | Traces pending-inspection, released, rejected, or waiting-for-receipt movement entries by procurement receipt | Verifies procurement receipt posting; out-of-order QC events are automatically resumed by a background scheduled job |
| Inventory Balance | Inspects real-time available, pending-inspection, and rejected physical quantities, sales order reservations, and weighted average cost by warehouse and SKU | Automatically recalculates moving weighted average unit cost; zero-out issues include a tiny rounding-tail absorption guard |
| Inventory Stocktake | Records physical counts by warehouse/batch, auto-computes variances, and generates immutable stocktake entries | Variances automatically push to Finance for approval and reclassification; manual balance edits are strictly prohibited |

## End-to-End Business Flow

From procurement receipt arrival in the pending-inspection zone, to QC release recalculating weighted average cost and serving sales/manufacturing outbound issues, through periodic stocktakes pushing variances to Finance approval, every movement follows an immutable ledger trail:

```mermaid
flowchart LR
    PO["Goods Receipt"] --> QC["Pending QC<br/>pendingQty"]
    QC -- "QC passed" --> AVAIL["Available Stock<br/>Recalc weighted avg"]
    QC -- "QC failed" --> REJ["Rejected Zone<br/>rejectedQty"]
    AVAIL -- "Sales / Mfg issue" --> OUT["Reserve & Outbound<br/>No negative stock"]
    AVAIL -- "Periodic count" --> STK["Inventory Stocktake<br/>Immutable variance"]
    STK --> FIN["Finance Variance<br/>Approve & reclassify"]
```

## 1. Inventory Overview & Warehouse/Location Maintenance

- Who can do this: Warehouse Administrator, Warehouse Keeper, or Super Administrator.
- Where to go: Workbench "App Directory" → "Supply Chain & Commerce" → "Inventory Management".

![Inventory Management overview page: aggregates core warehouse entries and stocktake records](../images/en-US/inventory-overview.png)

Before daily receiving and shipping, open "Warehouses & Locations" to verify that physical warehouses and bins are active (such as pilot warehouse WH-PILOT-01 and East China main warehouse WH-WIKI-01, with default location DEFAULT, finished goods zone LOC-A01, and inspection zone LOC-QC1):

![Warehouses & Locations governance page: manage warehouse status and add locations in the right drawer](../images/en-US/inventory-warehouse-locations.png)

When adding a new physical warehouse, click "New Warehouse" in the upper-right corner, enter a unique warehouse code (auto-uppercased), warehouse name, and owning legal entity code (such as LE-PILOT-01), then save:

![New physical warehouse dialog: enter warehouse code, name, and owning legal entity to create a physical warehouse](../images/en-US/inventory-warehouse-create-dialog.png)

## 2. Tracking Procurement Receipt Inbound Posting Status

- Goal: After receiving goods in Procurement, verify whether each receipt line has generated a pending-inspection/inbound movement record and completed posting.
- Where to go: Left menu "Inbound Posting Status". Enter a procurement receipt line ID to trace its movement type, quantity, source action ID, and business date.

![Inbound Posting Status query page: trace warehouse movement ledger and posting status by receipt line ID](../images/en-US/inventory-receipt-status.png)

## 3. Querying Real-Time Inventory Balance & Moving Weighted Average Cost

- Where to go: Left menu "Inventory Balance".
- What you see: Enter a warehouse code (such as WH-PILOT-01) and SKU code (such as SKU-PILOT-001) to view Available Qty, Pending Inspection Qty, Sales Reserved Qty (the portion of available stock locked for confirmed sales orders, so free-to-promise quantity = available quantity − sales reserved quantity), Rejected Qty, Inventory Value, and Weighted Average Unit Cost in real time. When issuing stock down to zero, tiny rounding tails up to 0.01 are absorbed automatically while out-of-tolerance anomalies are automatically logged and flagged for Finance verification; go-live opening inventory balances are imported uniformly through Finance's opening balance cutover entry.

![Inventory Balance ledger: verify available/pending/reserved/rejected quantities and moving weighted average cost by warehouse and SKU](../images/en-US/inventory-balance-avg-cost.png)

::: tip How is Moving Weighted Average Cost calculated?
Suppose a warehouse already holds 6 units at 100 CNY each (total value 600 CNY), and 4 new units are received and accepted at 120 CNY each (480 CNY). Upon inbound posting, the system automatically recalculates: total quantity = 10 units, total value = 1,080 CNY, new weighted average unit cost = 108.00 CNY. Every subsequent sales outbound delivery or manufacturing material issue posts cost using the weighted average unit cost at that exact moment—manual balance overrides are never permitted.
:::

## 4. Warehouse Stocktake & Submitting Variances to Finance

- Goal: When a physical count differs from book inventory, compliantly record gains or losses and push them to Finance for approval and reclassification.
- Where to go: Left menu "Inventory Stocktake".
- How to operate: Enter the warehouse code, SKU code, counted quantity, variance reason, and source document number, then submit. The system automatically computes Variance Qty = Counted Qty - Book Qty, creates an immutable stocktake movement entry, and sends the variance amount to Finance "General Ledger & Accounting → Stocktake Variance Accounting" awaiting approval and posting.

![Warehouse Stocktake ledger: displays historical stocktake records, book vs. physical variances, and linked movement numbers](../images/en-US/inventory-stocktake.png)

Click "Confirm Stocktake" in the upper-right corner to open the entry dialog and enter the warehouse, SKU, source document number, counted quantity, and variance reason; after submission, filter the ledger by SKU to trace the immutable movement number and adjustment amount:

![Inventory stocktake entry confirmation dialog: enter physical count, source document number, and variance reason](../images/en-US/inventory-stocktake-dialog.png)

![Stocktake variance tracking table filtered by SKU: audit book quantity, counted quantity, variance, and linked immutable movement number](../images/en-US/inventory-stocktake-result.png)

## Under-the-Hood Portal

- Want to understand why the system strictly prohibits directly editing inventory balances and negative-stock outbound? Read [Inventory Ledger & Moving Weighted Average Principles](erp-inventory-valuation.en.md).
- Next hands-on tutorial: read the [Manufacturing Execution Tutorial](usage-manufacturing.en.md).

<details>
<summary>Verification Environment, Data & Scope Notes</summary>

- Screenshots on this page were captured from a real local Docker omni-stack runtime (1440×900), with traceability evidence in docs/reference/evidence/erp-wiki-part1.json and docs/reference/evidence/erp-wiki-deep-2026.json.
- Examples are based on pilot warehouse WH-PILOT-01 (available qty 8.000000, 5 historical stocktake records) and demo warehouse WH-WIKI-01.

</details>
