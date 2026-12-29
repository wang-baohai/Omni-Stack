# Sales Management Tutorial: Tax-Inclusive Quotes, Customer Mapping Backfill, Order Confirmation & Outbound Fulfillment

After winning a deal in CRM, the sales team's biggest fear is signing a contract yet being unable to place the order—or shipping goods without deducting inventory, or continuing to ship to a customer with overdue unpaid invoices. Omni-Stack **Sales Management** connects tax-inclusive quoting, customer master data mapping verification, four-layer risk-control order confirmation, inventory reservation and outbound delivery, customer returns, and Finance accounts receivable into a smooth closed loop.

After reading this tutorial, you will learn how to create a tax-inclusive sales quote from an opportunity, recover in one click when blocked by "customer not yet synced to the master data hub", and complete order confirmation, outbound delivery, and customer returns.

## Target Roles & Core Capabilities

- Target Roles: Sales Coordinator, Sales Manager, Order Fulfillment Specialist, Super Administrator (one-click customer mapping backfill requires master data import permission or coordination with a Master Data Administrator).
- Workspace Entry: My Workspace → Application Catalog → Supply Chain & Sales → Sales Management.

| Core Page | Primary Capabilities | Problem It Solves |
|---|---|---|
| Sales Overview | Centralizes quick entry cards for Sales Quotes and Sales Order Fulfillment | Daily starting point for sales and fulfillment teams |
| Sales Quotes | Links CRM opportunities, standard products (SKUs), active tax rates, and optional projects to create tax-inclusive quotes and confirm orders | Verifies customer master completeness at quote creation; automatically enforces legal-entity permission, partner admission, overdue AR blocking, and credit-limit freezing at order confirmation |
| Sales Orders & Fulfillment | Tracks confirmed order progress, executes inventory reservation/release, outbound delivery, and customer returns | Deducts available stock on shipment and feeds Finance cost posting automatically; returns goods to stock and proportionally releases customer credit limits on sales returns |

## End-to-End Business Flow

A sales transaction first checks customer master data mapping when creating a tax-inclusive quote, clears four risk-control guardrails and locks customer credit limits upon order confirmation, then coordinates with the warehouse for reservation, outbound delivery, or customer returns, while Finance automatically posts cost of sales from outbound records and pulls orders to issue AR invoices:

```mermaid
stateDiagram-v2
    state "Mapping Check" as MapCheck
    state "Missing Mapping Guide" as Blocked
    state "Quote Draft" as QuoteDraft
    state "Order Confirmed" as Confirmed
    state "Reserve & Outbound" as Outbound
    state "Customer Return" as Return

    [*] --> MapCheck: New tax-inclusive quote
    MapCheck --> Blocked: Customer lacks master data mapping
    Blocked --> MapCheck: One-click backfill & retry
    MapCheck --> QuoteDraft: Tax-inclusive quote & project attribution
    QuoteDraft --> Confirmed: Confirm order (4 guardrails + credit freeze)
    Confirmed --> Outbound: Warehouse reserve / release / outbound delivery
    Outbound --> Return: Return-in & credit limit unfreeze
```

## 1. Sales Overview & Entry

- Who Can Do It: Sales Coordinator, Sales Manager, or Super Administrator.
- Where to Enter: Workspace "Application Catalog" → "Supply Chain & Sales" → "Sales Management".

![Sales Management overview page: central entry for sales quotes and order fulfillment](../images/en-US/sales-overview.png)

## 2. Creating a Sales Quote & One-Click Customer Mapping Backfill

### 2.1 Create a Tax-Inclusive Quote and Confirm with Four Risk Guardrails

- Where to Enter: Left menu "Sales Quotes".
- What to Click and Fill: Click "New Quote", enter the CRM Opportunity ID, sales legal entity (such as LE-PILOT-01), and currency (such as CNY), then add quote lines (standard product SKU, quantity, unit price, auto-matched active tax rate, and optional project attribution).
- Confirm Order (Four Risk Guardrails): After saving the quote, click "Confirm Order". The system automatically verifies four checks in sequence:
  1. **Legal Entity Permission Check**: Confirms the current operator is authorized to sign orders under the target legal entity;
  2. **Partner Admission & Legal-Entity Binding**: Confirms in real time that the customer is not blacklisted, has completed admission activation, and is bound to the target sales legal entity;
  3. **Overdue Receivables Hard Block**: Checks Finance AR aging in real time and blocks the order immediately if the customer has overdue debt meeting blocking criteria, preventing bad debt from growing;
  4. **Synchronous Credit Limit Freeze**: Pre-checks and freezes the required credit limit for external customers (automatically compensating with an unfreeze if order confirmation fails mid-way).

![Sales Quotes ledger: displays quote number, customer partner, currency, total amount, and Confirm Order action](../images/en-US/sales-quote-list.png)

![New tax-inclusive sales quote dialog: enter CRM opportunity ID, legal entity, currency, SKU, optional project, and tax configuration](../images/en-US/sales-quote-create-dialog.png)

### 2.2 What to Do When You Hit the "Missing Customer Master Data Mapping" Block?

::: warning Why does the system block an unmapped customer during "Create Quote"?
If a customer does not yet have a valid business partner mapping in the master data hub, forcing an order through would leave downstream credit checks and Finance AR bills without an owning entity. Blocking immediately at quote submission catches the gap upfront instead of letting it surface during shipment or billing reconciliation.
:::

Normally, creating a customer in CRM syncs automatically to the master data hub. If you place an order immediately after creating a customer (before background sync finishes) or use an unsynced legacy customer, submitting the quote displays a clear one-click recovery prompt:

1. The prompt clearly identifies the customer ID missing a mapping;
2. If you hold master data import permission, click "Go to Backfill Mapping" to jump directly to Master Data "Source Mappings & Review" with the source system and customer ID pre-filled;
3. Confirm the import, then return to the quote page and resubmit to create the quote and confirm the order smoothly.

![Live block for missing customer master data mapping: the system rejects submission with a clear troubleshooting hint and one-click jump to Source Mappings](../images/en-US/sales-quote-409-mapping-guide.png)

## 3. Sales Orders, Reservation & Outbound Delivery, and Customer Returns

- Where to Enter: Left menu "Sales Orders & Fulfillment".
- What You See: The list of confirmed sales orders (such as the 6 confirmed orders shown, CNY 600.00 each). Click "Details" on any row to view reserved, fulfilled, and returned quantities per order line and perform three frequent actions:
  - **Inventory Reserve / Release**: Lock or release reserved stock for the product in the warehouse so hot-selling goods are not taken by other orders (reserving or releasing stock does not affect frozen credit limits);
  - **Outbound Delivery**: Enter the delivery quantity with a duplicate-prevention action key to deduct available warehouse stock in real time. Once posted by the warehouse, Finance automatically generates cost-of-sales vouchers, and AR accountants pull the order in one click under "Customer AR" to issue invoices;
  - **Customer Return**: Reference the original outbound record to log a customer return, return goods to the warehouse in real time, and proportionally release the order's frozen credit limit while Finance processes the red-ink receivable credit memo.
- Historical Open-Order Go-Live Import: During system cutover, authorized users can batch-import unshipped open sales orders from legacy systems into Finance's full-ledger opening balance reconciliation.

![Sales Orders & Fulfillment ledger: displays confirmed sales order numbers, customer partner, amounts, status, and detail drill-down](../images/en-US/sales-order-fulfillment.png)

After clicking "Details", order line items and fulfillment posting receipts expand below, allowing you to initiate outbound delivery and customer returns directly:

![Sales order line drill-down and inventory posting receipt: displays order lines, outbound/return entry actions, and linked inventory movement status](../images/en-US/sales-order-detail-drawer.png)

![Sales outbound delivery dialog: enter delivery quantity per order line with an idempotent action key to prevent duplicate stock deduction](../images/en-US/sales-order-fulfill-dialog.png)

![Customer return dialog: link the original posted outbound action ID to return stock and proportionally unfreeze credit limit](../images/en-US/sales-order-return-dialog.png)

- How to Recover from Failure:
  - When available inventory is insufficient, negative-stock overselling is strictly prohibited—check available stock in "Inventory Balance" first, or replenish via "Manufacturing Execution → Production Planning (MRP)" / "Procurement Execution" before shipping;
  - If you accidentally click the same outbound action twice, the idempotent action key automatically deduplicates the request—no duplicate stock deduction or duplicate AR invoice will occur.

## Under-the-Hood Portal

- Want to dive deeper into Sales' four-layer guardrails, credit freeze compensation, and O2C cross-module architecture? Read [Sales Fulfillment (O2C), Four Order Guardrails & Partner Credit Control](erp-sales-o2c-credit.en.md) and [ERP Architecture Panorama](erp-architecture-panorama.en.md).
- Want to compare the architectural trade-offs between Sales' strict blocking and Manufacturing's soft warning? Read [Two Philosophies for Missing Mappings & CLI Anti-Drift](mdm-fallback-and-guardrails.en.md).
- Next hands-on tutorial: read [Warehouse & Inventory Management Tutorial](usage-inventory.en.md).

<details>
<summary>Verification Environment, Data & Scope Notes</summary>

- Screenshots on this page were captured from a real local Docker omni-stack runtime (1440×900), with provenance receipts in docs/reference/evidence/erp-wiki-part1.json and docs/reference/evidence/erp-wiki-deep-2026.json.
- Examples show 6 real confirmed sales orders (CNY 600.00 each) generated in the pilot environment and the real 409 block response for unmapped Opportunity 5; actual business document numbers vary by runtime.

</details>
