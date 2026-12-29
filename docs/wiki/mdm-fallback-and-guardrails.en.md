# Two Philosophies When Mappings Are Missing: Sales 409 Hard Block vs. Manufacturing MRP Soft Warning, Plus CLI Drift Guardrails

This article explains Omni-Stack's tiered fallback strategy (hard block vs. soft warning) and scaffold dependency anti-drift guardrails for transient master data sync lag or legacy mapping gaps—avoiding both "one-size-fits-all hard errors halting plant-wide scheduling" and "silent pass-through creating orphan receivables," while locking module dependency integrity with CLI static unit tests.

## 1. Why One-Size-Fits-All Fails: Tiered Handling by Business Risk

Asynchronous event synchronization is elegant, but in real engineering there is always an edge case: a salesperson creates a CRM customer and switches to the sales order screen within 1 second before the MQ Relay has delivered the event, or a legacy purchase order contains an old material whose SKU mapping has not been created yet. Different business scenarios must never handle missing master data mappings in the exact same way.

Omni-Stack deliberately applies two opposite engineering philosophies based on business risk: sales order placement—which directly triggers stock deduction and AR posting—enforces a zero-tolerance 409 hard block, whereas manufacturing MRP—which aggregates hundreds of supply and demand lines—uses a non-blocking soft warning; both paths guide the user straight to the source mapping page to fill the gap:

```mermaid
flowchart TD
    MISS["Missing Master Mapping<br/>Async lag or legacy gap"] --> RISK{"Assess Business Risk"}
    RISK -- "Stock & AR posting" --> HARD["Sales: 409 Hard Block<br/>Prefix guides quick fix"]
    RISK -- "Batch MRP planning" --> SOFT["MRP: Soft Warning<br/>Log + top page alert"]
    HARD --> FIX["Jump to Source Mapping<br/>Fix & retry to succeed"]
    SOFT --> FIX
```

## 2. Sales Quote Creation: Zero-Tolerance Structured 409 Hard Block + One-Click Jump to Fix

Sales documents directly link to subsequent inventory deduction and accounts receivable posting; a missing authoritative trading partner mapping would create "orphan receivables." Therefore SalesOrderServiceImpl.createQuote() immediately throws an HTTP 409 with a machine-parseable prefix when a mapping is missing at the quote creation stage:

<!-- omni:source path="omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java" -->
```java
        if (response == null || response.getCode() != 200 || response.getData() == null
                || response.getData().getTargetId() == null) {
            throw new BusinessException(409,
                    "MASTER_MAPPING_MISSING:CRM:CUSTOMER:" + customerId + " CRM 客户未映射到主数据伙伴");
        }
```

When the frontend quotation page catches `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<id>`, instead of showing a cold "Operation failed" toast, it offers a one-click jump to /admin/master/source-mapping with query parameters pre-filled; once the mapping is created, returning and retrying the order succeeds immediately.

![Sales quote creation 409 hard block on missing customer mapping: halts order creation and outputs a traceable troubleshooting code](../images/en-US/sales-quote-409-mapping-guide.png)

![Source mapping manual batch import dialog: quickly backfills cross-module master data bindings by source domain and source ID](../images/en-US/master-source-mapping-import.png)

## 3. Manufacturing MRP: Never Halt Plant Scheduling—Explicit Logs + Yellow Page Alert

By contrast, a single manufacturing MRP run aggregates hundreds of sales demand lines and in-transit procurement supply lines. If one legacy in-transit material missing an SKU mapping crashed the entire endpoint with HTTP 409, the whole factory's production schedule would freeze. Yet historical "silent fallback without warning" is equally dangerous—planners would falsely assume all in-transit supply was accurately matched.

Accordingly, ManufacturingPlanServiceImpl strikes the balance of "never skipping supply, degrading to (materialCode, unit) fallback matching + dual explicit warnings": the backend emits @Slf4j log.warn and populates PlanView.unmappedSupplyWarnings, while the frontend renders a prominent yellow `<el-alert type="warning">` at the top of the MRP page linking straight to the source mapping screen (note: this warning is returned with the current response, is not persisted, and disappears on page refresh):

<!-- omni:source path="omni-backend/omni-manufacturing/src/main/java/com/omni/manufacturing/service/impl/ManufacturingPlanServiceImpl.java" -->
```java
            if (skuId == null) {
                log.warn("MRP 采购在途物料未建立主数据 SKU 映射: tenantId={}, materialId={}, materialCode={}",
                        tenantId, line.materialId(), line.materialCode());
                unmappedSupplyWarnings.add(line.materialCode() + " (ID:" + line.materialId() + ")");
            }
```

![Manufacturing MRP plan execution and expanded proposals: degrades gracefully without halting scheduling when in-transit materials lack SKU mappings, surfacing a top-of-page warning](../images/en-US/manufacturing-mrp-unmapped-warning.png)

## 4. BP-MDM-2026 Partner Guardrail Tiers: Fail-Closed vs. Fail-Open Comparison

Beyond missing mappings, downstream services calling omni-master in real time to verify partner governance status also differentiate failure strategies by risk level:

| Downstream Call Site | Verification Target | Strategy When omni-master Is Unavailable | Design Rationale |
|---|---|---|---|
| CRM customer deletion / Sales quote-to-order (confirmQuote) / Procurement RFQ & PO creation / Workflow payment & credit approval | Downstream references, blacklist, onboarding status, legal-entity binding, and legal-entity permission | Fail-Closed (Reject, 403/409/503) | Prevent bypassing blacklist, unapproved-partner, or cross-legal-entity authorization guardrails during a master-data outage window |
| Selected Finance internal display / auxiliary queries (specific non-blocking paths of PartnerMasterGuard) | Partner auxiliary profile information and display enrichment | Controlled Fail-Open / Degrade to Protect Main Ledger | Prevent transient master-data jitter from blocking GL inquiries and necessary reconciliations on already-occurred transactions while logging warnings for review |

## 5. Codifying Module Dependency Anti-Drift Checks Into CLI Unit Tests

Historically, sales, manufacturing, and procurement all called omni-master in code, yet scaffold/catalog/modules.yaml omitted the master dependency and left out frontend globs for 7 ERP modules—causing generated projects to miss the master service. Today tools/omni-cli/test/catalog.test.ts enforces two static scan unit tests:
- Automatically scans all backend @FeignClient / masterClient references and verifies dependency closure in modules.yaml;
- Automatically verifies that any business module with real views under `omni-frontend/src/views/<module>` never has empty viewGlobs or apiGlobs.

## 6. Live Verification Entry Points

To see the sales 409 recovery guidance and manufacturing MRP planning UI in action, read the [Sales Management Tutorial](usage-sales.en.md) and [Manufacturing Execution Tutorial](usage-manufacturing.en.md).
