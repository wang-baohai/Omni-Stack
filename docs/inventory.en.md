# Inventory Service (`omni-inventory`) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | `omni-inventory` / HTTP `8109` (internal governance `19909`) |
| Java Package / API Prefix | `com.omni.inventory` / `/api/inventory` |
| Database / Tenant Table Prefix | `omni_inventory` / `inv_` (`sys_mq_message` is exempt from tenant interception) |
| Required Dependencies | `platform`, `auth`, `base`, `master` |
| MQ Capabilities | Producer `inventory-domain-event` (Transactional Outbox); consumer integrates with procurement receipts, sales reservation/outbound, and manufacturing material issue/completion events |
| Audit & Security | Write endpoints declare `@PreAuthorize` + `@OperLog`; integrates `XssConfigProvider` SPI; tenant isolation |

## 2. Core Domain Model and Invariants

- **Warehouse and Location Reference Data**: `inv_warehouse` and `inv_location`, exposed via `WarehouseController` (`GET/POST/PUT /api/inventory/warehouses` and `/locations`) as governed endpoints with a dedicated frontend menu `inventory:warehouse`.
- **Inventory Balance and Moving Weighted Average Cost**: `inv_balance` distinguishes available (`availableQty`), pending inspection (`pendingQty`), reserved (`reservedQty`), and rejected (`rejectedQty`) quantities along with inventory amount and moving weighted average unit cost; every balance mutation must be accompanied by an immutable movement ledger entry in `inv_movement` (carrying idempotency key `sourceActionId`).
- **No Negative Inventory**: Outbound and reservation operations enforce row-level locking and available quantity validation to prevent overselling, strictly forbidding negative available stock.
- **Stocktake and Variance Handling**: `inv_stocktake` records physical count vs. book variance; upon confirmation, it generates stocktake movement entries and emits an event to the finance domain (`fin_stocktake_pending`) for approval and reclassification.
- **Numeric Precision**: All quantity, unit price, and monetary amount fields use `DECIMAL` in the database and are transported as decimal strings in JSON APIs.

## 3. Permissions and Frontend Entry Points

- Permission root: `inventory`.
- Dedicated frontend route pages: `inventory:overview` (Inventory Overview), `inventory:balance` (Inventory Balance), `inventory:stocktake` (Stocktake), `inventory:receipt-status` (Receipt Posting Status), `inventory:warehouse` (Warehouses & Locations, API permissions `inventory:warehouse:list` / `inventory:warehouse:manage`).

## 4. Related Documents

- For general development conventions, see [Backend Patterns](backend-patterns.en.md) and [API Contract](api-contract.en.md); for MQ Transactional Outbox rules, see [MQ Reliability](mq-reliability.en.md).
