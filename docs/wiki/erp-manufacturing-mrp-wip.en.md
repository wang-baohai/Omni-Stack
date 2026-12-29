# 4. Manufacturing Execution: MRP Net Shortage, Work-Order Lifecycle & WIP Costing

The Manufacturing Execution service (omni-manufacturing, port 8112) is the core engine connecting sales demand, open purchase supply, shop-floor inventory consumption, and financial Work-in-Process (WIP) costing. To guarantee material issues never over-deduct, completion receipts never double-cost, and labor accruals never get dropped, omni-manufacturing uses the `manufacturing_*` prefix across all 17 business tables with zero MQ / zero Outbox / zero @OperLog—every cross-service interaction runs over deterministic synchronous OpenFeign protocols.

## 1. From Work-Center Rates to MRP Material Requirements Planning

```mermaid
flowchart LR
    RATE["1. Work-Center Rates<br/>manufacturing_work_center_rate<br/>Hourly rate + approval ref"] --> MRP["2. MRP Net-Shortage Calculation<br/>Sales demand - Available stock - Open PO supply"]
    MRP -- "Open supply missing SKU mapping" --> FALL["Degrade to (materialCode, unit) fallback<br/>Return non-persisted yellow warning"]
    MRP --> WO["3. Work-Order Full Lifecycle<br/>Release → Issue → Minute Reporting → Independent QC → Complete"]
    WO -- "Sync Feign issue/completion" --> INV["omni-inventory<br/>Stock moves & COGS/inventory vouchers"]
    WO -- "Sync Feign operation/scrap" --> FIN["omni-finance<br/>Write back OPERATION/SCRAP voucherId"]
```

### 1. Engineering Master Data & UI/Backend Scope
- The backend maintains multi-version Bills of Materials (BOMs), routings, and work-center labor/overhead rates (manufacturing_work_center_rate, capturing ratePerHour and rateApprovalRef; rate changes apply only to new operation reports and never retroactively recalculate completed work orders).
- UI scope note: The frontend currently exposes 5 management pages—Manufacturing Overview, Work-Center Rates, Production Planning (MRP), Work Orders, and Work-Order Cost & Traceability. BOM authoring and work-order material returns are currently exposed as governed backend APIs.

### 2. MRP Net-Shortage Calculation & Unmapped-Supply Fallback Warnings
When running an MRP plan, ManufacturingPlanServiceImpl aggregates sales-order demand within the horizon, current available stock, and open purchase supply (via omni-procurement's InternalOpenSupplyController) to produce MAKE work-order suggestions and BUY replenishment suggestions:
- Non-blocking scheduling philosophy: If a material on an open purchase order does not yet have an omni-master SKU mapping, the engine does NOT skip that open supply (which would falsely report a shortage and trigger duplicate purchasing). Instead, it degrades to a (materialCode, unit) fallback match, emits log.warn, and returns unmappedSupplyWarnings in the run response so the UI shows a top yellow alert banner (non-persisted; disappears on re-run once the mapping is completed).

![MRP plan suggestions expansion and run-parameter dialog: calculating MAKE and BUY suggestions by legal entity, warehouse, and demand horizon](../images/en-US/manufacturing-mrp-unmapped-warning.png)

## 2. Work-Order Execution, Minute-Based Reporting & Independent QC Separation of Duties

Work orders advance strictly through Release (RELEASE) → Material Issue (ISSUE) → Operation Reporting (CONFIRM_OPERATION) → Quality Decision (QC) → Completion Receipt (COMPLETE):

1. Material issue: Synchronously calls omni-inventory to deduct component stock, capitalizes component cost into WIP at the moving-average unit cost at issue time, and records raw-material lot numbers for downstream traceability;

![Work-order material issue dialog: specifying warehouse, business date, component SKU, issue quantity, and component lot](../images/en-US/manufacturing-wo-issue-dialog.png)

2. Operation reporting (in minutes): Shop-floor operators report actual time in minutes (confirmedMinutes); the backend converts minutes using the effective work-center hourly rate to accrue labor and overhead and synchronously posts to omni-finance;

![Work-order operation reporting dialog: entering confirmed minutes to accrue labor and manufacturing overhead](../images/en-US/manufacturing-wo-report-minutes-dialog.png)

3. Independent manufacturing QC (SoD): Pilot tenants can enable the independent quality guardrail via OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID—when enabled, the QC decision maker must be distinct from the work-order operator; self-approval (same_actor) or unverified identity (actor_unverified) is immediately rejected and recorded under metric omni_manufacturing_quality_decisions_total;
4. Finished-goods completion & lot genealogy: After QC passes, the service synchronously calls omni-inventory to receive finished goods and establishes full lot lineage ("finished lot ← consumed component SKUs & lots") for recalls and root-cause audits.

![Work-order lot genealogy dialog: tracing finished lot FG-TRACE2 back to consumed component SKUs and raw-material lots](../images/en-US/manufacturing-wo-trace-dialog.png)

## 3. Dual-Path WIP Accumulation & Exact voucherId Semantics

When reconciling work-order costs against the general ledger, distinguish the posting owner and voucherId write-back behavior across all four cost event types:

| Cost Event Type | Business Action | GL Posting Owner | Work-Order Cost Table voucherId |
|---|---|---|---|
| MATERIAL | Work-order material issue | Posted by omni-inventory via stock-movement Outbox | Always null (see inventory voucher) |
| OPERATION | Minute-based operation reporting | Posted synchronously by omni-manufacturing → omni-finance | Populated in real time with GL voucher ID |
| SCRAP | Production scrap write-off | Posted synchronously by omni-manufacturing → omni-finance | Populated in real time with GL voucher ID |
| COMPLETION | Finished-goods completion receipt | Posted by omni-inventory via stock-movement Outbox | Always null (see inventory voucher) |

- If synchronous GL posting fails for OPERATION or SCRAP, the service blocks state progression and retains a recovery trail—never allowing a "completed work order with unposted labor/scrap" gap;
- On the frontend "Work-Order Cost & Traceability" page, voucherId is displayed as plain text for GL lookup and reconciliation (no direct click-through link).

![Work-order cost and WIP traceability view: displaying material/labor accumulation breakdown, allocated cost, ending WIP, and voucher ID](../images/en-US/manufacturing-cost.png)

## Further Reading

- Previous: [3. Inventory Movement Ledger, Three Physical Buckets & Moving-Average Valuation](erp-inventory-valuation.en.md)
- Next: [5. General Ledger: Auto-Posting, Immutable Vouchers, Opening Cutover & Period Closing](erp-auto-posting-closing.en.md)
- Daily Operations: [Manufacturing Execution Tutorial](usage-manufacturing.en.md) · Engineering Truth: [Manufacturing Service Spec](../manufacturing.en.md)
