# Manufacturing Execution Tutorial: Rates, MRP Planning & Alerts, Work Order Execution & Cost Traceability

A manufacturing enterprise's worst nightmare is "Sales takes an order, the shop floor has no idea what materials are short; workers issue piles of parts and finish the work order, yet Finance cannot figure out how much that batch actually cost at month-end." Omni-Stack Manufacturing Execution (`manufacturing`) connects **Work Center Rates → MRP Material Requirements Planning → Production Work Orders (Issue / Operation Report / QC / Completion) → Work Order Cost Accumulation & WIP Settlement** end to end.

After reading this tutorial, you will learn how to configure rates, run MRP and handle unmapped material alerts, drive work orders through their full lifecycle, and trace true work order costs.

## Target Roles & Core Capabilities

- **Target Roles**: Production Planner, Shop Floor Supervisor, Manufacturing Engineer, Cost Accountant, Super Administrator.
- **Workbench Entry**: `My Workbench → App Directory → Manufacturing & Projects → Manufacturing Execution`.

| Core Page | Primary Capabilities | Key Cross-Module Integration |
|---|---|---|
| Manufacturing Overview | Centralizes entries for Production Planning, Work Order Execution, Cost Traceability, and Work Center Rates | Unified daily workspace entry for manufacturing teams |
| Work Center Rates | Maintains active hourly rates, approvers, and approval credentials per work center | Baseline for accruing labor and overhead during operation reporting |
| Production Planning (MRP) | Aggregates sales demand, available stock, and in-transit POs to generate make/buy suggestions | Displays an explicit yellow alert banner when an in-transit material lacks a SKU mapping |
| Production Work Orders | Executes release, material issue, operation reporting, QC completion, and lot traceability | Coordinates raw material deduction and finished goods receipt with Inventory |
| Work Order Cost & Traceability | Audits material, labor, completion settlement, and scrap cost entries line by line | Links directly to Finance general ledger voucher IDs (`voucherId`) |

## End-to-End Business Flow

First establish active work center rate baselines, then run MRP to compute net shortages and release production work orders, and finally accumulate material and labor costs into work-in-process (WIP) and settle automatically to the Finance general ledger:

```mermaid
flowchart LR
    RATE["1. Work Center Rates<br/>Active hourly rates"] --> MRP["2. Run MRP Plan<br/>Net shortage & supply"]
    MRP -- "Unmapped PO item" --> WARN["Yellow Alert Banner<br/>Jump to backfill map"]
    MRP --> WO["3. Work Order Exec<br/>Issue / Report / QC"]
    WO --> COST["4. Costing & WIP<br/>Auto-post GL vouchers"]
```

## 1. Manufacturing Overview & Work Center Rates

- **Who can do this**: Production Planner, Shop Floor Supervisor, Manufacturing Engineer, or Super Administrator.
- **Where to go**: Workbench "App Directory" → "Manufacturing & Projects" → "Manufacturing Execution".

![Manufacturing Execution overview page: central entry for production planning, work order execution, cost traceability, and work center rates](../images/en-US/manufacturing-overview.png)

Before reporting labor hours and accruing labor/overhead costs on work orders, open "Work Center Rates" to confirm active hourly rates and approval references:

![Work Center Rates page: maintain active hourly rates, approvers, and approval credentials per work center](../images/en-US/manufacturing-rate.png)

## 2. Running MRP Material Requirements Planning & Unmapped Alerts

- **Where to go**: Left menu "Production Planning".
- **How to operate**: Select a demand date window and run MRP. The system automatically aggregates sales order demand, available inventory, and in-transit procurement supply to generate make (work order) recommendations and buy (procurement replenishment) recommendations.

![MRP Production Planning page: displays plan number, demand window, net shortage, and replenishment/make recommendation lines](../images/en-US/manufacturing-plan-list.png)

::: warning Why does a yellow warning banner sometimes appear at the top of the planning page?
When a material on an in-transit purchase order does not yet have a SKU mapping in the master data hub, MRP does not crash and halt plant-wide scheduling. Instead, it skips that in-transit supply line while displaying a prominent yellow warning banner at the top listing all unmapped materials with a direct repair link to `/admin/master/source-mapping`—once you backfill the mapping and re-run the plan, that in-transit supply is included automatically.
:::

## 3. Production Work Order Full-Lifecycle Execution

- **Where to go**: Left menu "Production Work Orders".
- **What you see**: All current in-progress and completed work orders (such as `WO-TRACE-002`, `WO-TRACE-001`, and `WO-D-COST-001`, covering `IN_PROGRESS` and `COMPLETED` statuses as well as real-time ending WIP balances).
- **Core execution chain**:
  1. **Release**: Lock the BOM materials and routing operations required by the work order;
  2. **Issue Materials**: Coordinate with `omni-inventory` to deduct raw material stock and accumulate material cost at moving weighted average cost;
  3. **Confirm Operation**: Record actual labor hours and automatically accrue labor/overhead costs using work center rates;
  4. **QC & Complete**: Record qualified inbound quantity and finished goods lot number, coordinate finished goods receipt into inventory, and trigger Finance WIP settlement; click "Lot Traceability" to trace raw-material-to-finished-goods lot lineage.

![Production Work Orders ledger: displays work order number, product SKU, completion progress, ending WIP, and Release/Issue/Report/QC/Complete actions](../images/en-US/manufacturing-work-order.png)

## 4. Work Order Cost Accumulation & WIP Traceability

- **Where to go**: Left menu "Work Order Cost & Traceability".
- **What you see**: Inspect material issues, operation labor, completion settlements, and scrap cost details line by line for each work order. Every posted cost entry links directly to its Finance general ledger voucher ID (`voucherId`) for one-click reconciliation.

![Work Order Cost & Traceability page: displays material/labor accumulation details, allocated cost, ending WIP, and Finance voucher IDs](../images/en-US/manufacturing-cost.png)

## Under the Hood

- Want to understand the architectural trade-off between MRP's soft warning and Sales' strict 409 block? Read [Two Philosophies for Missing Mappings & CLI Anti-Drift](mdm-fallback-and-guardrails.en.md).
- Want to see how work-in-process (WIP) costs flow automatically into the Finance general ledger? Read [Manufacturing MRP, Work Order Costing & Project/HR Cross-Domain Accumulation](erp-mfg-project-hr-integration.en.md).
- Next hands-on tutorial: read the [Finance & Month-End Closing Tutorial](usage-finance.en.md).

<details>
<summary>Verification Environment, Data & Scope Notes</summary>

- Screenshots on this page were captured from a real local Docker `omni-stack` runtime (`1440×900`), with traceability evidence in `docs/reference/evidence/erp-wiki-part1.json`.
- Examples include 1 active work center, 3 MRP plans, and 5 production work orders (including `WO-TRACE-002`) from a live run; actual order numbers vary by runtime.

</details>
