# Full Asset Management Visual Tutorial: Managing an Asset from Stock-in to Retirement

The Asset Management module tracks physical enterprise assets — such as computers, instruments, and office equipment — from stock-in card creation, allocation and acceptance, routine maintenance, and cross-user transfers all the way through scrap or discard retirement, solving everyday problems of unknown equipment ownership, mismatched purchase receipts and ledgers, double allocation during repair or transfer, and untraceable disposals. Start by clarifying who currently uses the item before handling approval and physical handover so the steps do not get mixed together.

### Who Uses It, Core Capabilities, and Entry Point

After entering “My Workspace” from the official home page, open a standalone Asset tab via “Application Catalog → Manufacturing & Projects → Asset Management” (or the top-bar “Applications” drawer). Once inside, the left sidebar (Asset Overview, Asset Ledger, Asset Transfer, Asset Disposal) and the top-bar search focus exclusively on the Asset module; switch back to the original workspace tab to open another application.

| Role | What the person mainly views and does |
| --- | --- |
| Asset administrator | Views the tenant ledger, performs manual stock-in or verifies procurement-generated cards, allocates assets, sends items for repair, and initiates and completes transfers or disposals |
| Asset manager | Manages assets within authorized departments; whether a specific request can be approved depends on the actual pending task received in the workspace |
| Asset user | Views personal equipment in “My Assets”, confirms acceptance, and returns items; cannot maintain all assets on behalf of an administrator |

::: tip Permission Boundary Tip
Holding the Asset Manager role does not mean you can handle everyone’s approval tasks; conversely, having a single pending task does not grant management access to the entire Asset module. When a menu or button is missing, check both your current account identity and the asset’s status first.
:::

```mermaid
flowchart LR
    IN["Procurement Auto-Card<br/>or Manual Stock-in"] --> STOCK["In-Stock Ledger<br/>Ready to Allocate"]
    STOCK --> USE["Allocate & Accept<br/>Returnable to Stock"]
    USE --> MAINT["Send & Return Repair<br/>Keep Original User"]
    USE --> TRANS["Transfer & Handover<br/>Update User & Location"]
    STOCK --> DISP["Disposal & Confirm<br/>Scrap or Discard"]
    USE --> DISP
```

## 1. Use the Overview to Spot Issues, Then Inspect Details in the Ledger

Open “Asset Overview” to check counts by status and original asset values aggregated independently by currency, then switch the asset distribution by status, category, department, or location. This helps you quickly spot anomalies such as a backlog of items pending acceptance or equipment not yet returned from repair. You can refresh the dashboard after completing business actions, though final status should always be verified against the ledger and order details.

![Asset Overview: counts by status, original value, and multi-dimensional distribution](../images/en-US/asset-overview.png)

## 2. Search Assets, Trace Sources, and Review History in the Ledger

Open “Asset Ledger” to search by asset number or name, combined with filters for status, controlled category, managing department, and location. “Reset” clears all filters, and the bottom pagination controls let you switch pages and page size.

![Asset Ledger: keywords, controlled filters, pagination, and action entries](../images/en-US/asset-ledger.png)

Click “Details” on any asset to view its basic information, current user/department, original value, procurement source, and complete change history in the right-hand drawer. The screenshot below uses the manual demo asset **ThinkPad X1 Carbon R&D Office Laptop** as an example, recording the full trail of “Created → In Stock → Pending Acceptance → In Use”.

![Manual asset details: basic data, usage relationship, and complete change history](../images/en-US/asset-detail.png)

## 3. How Asset Cards Appear After Purchase Receipt

After a goods receipt is confirmed and passes quality inspection, physical items meeting asset management criteria (`assetManaged=true` and a positive integer quantity) automatically generate individual asset cards via reliable messaging. Open “Details” on a procurement-sourced card to verify the linked purchase order (such as `PO-S01-ASSET`), goods receipt (such as `GR-1-3`), and unit amount.

![Procurement-sourced asset: details preserve real order, receipt source, and amount](../images/en-US/procurement-assets.png)

If no card appears after receipt confirmation, check your search filters first and return to the goods receipt to verify quality status, asset-managed flag, and quantity. Do not repeatedly create manual cards for the same physical items, and do not attempt to delete cards that already have a procurement source or business history.

## 4. How to Manually Stock In and Edit Assets Without a Procurement Source

For scenarios such as recording existing stock equipment, click “Manual Stock-in” in the top-right corner of the ledger and fill in the name, controlled category, specification, brand/model, purchase date, original value (a plain numeric string such as `9800.00`), currency, location, and responsible administrator (which auto-fills the managing department). You may optionally link an approved supplier, warranty expiry date, and expected service life.

![Manual Stock-in: fill in asset data, controlled category, amount, and administrator ownership](../images/en-US/asset-create-dialog.png)

After saving, the system automatically generates an asset number with an initial status of “In Stock”. In-stock manual cards support “Edit” to modify basic details (without directly changing physical location or user). If you encounter a concurrent modification conflict prompt, close the dialog, refresh, and re-verify before saving. Only manual in-stock cards with no usage history or active operations may be deleted; physical equipment already put into use must exit through the formal disposal process.

## 5. Allocation, Personal Acceptance, Return, and Repair

### 5.1 Administrator Allocates an In-Stock Asset

In the ledger, click “Allocate” on an “In Stock” asset, select the target user, verify the auto-filled department, add remarks if needed, and submit. After allocation, the asset enters “Pending Acceptance”, which does not mean the user has physically received it. To hand an in-use device to someone else, return it to stock first or run the transfer workflow.

![Allocation form: select the target user and verify the auto-filled department](../images/en-US/asset-allocate-dialog.png)

### 5.2 User Confirms Acceptance or Returns in “My Assets”

The assigned user switches to the “My Assets” tab, clicks “Accept Asset” on the pending acceptance record, and verifies the asset number to move the asset into “In Use”. If the user decides not to take it before acceptance, it can also be returned directly to stock. After physically handing back an in-use device, click “Return” to put it back in stock. Administrators cannot confirm acceptance on behalf of the user.

![My Assets: shows In Use and Return entry after personal acceptance](../images/en-US/asset-my-in-use.png)

Once returned, the asset goes back to “In Stock” and disappears from the pending list in “My Assets”. An empty list means there are no pending or matching assets under your name for the current filters, not data loss; an administrator can still trace the full history in the tenant ledger.

![My Assets empty state example: clean prompt after return or when no pending records exist](../images/en-US/asset-my-returned.png)

### 5.3 Send for Repair and Return from Repair

When an in-use device needs repair, an administrator can click “Send for Repair” in the ledger. The asset enters “Under Repair”, locking out allocation, transfer, and disposal actions. Once repair is finished and the device is handed back, click “Return from Repair” to restore the asset to “In Use” while keeping its original user and department assignment.

## 6. Asset Transfer: Complete Physical Handover After Approval

Open “Asset Transfer”, click “Start Transfer”, select an available asset not occupied by another request, and specify the target user, target department, target location, and reason. After submission, the asset enters “Transferring” and is atomically occupied to prevent concurrent conflicts. The approver checks the original usage relationship and target proposal in “My Workspace → Pending Approvals” before approving or rejecting.

![Asset Transfer list: centrally view completed, rejected, and other transfer requests](../images/en-US/asset-transfer-approval.png)

- **Approval Passed & Physical Handover**: After approval passes, the administrator must confirm that the physical item has arrived at the new location and recipient, then return to “Asset Transfer” and execute “Complete Handover”. Once completed, the request becomes “Completed” and the asset updates to the target user, department, and location (for example, sample **AT-1-1** transferred from `HQ-F3-DEV` to `HQ-F4-QA`).

![Completed transfer details: AT-1-1 approved and physical handover completed](../images/en-US/asset-transfer-completed.png)

- **Approval Rejected or Process Cancelled**: If approval is rejected (such as sample **AT-1-2**) or a started workflow is legitimately cancelled, the target proposal does not take effect, and the asset automatically restores its pre-request state and releases occupancy in the same transaction.

![Rejected transfer details: AT-1-2 restores original usage relationship after rejection](../images/en-US/asset-transfer-rejected.png)

## 7. Asset Disposal: Distinguish Discard, Scrap, and Final Confirmation

Open “Asset Disposal”, click “Start Disposal”, select an eligible asset, choose the disposal type (Discard `DISCARD` or Scrap `SCRAP`), and enter the reason, residual value, and disposal method. After submission, the asset enters “Pending Disposal” with occupancy locked, awaiting review by the approver in workspace pending tasks.

![Asset Disposal list: view scrap and discard disposal request statuses](../images/en-US/asset-disposal-approval.png)

Approval does not mean physical disposal is finished. After confirming that the item has been collected, dismantled, or handed over as agreed, the administrator must click “Complete Disposal” on the original request so the asset enters the irreversible terminal state “Discarded” or “Scrapped” (for example, sample **AD-1-1** scrapped with residual value `150.00`). If rejected or cancelled, the asset automatically restores its previous usage state and releases occupancy.

![Completed scrap disposal details: AD-1-1 residual value, disposal method, and terminal record](../images/en-US/asset-disposal-completed.png)

### Safe Retry When the Start Result Needs Confirmation

If submitting a transfer or disposal encounters an uncertain workflow start result (`workflowStartStatus=PENDING`), never create a duplicate request. Refresh the original request first to verify its details and candidate prerequisites; once prerequisites are restored, execute “Retry Start” on the original row. Only perform local cancellation when the page explicitly indicates start failure (`START_FAILED`) and provides a cancel entry.

## 8. Permission Boundaries and Common Troubleshooting

A regular user without management permissions who navigates directly to management pages such as “Asset Transfer” will encounter a 403 access denied error and should return to “My Assets” to handle personal records.

![Management access denied: regular user accessing Asset Transfer triggers 403](../images/en-US/asset-management-forbidden.png)

| Situation | What to check first | What to do next |
| --- | --- | --- |
| Newly allocated device is missing in My Assets | Whether you are the assigned recipient and whether residual filters remain | Refresh and reset filters; ask an administrator to verify the current user |
| Record disappeared after returning an item | Whether the asset has already returned to In Stock | Ask an administrator to search by asset number in Asset Ledger for current status and history |
| Allocate, Edit, or Delete button is missing | Current role, asset status, procurement source, and active operations | Follow actions allowed for the current state instead of forcing deletion |
| Approved, but still shows Transferring / Pending Disposal | Whether physical handover or final disposal confirmation has been completed | Verify the physical item, then click Complete Handover / Complete Disposal on the original request |
| Prompt says asset is occupied by another request | Whether an unfinished transfer or disposal request exists | Finish the original request first; never start two occupying operations simultaneously |
| Prompt says start result needs confirmation after submission | Whether the original request already has a process instance and whether approver role scope is configured | Complete candidate scope configuration and retry the original request instead of creating a duplicate |
| List is empty or returns 403 | Current account role, department scope, and filter conditions | Switch to an entry you are authorized to use or contact an authorized administrator to verify |

## 9. Controlled Dictionary Categories, Asset Stocktake, and Financial Depreciation Integration

```mermaid
flowchart LR
    DICT["Dictionaries & Codes<br/>asset_category"] --> LEDGER["Asset Ledger<br/>Controlled Category UI"]
    LEDGER --> STK["Asset Stocktake<br/>Surplus / Deficit Check"]
    STK --> FIN["Finance Fixed Assets<br/>Depreciation & P&L"]
```

- **Controlled Dictionary for Asset Categories**: The “Category Code” in both the Asset Ledger list filter and the create/edit form has been unified into a controlled dropdown (consuming the `asset_category` dictionary while retaining read-only echo for legacy codes), eliminating free-text drift. To add a new category, simply maintain it under “Platform & Governance → Dictionaries & Codes” and refresh the cache.

![Asset Ledger controlled category dictionary filter and stocktake entry](../images/en-US/asset-category-dict-select.png)

- **Full Fixed Asset Stocktake Flow (`StocktakeDialog`)**: Click “Asset Stocktake” in “Asset Ledger” to initiate a stocktake order and record matched, surplus, or deficit findings. After confirming a deficit write-off, the system coordinates with `omni-finance` via `FinanceAssetClient` to automatically generate a fixed-asset deficit write-off voucher and write back the voucher number.
- **Physical Asset Opening Balance Setup**: For existing equipment at initial go-live, in addition to ad-hoc “Manual Stock-in”, administrators with the `asset:asset:opening` permission can batch-import opening asset cards while validating `omni-master` legal entity validity (see [Asset Engineering Facts](../asset.en.md) and [Finance & Month-End Closing Tutorial](usage-finance.en.md)).

## Under-the-Hood Portal

- Want to understand why asset categories stay in “Dictionaries & Codes” while the asset ledger remains in the business domain? Read [Three-Tier Authority Boundaries](mdm-authority-boundaries.en.md).

<details>
<summary>Verification Boundaries and Screenshot Notes</summary>

- All 15 sets of four-language screenshots in this tutorial were captured via Playwright at standard `1440×900` in the new shell against a real local Docker runtime, showing live states of the asset ledger, procurement-sourced cards, `AT-1-1` / `AT-1-2` transfers, and `AD-1-1` disposal.
- Controlled short-lived test sessions do not represent human captcha login; in actual use, replace them with real business objects you are authorized to handle in your current tenant.

</details>
