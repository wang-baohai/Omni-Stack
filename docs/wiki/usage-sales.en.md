# Sales Management Tutorial: Quotes, 409 Mapping Recovery, Orders & Outbound Fulfillment

After winning a deal in CRM, the sales team's biggest fear is "we signed the contract, but we can't place the order—or we shipped the goods without deducting inventory, and Finance has no idea an AR invoice is due." Omni-Stack Sales Management (`sales`) connects **Sales Quote → Confirmed Sales Order → Inventory Reservation & Outbound Delivery → Customer Return → Accounts Receivable** into a tight closed loop.

After reading this tutorial, you will learn how to create a sales quote from an opportunity, recover in one click from a missing customer master data mapping (HTTP 409), and complete outbound fulfillment and customer returns.

## Target Roles & Core Capabilities

- **Target Roles**: Sales Coordinator, Sales Manager, Order Fulfillment Specialist, Super Administrator (one-click mapping backfill on HTTP 409 requires master data import permission or coordination with a Master Data Administrator).
- **Workbench Entry**: `My Workbench → App Directory → Supply Chain & Commerce → Sales Management`.

| Core Page | Primary Capabilities | Key Cross-Module Integration |
|---|---|---|
| Sales Overview | Centralizes quick entry cards for Sales Quotes and Order Fulfillment | Daily starting point for sales and fulfillment teams |
| Sales Quotes | Links CRM opportunities, standard SKUs, tax snapshots, and optional `projectId` to create tax-inclusive quotes and confirm orders | **At quote creation**, missing partner mapping triggers a recoverable HTTP 409 block; **at order confirmation**, executes four-layer guardrails and synchronous credit freeze |
| Sales Orders & Fulfillment | Tracks confirmed order progress, executes inventory reservation/release, outbound delivery, customer returns, and open-order opening balance imports | Synchronous Feign integration with Inventory reservation/outbound/return-in and credit unfreeze; AR invoicing is actively pulled by Finance |

## End-to-End Business Flow

A sales transaction validates master data mapping when creating a tax-inclusive quote, sequentially clears four risk-control guardrails and freezes credit limits upon order confirmation, then drives warehouse reservation/outbound delivery and customer returns via synchronous calls, while Finance closes the accounting loop through outbound cost events and pull-based AR invoicing:

```mermaid
stateDiagram-v2
    state "Mapping Check" as MapCheck
    state "Mapping Blocked" as Blocked
    state "Quote Draft" as QuoteDraft
    state "Order Confirmed" as Confirmed
    state "Reserve & Outbound" as Outbound
    state "Customer Return" as Return

    [*] --> MapCheck: New quote (createQuote)
    MapCheck --> Blocked: Missing partner map (409)
    Blocked --> MapCheck: Backfill mapping & retry
    MapCheck --> QuoteDraft: Tax-inclusive quote & project
    QuoteDraft --> Confirmed: Confirm order (4 guardrails + credit freeze)
    Confirmed --> Outbound: Sync inventory reserve/release/outbound
    Outbound --> Return: Return-in & credit unfreeze
```

## 1. Sales Overview & Entry

- **Who can do this**: Sales Coordinator, Sales Manager, or Super Administrator.
- **Where to go**: Workbench "App Directory" → "Supply Chain & Commerce" → "Sales Management".

![Sales Management overview page: central entry for sales quotes and order fulfillment](../images/en-US/sales-overview.png)

## 2. Creating a Sales Quote & 409 Missing Mapping Recovery

### 2.1 Create a Tax-Inclusive Quote and Confirm with Four Guardrails

- **Where to go**: Left menu "Sales Quotes".
- **What to click and fill**: Click "New Quote", enter the CRM Opportunity ID, legal entity code (such as `LE-PILOT-01`), and currency (such as `CNY`), then add quote lines (standard SKU, quantity, unit price, tax rate automatically matched and frozen from tax configuration, and optional `projectId`).
- **Confirm Order (Four Guardrails)**: After saving the quote, click "Confirm Order". Backend `confirmQuote()` executes four strict checks in sequence:
  1. **Legal Entity Access Permission**: verifies that the current operator is authorized for the target legal entity;
  2. **Partner Admission & Legal Entity Binding**: queries `omni-master` in real time to verify that the partner is not blacklisted, is approved and active, and is bound to the target legal entity;
  3. **Overdue AR Hard Block**: queries `omni-finance` in real time and directly blocks the order if the customer has overdue receivables meeting blocking criteria;
  4. **Synchronous Credit Pool Freeze**: for non-internal partners, calls `omni-finance` with the quote idempotency key `SO_FREEZE` to pre-check and freeze the credit limit (automatically compensating with an unfreeze if the local transaction rolls back on error).

![Sales Quotes ledger: displays quote number, customer partner, currency, total amount, and Confirm Order action](../images/en-US/sales-quote-list.png)

### 2.2 What to Do When You Hit HTTP 409 "Missing Customer Master Data Mapping"?

::: warning Why does the system block an unmapped customer during "Create Quote"?
If a customer does not yet have an `ACTIVE` business partner mapping in the master data hub, forcing a quote or order through would leave downstream credit control checks and Finance AR invoices with no valid partner owner. Therefore, the system blocks immediately at **`createQuote` (when submitting a new quote)** instead of letting the problem surface only during order conversion.
:::

Normally, creating a customer in CRM triggers automatic async sync to the master data hub. However, if you create a quote within 1 second of creating the customer (before the async queue finishes delivery) or use an unsynced historical customer, submitting the quote opens a clear, recoverable guidance dialog:

1. The system explicitly identifies the CRM customer ID missing a mapping (`MASTER_MAPPING_MISSING:CRM:CUSTOMER:<id>`);
2. If you have master data import permission, click **"Go to Backfill Mapping"** to jump directly to `/admin/master/source-mapping` with source domain `CRM`, type `CUSTOMER`, and the customer ID pre-filled;
3. After confirming the import, return to the quote page and resubmit to create the sales quote and proceed to order confirmation.

## 3. Sales Orders, Reservation & Outbound, Customer Returns & Opening Import

- **Where to go**: Left menu "Sales Orders & Fulfillment".
- **What you see**: The list of confirmed sales orders (as shown, 6 `CONFIRMED` orders at `CNY 600.00` each). Click "Details" on a row to inspect reserved, fulfilled, and returned quantities per line and execute three key actions:
  - **Inventory Reserve / Release**: synchronously calls `omni-inventory` to lock or release reserved quantity (`reservedQty`) within available stock; note that inventory reservation does not trigger a credit unfreeze;
  - **Outbound Delivery**: enter the delivery quantity and a unique action key, synchronously calling `omni-inventory` to deduct available stock while Inventory emits an Outbox event to generate cost vouchers; sales AR invoicing is actively pulled from sales fulfillment orders by Finance "Accounts Receivable" (`omni-sales` itself sends zero Outbox messages);
  - **Customer Return**: reference the original outbound action ID to register a customer return, synchronously calling Inventory for return-in, and releasing the corresponding credit limit via `SO_RETURN_UNFREEZE` when order credit was frozen (`credit_frozen == 1`); Finance synchronously pulls the return order to process red-ink AR credit memos.
- **Open Sales Order Opening Import**: users with `sales:order:opening` permission can import historical open sales orders via `POST /api/sales/order/opening` for Finance full-ledger opening balance cutover reconciliation.

![Sales Orders & Fulfillment ledger: displays confirmed sales order numbers, customer partner, amounts, status, and detail drill-down](../images/en-US/sales-order-fulfillment.png)

- **How to recover from failure**:
  - When available inventory is insufficient, negative stock overselling is strictly prohibited—check available stock in "Inventory Balance" first, or replenish via "Manufacturing Execution → Production Planning (MRP)" / "Procurement Execution" before shipping;
  - If you accidentally click the same outbound action twice, the idempotent action key automatically deduplicates the request—no duplicate inventory deduction or duplicate AR invoice will occur.

## Under the Hood

- Want to compare the architectural trade-offs behind Sales' strict 409 block vs. Manufacturing MRP's soft warning? Read [Two Philosophies for Missing Mappings & CLI Anti-Drift](mdm-fallback-and-guardrails.en.md).
- Want to trace how a single sales order drives inventory deduction, MRP, and Finance AR vouchers? Read [How One Order Drives Seven Microservices](erp-architecture-panorama.en.md).
- Next hands-on tutorial: read the [Warehouse & Inventory Management Tutorial](usage-inventory.en.md).

<details>
<summary>Verification Environment, Data & Scope Notes</summary>

- Screenshots on this page were captured from a real local Docker `omni-stack` runtime (`1440×900`), with traceability evidence in `docs/reference/evidence/erp-wiki-part1.json`.
- The example shows 6 confirmed sales orders (`CNY 600.00` each) generated in the pilot environment; actual order numbers vary by runtime.

</details>
