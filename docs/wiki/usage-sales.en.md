# Sales Management Tutorial: Quotes, 409 Mapping Recovery, Orders & Outbound Fulfillment

After winning a deal in CRM, the sales team's biggest fear is "we signed the contract, but we can't place the order—or we shipped the goods without deducting inventory, and Finance has no idea an AR invoice is due." Omni-Stack Sales Management (`sales`) connects **Sales Quote → Confirmed Sales Order → Inventory Reservation & Outbound Delivery → Customer Return → Accounts Receivable** into a tight closed loop.

After reading this tutorial, you will learn how to create a sales quote from an opportunity, recover in one click from a missing customer master data mapping (`HTTP 409`), and complete outbound fulfillment and customer returns.

## Target Roles & Core Capabilities

- **Target Roles**: Sales Coordinator, Sales Manager, Order Fulfillment Specialist, Super Administrator (one-click mapping backfill on HTTP 409 requires master data import permission or coordination with a Master Data Administrator).
- **Workbench Entry**: `My Workbench → App Directory → Supply Chain & Commerce → Sales Management`.

| Core Page | Primary Capabilities | Key Cross-Module Integration |
|---|---|---|
| Sales Overview | Centralizes quick entry cards for Sales Quotes and Order Fulfillment | Daily starting point for sales and fulfillment teams |
| Sales Quotes | Creates quotes linked to CRM opportunities and standard SKUs, maintains line items, and confirms orders | Triggers a recoverable HTTP 409 block if partner master mapping is missing |
| Sales Orders & Fulfillment | Tracks confirmed order progress, executes outbound deliveries, and records customer returns | Coordinates inventory deduction/return-in and Finance AR issuance/credit memos |

## End-to-End Business Flow

A sales transaction starts as a quote draft, passes master data mapping validation to become a confirmed order, and then drives warehouse outbound fulfillment, cost settlement, and customer return reversals as needed:

```mermaid
stateDiagram-v2
    state "Quote Draft" as QuoteDraft
    state "Mapping Blocked" as Blocked
    state "Order Confirmed" as Confirmed
    state "Outbound Fulfillment" as Outbound
    state "Customer Return" as Return

    [*] --> QuoteDraft: Pick opp & SKU
    QuoteDraft --> Blocked: No partner map (409)
    Blocked --> QuoteDraft: Backfill & retry
    QuoteDraft --> Confirmed: Confirm order
    Confirmed --> Outbound: Deduct stock & COGS
    Outbound --> Return: Return & AR credit
```

## 1. Sales Overview & Entry

- **Who can do this**: Sales Coordinator, Sales Manager, or Super Administrator.
- **Where to go**: Workbench "App Directory" → "Supply Chain & Commerce" → "Sales Management".

![Sales Management overview page: central entry for sales quotes and order fulfillment](../images/en-US/sales-overview.png)

## 2. Creating a Sales Quote & 409 Missing Mapping Recovery

### 2.1 Create a Quote and Confirm the Order

- **Where to go**: Left menu "Sales Quotes".
- **What to click and fill**: Click "New Quote", enter the CRM Opportunity ID, legal entity code (such as `LE-PILOT-01`), and currency (such as `CNY`), then add quote lines (SKU, quantity, unit price). After saving, click "Confirm Order" in the list to convert it into a formal sales order.

![Sales Quotes ledger: displays quote number, customer partner, currency, total amount, and Confirm Order action](../images/en-US/sales-quote-list.png)

### 2.2 What to Do When You Hit HTTP 409 "Missing Customer Master Data Mapping"?

::: warning Why does the system block instead of allowing an unmapped order?
If a customer does not yet have an `ACTIVE` business partner mapping in the master data hub, forcing an order through would leave downstream Finance AR invoices with no valid partner owner, guaranteeing a reconciliation failure at month-end.
:::

Normally, creating a customer in CRM triggers automatic async sync to the master data hub. However, if you place an order within 1 second of creating the customer (before the async queue finishes delivery) or use an unsynced historical customer, clicking "Confirm Order" shows a clear, recoverable guidance dialog:

1. The system explicitly identifies the CRM customer ID missing a mapping;
2. If you have master data import permission, click **"Go to Backfill Mapping"** to jump directly to `/admin/master/source-mapping` with source domain `CRM`, type `CUSTOMER`, and the customer ID pre-filled;
3. After submitting the import, return to the quote and click "Confirm Order" again—the original quote converts smoothly into a formal sales order **without re-entering any quote lines**.

## 3. Sales Orders, Outbound Fulfillment & Customer Returns

- **Where to go**: Left menu "Sales Orders & Fulfillment".
- **What you see**: The list of confirmed sales orders (as shown, 6 `CONFIRMED` orders at `CNY 600.00` each). Click "Details" on a row to inspect fulfilled and returned quantities per line and execute two key actions:
  - **Outbound Delivery**: Enter the delivery quantity and a unique action key. The system coordinates with `omni-inventory` to deduct available stock and generate an outbound ledger entry at moving weighted average cost, while driving `omni-finance` to generate AR and revenue/COGS vouchers.
  - **Customer Return**: Reference the original outbound action ID to record a customer return, coordinating stock return-in and AR credit memo reversal in Finance.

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
