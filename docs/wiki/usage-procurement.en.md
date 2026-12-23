# Procurement Full-Feature Visual Tutorial: From Purchase Requests to Orders, Receipts, and Assets

Procurement does not end the moment an order is filled out. Needs must go through rule matching and workflow approval, suppliers submit quotations online, buyers compare quotes to award an order and track fulfillment, and receiving verifies quantities, quality results, downstream inventory posting, and asset card creation. Following the complete end-to-end business mainline, this tutorial covers material preparation, approval routing, requisitions, RFQs and bid comparison, portal quotations, purchase orders, goods receipts, asset handoff, and permission boundaries in one guide.

You can read through the mainline once from start to finish, then return to the stage you handle. Every screenshot was captured live from the latest cloud console interface; screenshots of open forms illustrate entry fields only and do not substitute for submitted business outcomes.

## 1. Identify Entry Points, Roles, and the Goal

### 1.1 Enter Procurement from the Workspace

After signing in, click **My Workspace** to open an independent workspace tab, then open the procurement module in a new tab via the top **Applications** drawer, the application directory (Supply Chain & Production → Procurement Execution), or menu search. Once inside, the left menu and top search focus solely on the current procurement module; to switch to another application, switch back to the open workspace tab.

Procurement Execution includes seven standalone left-menu pages: **Procurement Overview, Material Catalog, Requisition Management, Requisition Approval Rules, RFQ & Comparison, Purchase Orders, and Goods Receipt Confirmation** (supplier return management is integrated at the bottom of the **Procurement Overview** page, while purchase contracts currently provide backend APIs with a standalone frontend menu pending). The category tree is maintained on the left side of the **Material Catalog** page rather than as a separate application; management entries such as **Requisition Approval Rules** are visible only to identities with administrative authorization.

### 1.2 Who Handles Each Stage

| Current Identity | Main Responsibilities | Check Before Starting |
|---|---|---|
| Applicant authorized for procurement requisitions | Create requisitions, track approvals, manage drafts | Current organization is correct; materials and approval rules are enabled |
| Approval candidate | Handle assigned tasks in Workspace **Pending Approvals** | Confirmed as a candidate for the current approval step |
| Buyer | Maintain materials, issue RFQs, compare and award, handle orders and receipts | Access to relevant menus and documents within own data scope |
| Procurement manager | Maintain approval routes, view procurement data within authorized departments | Administrative permission; target approval workflows are published |
| Supplier portal user | View RFQ invitations received by their company and submit quotations | Company is approved; portal account is linked to that company |

Ordinary employees do not automatically receive all procurement permissions simply by being able to sign in. An empty list, a missing menu, and an explicit access-denied prompt are three distinct situations; if records cannot be found, check the current identity, organization scope, and filter conditions first.

### 1.3 Mainline Example and End-to-End Flow

This tutorial follows a complete chain from the live capture environment: first configure a default all-category rule and an `IT_DEVICE`-specific rule in **Requisition Approval Rules** and run a rule match test; next, issue public inquiry **RFQ-1-1** from approved requisition **PR-1-1** (2 asset-managed units + 5 ordinary units, estimated total `1600.0000 CNY`), invite Huaxin Precision Manufacturing Co., Ltd. and Yuanqi New Materials Co., Ltd. to quote online, compare both supplier quotations (`1535.0000 CNY` vs `1610.0000 CNY`), award and generate a purchase order, and finally confirm goods receipt with passing quality to trigger inventory put-away and asset card creation.

## 2. Material Preparation: Define What Can Be Purchased

### 2.1 Query Materials and Maintain Categories

Buyers open **Material Catalog**. Select a node from the material category tree on the left, and search on the right by combining keyword, enabled status, and asset-managed flag; click Reset to clear filters. The material catalog is tenant-shared master data and does not need to be maintained separately by each buyer.

![Category tree and material list on the Material Catalog page](../images/en-US/procurement-material-category.png)

When adding or editing a category, verify the category code, name, sort order, and enabled status. Before deleting a category, clean up child categories and any material or rule references; before disabling a category, likewise check materials and approval routes currently using it.

### 2.2 Create, Edit, Disable, and Delete Materials

Click **New Material** and enter a unique code, name, enabled leaf category, and unit of measure. For materials that should automatically generate physical asset cards upon receipt, check **Include in Asset Management**; such materials must use `EA`, `PCS`, `UNIT`, or `SET` as their unit, and received quantities must be positive integers.

![New Material form: category, unit, and Include in Asset Management option](../images/en-US/procurement-material.png)

After saving, search by code to verify the record. If prompted for a duplicate code, choose another code; if prompted for a concurrent modification conflict, close the form, refresh the latest record, and save again.

## 3. Approval Routing: Decide Who Reviews Each Request

### 3.1 Inspect Rules and Coverage Health

Procurement managers open **Requisition Approval Rules**. Each rule binds an applicable category and amount range (inclusive lower bound, exclusive upper bound; leaving the upper bound blank means no upper limit) to a published procurement approval workflow version; under matching conditions, a specific-category rule takes precedence over the all-category default rule (`*`). The page also provides tenant-wide coverage integrity checks for enabled categories to prevent amount gaps or rule conflicts.

![Requisition approval rules list, coverage status, and matching test entry](../images/en-US/procurement-approval-route.png)

Adding or editing a rule uses a three-step wizard: Step 1 configures the rule name, applicable category, and amount range; Step 2 selects a published procurement approval workflow version and verifies its version number and publish time; Step 3 reviews the summary and enabled status before saving. Updating a rule affects only newly submitted requisitions and does not alter in-flight approval instances.

### 3.2 Test Rule Matching Before Submission

In the **Test a Sample** card at the top of the page, choose a specific category and enter an amount (for example `IT_DEVICE` and `1000.00`), then click **Test Match** to view the matched rule, approval workflow version, and approval node arrangement in real time. If no rule matches, rules conflict, or the workflow is unavailable, fix the rules before allowing requisition submissions.

![Desktop requisition approval rule matching test result](../images/en-US/procurement-tutorial-rule-match.png)

<details>
<summary>View the same rule matching test on phone and tablet</summary>

On narrow screens, form controls and matching results automatically stack vertically, and the approval chain summary wraps cleanly without horizontal squeezing.

![Mobile requisition approval rule matching test result](../images/en-US/procurement-tutorial-rule-match-mobile.png)

![Tablet requisition approval rule matching test result](../images/en-US/procurement-tutorial-rule-match-tablet.png)

</details>

## 4. Requisitions: Turn Needs into Approvable Requests

### 4.1 Search Requisitions and Inspect Details

Applicants or authorized users open **Requisition Management** and filter requisitions within their data scope by document number/title, status, and category.

![Requisition management list and status filters](../images/en-US/procurement-requisition.png)

Click **Details** to open the right drawer and verify document number, status, process instance, estimated total amount, and line items. The mainline requisition **PR-1-1** contains asset material `TEST-ASSET-S01` (2 units) and ordinary material `VAL-MAT-001` (5 units), totaling `1600.0000 CNY`, and has completed approval with status **Approved**.

![Requisition details: line items, estimated amount, and approved status](../images/en-US/procurement-requisition-detail.png)

### 4.2 Draft Editing, Approval Submission, and Exception Recovery

- **Save Draft and Submit**: A newly saved requisition remains in draft status and can be edited or deleted repeatedly; before submission, the system validates materials, positive quantities, non-negative estimated prices, and the applicable approval route. Once accepted, approval candidates handle the task in **My Workspace → Pending Approvals**; a rejected requisition must be edited and saved as a draft before starting a new submission round.
- **Startup Failure Recovery**: If workflow startup fails after submission acceptance, the failure status remains on the original requisition—never create a duplicate requisition. Restore workflow prerequisites and approval candidate configuration first, then run **Retry Startup** on the original document; if the demand is no longer needed, perform local cancellation only on documents explicitly marked as startup-failed.

## 5. RFQ Prerequisites and Supplier Portal Quotations

### 5.1 Verify Qualified Supplier Prerequisites

Before issuing an RFQ, invited suppliers must have passed onboarding approval in the SRM module, not be blacklisted, and be linked to a supplier portal account. When sending an RFQ, the system synchronously validates each supplier's Master legal-entity binding and blacklist status.

![RFQ prerequisite: approved supplier profile and status](../images/en-US/procurement-supplier-approved.png)

### 5.2 Online Quotation in the Supplier Portal

After the buyer creates and sends an RFQ from an approved requisition, invited suppliers sign in to the standalone supplier portal, open the **RFQ Quotations** tab, select the invitation addressed to their company (such as **RFQ-1-1**), verify materials, quantities, and quotation deadline, enter line-by-line unit prices, delivery lead days, remarks, and quote validity, and submit. Suppliers can view and respond only to invitations issued to their own company; quotations are strictly isolated between suppliers.

![Supplier portal RFQ quotation form and submitted version details](../images/en-US/procurement-portal-quote.png)

Before the deadline and while the RFQ is neither awarded nor cancelled, suppliers may submit updated quotation versions based on the latest version number; if a network timeout occurs during submission, refresh to verify the currently saved version and amounts before retrying rather than blindly changing prices and resubmitting.

## 6. Bid Comparison and Award: Turn Valid Quotations into Purchase Orders

In **RFQ & Comparison**, the buyer opens the comparison and award dialog for the RFQ to review each invited supplier's current valid quotation version, total amount, validity date, and line-level breakdown. The screenshot below shows live comparison of two supplier quotations received for **RFQ-1-1** (Huaxin Precision Manufacturing Co., Ltd. at `1535.0000 CNY` vs. Yuanqi New Materials Co., Ltd. at `1610.0000 CNY`).

![Supplier comparison and award: two-supplier valid quotation comparison and order details](../images/en-US/procurement-rfq.png)

After selecting the winning quotation, enter the order title, expected delivery date, receiving address, contact person, and contact phone, then confirm the award to automatically generate a purchase order. If prompted that the quotation version has changed, refresh the comparison table and re-verify before selecting.

## 7. Purchase Orders: Confirm Before Receiving Goods

Open **Purchase Orders** and search by keyword, status, and expected delivery date. Purchase orders currently support four sources:
- **RFQ Award (`RFQ_AWARD`)**: automatically generated from RFQ comparison and award;
- **Direct Purchase (`DIRECT`)**: authorized buyers can create purchase orders directly without a preceding RFQ;
- **Closed-Order Exchange Replacement (`REPLACEMENT`)**: automatically generated replacement draft order when initiating an exchange return against a closed purchase order (direct deletion is forbidden);
- **Open-Order Opening Import (`OPENING`)**: in-transit purchase orders imported during initial go-live opening setup.

When creating or confirming an order, the system synchronously checks the supplier's Master legal-entity binding and blacklist status, freezes the finance tax configuration snapshot, validates line-level project attribution `projectId`, and reserves financial budget. Open Details to inspect supplier, order amount, line items, and cumulative received quantities.

![Purchase order list and detail drawer](../images/en-US/procurement-purchase-order.png)

A draft enters the receivable stage after being sent and confirmed internally via **Confirm** by authorized staff; orders that will not receive additional goods after partial receipt can use **Close Order** to release remaining financial budget reservations. When multiple staff receive batches against the same order, a buyer sees only receipts within their own data scope, yet the order's cumulative received quantity always aggregates all confirmed receipts across the entire order—always rely on the latest order cumulative total to determine remaining receivable quantity.

## 8. Receiving and Quality Inspection: Received Quantity Does Not Equal Passed Quality

Open **Goods Receipt Confirmation**, select a confirmed or partially received purchase order, create a receipt draft, and confirm receipt. Quality options include **Pass**, **Fail**, and **Pending**: choose **Pending** when inspection results are not yet available, and have staff with independent quality-inspection permission (`procurement:goods-receipt:quality`) enter the final result on the original receipt line once testing finishes. In tenants with Separation of Duties (SoD) enabled, the operator confirming goods receipt and the operator submitting the quality conclusion must not be the same person.

![Goods receipt confirmation details: passing quality result and line items](../images/en-US/procurement-goods-receipt.png)

Fully received order, confirmed goods receipt, and passed quality inspection are three independent states that must be verified separately:
- Saving a draft does not reserve remaining order quantity; upon receipt confirmation, the server revalidates the cumulative total across the entire order to prevent concurrent over-receipt;
- Asset-managed material lines with **Pending** or **Fail** quality will not generate asset cards prematurely;
- Non-asset ordinary materials automatically trigger inventory posting after receipt confirmation and quality release, displaying inventory posting receipts (`StockPostingResults`) in receipt details and supplier return documents.

## 9. Assets After Receiving: Trace Every Card Back to Its Source

Procurement can operate independently; automatic downstream asset card creation exists only when the Asset Management module is also assembled in the project. Ordinary materials and lines with failed or pending quality never generate asset cards.

<!-- omni:modules:asset -->

When a goods receipt line meets all three conditions—**quality passed + material included in asset management + positive integer asset quantity**—the system asynchronously creates individual asset cards in the Asset Ledger via reliable messaging. Switch back to the workspace, open **Asset Management → Asset Ledger**, and inspect a procurement-sourced card to trace its source purchase order number (such as `PO-S01-ASSET`), goods receipt number (such as `GR-1-3`), and per-unit original value.

![Procurement-sourced asset card details: linked purchase order, goods receipt, and per-unit original value](../images/en-US/procurement-assets.png)

If asset cards do not appear immediately after confirming receipt, verify the material's asset flag, receipt confirmation status, final quality result, and quantity, then wait briefly and refresh; never manually create duplicate cards to impersonate procurement-sourced assets.

<!-- omni:modules:end -->

## 10. Procurement Overview and ERP Business-Finance Integration

### 10.1 Procurement Overview Dashboard

Users with overview permission open **Procurement Overview** to monitor in-approval requisitions, pending supplier quotations, active orders (sum of Sent, Confirmed, and Partially Received), unconfirmed receipt drafts, order status distribution, and currency-isolated confirmed purchase commitments, with spend analysis switchable across **Material Category / Supplier / Responsible Department**.

![Procurement overview: pending metrics, order status distribution, and spend analysis by currency](../images/en-US/procurement-overview.png)

Commitment amounts in different currencies are strictly isolated and never added together directly; the procurement module itself does not post accounting entries or issue payments—downstream inventory put-away, financial three-way matching, and supplier payments are handled by [Inventory & Warehouse Management Tutorial](usage-inventory.en.md) and [Finance & Month-End Closing Tutorial](usage-finance.en.md).

### 10.2 Integration with Master Data, Inventory, and Finance

```mermaid
flowchart LR
    MAT["Procurement Material Catalog"] -- "Auto Event Convergence" --> MDM["Master Data Standard SKU"]
    GR["Goods Receipt Confirmed"] -- "Ordinary Material" --> INV["Inventory Inspection Zone → QC Release to Available Bin"]
    GR -- "Asset Material" --> AST["Asset Ledger Auto-Creates Asset Cards"]
    GR -- "GRNI / AP Handoff" --> FIN["Finance 3-Way Match → Supplier Payment Approval"]
    PO["Purchase Order"] -- "Return / Direct PO / Project" --> RET["Supplier Return Credit / Project Cost Rollup"]
```

- **Automatic Material Sync to Master Data**: Creating or updating a procurement material automatically syncs via background reliable messaging to `omni-master` to generate standard SKU mappings (see [Master Data Governance Tutorial](usage-master.en.md)).
- **Direct Purchasing, Order Closing, Returns, and Project Attribution**: Supports authorized direct purchase orders, closing partially received orders, managing supplier returns at the bottom of **Procurement Overview** (refund returns or auto-generated `REPLACEMENT` orders for exchanges on closed orders), and binding `projectId` on order lines for project cost rollup. For purchase contract backend API boundaries, see [Procurement Execution Engineering Facts](../procurement.en.md).

## 11. Permission Boundaries and Common Failure Troubleshooting

### 11.1 Data Scope and Unauthorized Access Blocking

By default, buyers see only documents they own, senior managers view their authorized department and sub-departments, peers receive a genuinely empty list for others' documents, and ordinary employees without procurement authorization trigger a 403 access denied response when visiting procurement pages directly.

![Ordinary employee without procurement permission triggers 403 on requisition page](../images/en-US/procurement-tutorial-forbidden.png)

### 11.2 Recover Common Failures on the Original Document

| What Happened | Check First | Next Action |
|---|---|---|
| Category or material fails to save | Required fields, duplicate code, leaf category, data version | Fix per prompt; refresh on version conflict; clear dependencies before deleting referenced records |
| Requisition rejected before submission | Materials, positive quantity, organization, approval rule, and candidates | Complete prerequisites and resubmit on the original requisition |
| Requisition rejected by approver | Approval comments and line items needing adjustment | Edit and save as draft, then start a new submission round |
| Workflow startup fails after acceptance | Original startup status and whether workflow prerequisites recovered | Refresh to verify, then retry startup on the original document or cancel if no longer needed |
| RFQ cannot be sent | Requisition approved, supplier approved and not blacklisted, future deadline | Fix draft or supplier master data prerequisites, then resend |
| Cannot quote in supplier portal | Portal company association, invitation status, deadline, and RFQ status | Verify quotation using the right company account; contact procurement admin if unauthorized |
| Award fails or times out | Current quotation version, whether RFQ is already awarded, whether order exists | Refresh original RFQ and orders to verify outcome and avoid duplicate awards |
| Goods receipt confirmation fails | Latest whole-order cumulative total, remaining quantity, and document version | Refresh order and receipt to verify remaining quantity and prevent concurrent over-receipt |
| No asset cards after receipt | Material asset flag, receipt confirmed, quality passed, positive integer quantity | Wait for async consumption and refresh; keep the original document for investigation if persistent |
| Missing menu, empty list, or 403 | Current account, tenant, organization, and data scope | Check permissions and filters separately; never borrow an admin account to bypass business boundaries |

## Under-the-Hood Portal

- Want to understand how procurement goods receipts drive inventory weighted-average costing and financial three-way matching via Outbox and RocketMQ? Read [Document-Driven Auto-Posting & Period Closing](erp-auto-posting-closing.en.md) and [Hub-and-Spoke Event Convergence](mdm-event-sync-inbox.en.md).

<details>
<summary>Verification Environment, Data, and Boundary Notes</summary>

All 16 sets of four-language screenshots in this tutorial were captured via Playwright against a live local Docker runtime using the latest enterprise-blue light shell and standard viewports (desktop `1440×900`, plus rule-matching mobile `390×844` and tablet `1024×768`); controlled short-lived test sessions do not represent human CAPTCHA logins.

</details>
