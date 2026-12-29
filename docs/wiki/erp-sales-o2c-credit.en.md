# 2. Sales Fulfillment (O2C), Four-Layer Order Guardrails & Partner Credit Control

In full-stack ERP, the Sales service (omni-sales, port 8111) sits at the intersection of CRM opportunities, Master Data (omni-master), Warehouse Inventory (omni-inventory), and Finance credit/AR (omni-finance). Weak guardrails quickly produce four classic incidents: selling to blacklisted customers, shipping over credit limits, shipping into negative stock, or issuing AR invoices with no resolvable partner master. This chapter unpacks omni-sales's zero-Outbox synchronous collaboration boundary, quote-creation 409 mapping recovery, four-layer confirmation guardrails, and credit freeze / rollback compensation / return-unfreeze mechanics.

## 1. Why omni-sales Uses "Zero Outbox Publishing + Full Synchronous Guardrails"

Unlike the Inventory service, omni-sales publishes zero business Outbox events to MQ (it only consumes 3 upstream read-only projections, such as the tax configuration snapshot erp_tax_configuration_projection). Every critical milestone in the sales lifecycle requires a deterministic, immediate allow-or-deny answer:

```mermaid
sequenceDiagram
    participant UI as Sales Ops / Manager
    participant SAL as omni-sales (8111)
    participant MDM as omni-master (8108)
    participant FIN as omni-finance (8110)
    participant INV as omni-inventory (8109)

    UI->>SAL: 1. createQuote() Create tax-inclusive quote
    SAL->>MDM: Sync lookup ACTIVE CRM customer partner mapping
    alt Mapping missing
        MDM-->>SAL: Empty mapping
        SAL-->>UI: 409 MASTER_MAPPING_MISSING:CRM:CUSTOMER:{id}
    else Mapping active
        SAL-->>UI: Create quote draft with tax snapshot
    end

    UI->>SAL: 2. confirmQuote() Confirm order (4-layer guardrails)
    SAL->>MDM: Guards 1-2: Legal-entity auth + partner active/unblacklisted/bound
    SAL->>FIN: Guards 3-4: Overdue AR hard block + SO_FREEZE sync credit freeze
    SAL->>SAL: Commit local sal_order (credit_frozen=1)<br/>Register TransactionSynchronization rollback compensation

    UI->>SAL: 3. reserve / deliver / returnGoods
    SAL->>INV: Sync stock reserve, delivery issue, or return receipt
    INV-->>FIN: Outbox async COGS inventory voucher
    SAL->>FIN: Only returnGoods triggers SO_RETURN_UNFREEZE credit release
    FIN->>SAL: Finance actively pulls fulfillments to issue AR invoices
```

## 2. Quote Creation (createQuote): Tax Snapshot & 409 Pre-Check Interception

### 1. Tax-Inclusive Quotes and Optional projectId
When creating a quote, the system pulls the approved, published output-tax configuration for the target legal entity and currency from the local read-only projection erp_tax_configuration_projection and freezes it onto each quote line (taxSnapshot), guaranteeing future tax-rate revisions never retroactively alter quoted orders. Line items also accept an optional projectId so the project profitability dashboard can aggregate revenue across modules.

![Create tax-inclusive sales quote dialog: entering opportunity ID, legal entity, currency, SKU, project, and tax configuration](../images/en-US/sales-quote-create-dialog.png)

### 2. Why Intercept 409 at createQuote Instead of Order Conversion?
When a newly created CRM customer has not yet completed async master-data convergence, or a legacy customer lacks an ACTIVE trading-partner mapping, SalesOrderServiceImpl.createQuote() blocks immediately with business code 409 and structured diagnostic prefix `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<customerId>`. Sales reps never waste an entire quote approval cycle only to fail at conversion. Completing the mapping at /admin/master/source-mapping and resubmitting recovers cleanly.

![409 interception on quote creation when customer master mapping is missing: server rejects write and returns a traceable diagnostic code](../images/en-US/sales-quote-409-mapping-guide.png)

## 3. Four-Layer Confirmation Guardrails (confirmQuote) & Transaction Compensation

When clicking "Confirm Order", omni-sales executes four strict sequential guardrails, failing closed on any violation:

1. Legal-entity authorization guard: Strictly verifies the current operator holds authorization for the target legal entity (no pilot bypass);
2. Partner eligibility & legal-entity binding guard: Synchronously calls omni-master to verify the partner is not orthogonally blacklisted, approval is active, business status is active, and a valid legal-entity binding (md_partner_legal_entity) exists for the target entity;
3. Overdue AR hard block: Synchronously calls omni-finance to check whether the partner carries overdue AR balances under the target legal entity that trigger the order-blocking policy;
4. Synchronous credit-pool freeze & rollback compensation:
   - For external partners (isInternal != 1; internal `INT-*` partners auto-synced for our own legal entities are exempt from external credit control), synchronously calls omni-finance with deterministic idempotency key SO_FREEZE:Q{quoteId}:{confirmRequestId} to freeze credit capacity and marks credit_frozen = 1 on sal_order;
   - Distributed consistency safety net: Registers a Spring TransactionSynchronization.afterCompletion(STATUS_ROLLED_BACK) callback—if omni-sales's local DB transaction rolls back, compensating unfreeze executes immediately to release the occupied credit limit and prevent "phantom freezes".

## 4. Fulfillment Delivery, Customer Returns & Opening Open-Order Import

After confirmation, every delivery and return carries an idempotent actionId, and the detail drawer surfaces fulfillment history alongside inventory posting receipts (StockPostingResults):

![Sales order detail drawer: showing order lines, delivery/return actions, and linked inventory movement posting receipts](../images/en-US/sales-order-detail-drawer.png)

- Stock reservation (reserve) NEVER unfreezes credit: Reservation only earmarks reservedQty inside omni-inventory's available stock and does not alter customer credit exposure;
- Delivery (deliver): Synchronously deducts available stock while Inventory asynchronously emits an Outbox event for Finance to post COGS; AR invoicing is pulled on demand from Finance "Accounts Receivable";
- Customer sales return (returnGoods): Must reference a previously posted deliverActionId, synchronously receives returned stock first, and then—for orders with credit_frozen == 1—precisely releases credit via SO_RETURN_UNFREEZE:{orderId}:{actionId};

![Customer sales return dialog: enforcing reference to the original delivery action ID for idempotent stock return and credit unfreeze](../images/en-US/sales-order-return-dialog.png)

- Opening open sales orders: Supports batch importing pre-go-live open orders via POST /api/sales/order/opening (requires sales:order:opening permission) for inclusion in Finance's four-dimensional opening cutover check.

## Further Reading

- Previous: [1. ERP Architecture Panorama and Seven-Service Collaboration Boundaries](erp-architecture-panorama.en.md)
- Next: [3. Inventory Movement Ledger, Three Physical Buckets & Moving-Average Valuation](erp-inventory-valuation.en.md)
- Daily Operations: [Sales Management Tutorial](usage-sales.en.md) · Engineering Truth: [Sales Service Spec](../sales.en.md)
