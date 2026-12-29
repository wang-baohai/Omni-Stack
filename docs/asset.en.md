# Fixed Asset Engineering Facts & Runtime Boundaries

> This document maintains the current active service boundaries, 6 core business tables, permissions and data scopes, asset stocktake and finance write-off integration, physical asset opening import, and API contracts of omni-asset; the Chinese version is the single source of truth. Original MVP design decisions and historical records are preserved in [Asset Design Baseline](design/asset-design.en.md), and daily UI operations are documented in [Fixed Asset Usage Tutorial](wiki/usage-asset.en.md).

---

## 1. Service and Persistence Boundaries

| Item | Current Value |
|---|---|
| Maven Module / Service Name | omni-asset |
| Business Port / Management Port | 8107 / 19907 |
| XXL-JOB Executor | omni-asset / 9907 |
| Database | omni_asset (migrations 0001, 0003–0005) |
| Gateway Route | `/api/asset/**` → lb://omni-asset (no StripPrefix) |
| Approval Runtime | Standalone omni-workflow (forbidden to add Flowable or omni-common-workflow) |
| Shared Libraries | omni-common-service, omni-common-core, omni-common, omni-common-mybatis, omni-common-redis, omni-common-operlog, omni-common-job, omni-common-mqlog |

### 1.1 Hard Constraints and Security Boundaries

- TenantLine Scope: Intercepts only `ast_*` tables; sys_mq_message must be excluded from tenant interception so the Outbox relay can scan across all tenants.
- Data Permission (DataScope):
  - Asset management views (ledger / allocation / transfer / disposal / stocktake) are filtered by owner_user_id / owner_unit_id;
  - "My Assets", personal acceptance (accept), and return (return) strictly bind to current_user_id;
  - Transfer (ast_transfer), disposal (ast_disposal), and stocktake (ast_stocktake) child rows inherit visibility via ast_asset; never append owner SQL to child tables that lack owner columns.
- Atomic Occupancy Lock: Transfer and disposal share the atomic active_operation_type / active_operation_id occupancy columns on ast_asset; approval cancellation or rejection must restore previous_asset_status and clear occupancy within the same transaction.
- Monetary Transmission Standard: All monetary JSON fields such as purchaseAmount, residualValue, and asset event prices must be transmitted as decimal strings and must never be transported as JSON numbers.

---

## 2. Data Model (6 `ast_*` Tables + Outbox / Inbox)

| Table Name | Source Migration | Responsibility |
|---|---|---|
| ast_asset | 0001 | Fixed asset card ledger (including procurement provenance, status, custodian, owner, atomic occupancy lock, purchase/residual value) |
| ast_asset_event | 0001 | Immutable full-lifecycle asset event stream (receipt, allocation, acceptance, return, transfer, disposal, stocktake, opening) |
| ast_transfer | 0001 | Asset transfer orders and approval workflow bindings |
| ast_disposal | 0001 | Asset scrap/disposal orders and approval workflow bindings |
| ast_event_inbox | 0001 | Idempotent consumer inbox for procurement goods receipt events and workflow completion events |
| ast_stocktake | 0003 / 0004 | Fixed asset stocktake orders, surplus/loss conclusions, and linked financial write-off voucher number (voucher_id) |

---

## 3. Core Business Flows and Active Capabilities

1. Automatic Asset Card Creation from Procurement Receipt (Dual Idempotency):
   - Batch-creates asset cards only when a receipt event line satisfies qualityStatus = PASS && assetManaged = true with an exact positive integer assetQuantity;
   - Inbox event ID plus source receipt line/unit sequence provide dual idempotency to prevent duplicate card creation on redelivery.
2. Physical Asset Opening Ledger Setup (0005-asset-opening):
   - Supports importing existing physical asset cards via POST /api/asset/asset/opening (requires asset:asset:opening permission);
   - Validates legal-entity validity in omni-master via AssetOpeningMasterClient, and exposes internal endpoint GET /api/internal/asset/opening-cards/{id} (InternalAssetOpeningController) for finance fixed-asset opening posting and book-to-physical reconciliation.
3. Acceptance, Return, Transfer, and Disposal:
   - After an asset administrator allocates an asset, the custodian confirms acceptance or initiates return under "My Assets";
   - Transfer (ASSET_TRANSFER) and disposal (ASSET_DISPOSAL) go through omni-workflow approval and are protected by atomic mutual exclusion via active_operation_type/id, preventing concurrent transfer and disposal on the same asset.
4. Fixed Asset Stocktake and Finance Write-Off Integration (0003 / 0004):
   - Complete fixed asset stocktake closed loop is implemented (creating stocktakes, recording count results, confirming loss write-offs, and querying details);
   - After confirming a stocktake loss, synchronously triggers omni-finance via FinanceAssetClient to generate an asset stocktake loss write-off voucher and writes the voucher reference back to ast_stocktake; the frontend provides StocktakeDialog.vue and src/api/asset-stocktake.ts.

The screenshot below shows the fixed asset card ledger interface for inspecting asset statuses and custodians and triggering stocktake, transfer, and disposal workflows:

![Fixed asset card ledger management interface](images/en-US/asset-ledger.png)

---

## 4. API Endpoint Overview (37 External + 2 Internal)

| Controller | Path Prefix and Responsibility |
|---|---|
| AssetOverviewController | `/api/asset/overview/**` — Asset overview statistics and distributions |
| AssetController | `/api/asset/asset/**` — Asset ledger, details, event history, allocation, accept/return, opening setup POST /opening |
| AssetTransferController | `/api/asset/transfer/**` — Transfer order creation, approval submission, withdrawal, query |
| AssetDisposalController | `/api/asset/disposal/**` — Disposal order creation, approval submission, withdrawal, query |
| AssetStocktakeController | `/api/asset/stocktake/**` — 4 stocktake endpoints (list, create, record/confirm stocktake conclusion, finance write-off integration) |
| AssetOptionsController | `/api/asset/options/**` — Asset owner/custodian/approval model options |
| InternalAssetOpeningController (internal) | GET /api/internal/asset/opening-cards/{id} — Allows omni-finance to reconcile physical asset opening cards |
| InternalProcurementBackfillController (internal) | Supports procurement backfill and internal provenance reconciliation |

---

## 5. Frontend Entry Points and Source Navigation

- Frontend pages are located under omni-frontend/src/views/asset/ (Overview, Asset Ledger with stocktake dialog StocktakeDialog.vue, My Assets, Asset Transfers, Asset Disposals), with API definitions in `src/api/asset*.ts` (including asset-stocktake.ts).
- For source entry points, see [Source Map](reference/source-map.en.md); for complete UI operations and screenshots, see [Fixed Asset Usage Tutorial](wiki/usage-asset.en.md).
