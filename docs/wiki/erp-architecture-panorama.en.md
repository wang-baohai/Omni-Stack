# Cross-Module ERP Business-Finance Panorama: Seven Services, Three Collaboration Paths, and Their Evidence Boundaries

> This article is an architecture guide, not proof that the current chain has been executed end-to-end or completed business acceptance. For current facts, see [Master Data](usage-master.en.md), [Inventory](usage-inventory.en.md), [Sales](usage-sales.en.md), [Manufacturing](usage-manufacturing.en.md), [Finance](usage-finance.en.md), [Project](usage-project.en.md), [HR](usage-hr.en.md), and [Core Flows](../core-flows.en.md); unverified legacy paths are not filled in as facts here.

## 1. Each of the Seven Services Owns Its Own Data

| Service | Database | Current Implementation Boundary |
|---|---|---|
| `omni-master` | `omni_master` | Unified business partners, SKUs, legal entities, source mappings, partner governance, and events; [Facts](../master.en.md) |
| `omni-inventory` | `omni_inventory` | Receipts/issues/balances, reservation/issue, returns, transfers, stocktakes, internal APIs, and inventory change events; [Facts](../inventory.en.md) |
| `omni-finance` | `omni_finance` | Vouchers, AP/AR, settlement, period closing, automatic posting results, and finance events; [Facts](../finance.en.md) |
| `omni-sales` | `omni_sales` | Quotations, orders, reservation/delivery/return fulfillment, and result consumption; [Facts](../sales.en.md) |
| `omni-manufacturing` | `omni_manufacturing` | Production manufacturing documents and execution; the catalog currently does not register an executor `appName`, business `handler`, or MQ producer/consumer for it; [Facts](../manufacturing.en.md) |
| `omni-project` | `omni_project` | Projects and tasks, finance delegation, and permission boundaries; [Facts](../project.en.md) |
| `omni-hr` | `omni_hr` | HR and payroll foundations, consuming Workflow events; the catalog currently does not register a business MQ producer for it; [Facts](../hr.en.md) |

The links above point to the corresponding module fact documents (synchronized from the Chinese source of truth); when generating a pruned project, the CLI removes rows for unselected modules or degrades them to plain text. Business facts in a pruned project are governed solely by the modules actually retained in that project.

The seven databases are managed by [MigrationTargetCatalog](../../omni-backend/omni-db-migrator/src/main/java/com/omni/dbmigrator/migration/MigrationTargetCatalog.java). Each service has local transactions only within its own database; there is no evidence that cross-database calls share a single transaction or that any single unique idempotency key guarantees every step executes exactly once.

## 2. Three Verifiable Boundaries First

```mermaid
flowchart LR
    CRM["CRM Customer Events"] --> INBOX["MasterSourceSyncConsumer<br/>md_sync_inbox"]
    INBOX --> MDM["omni-master<br/>importSources"]
    MDM --> OUT["Partner Event Outbox"]
    INV["Inventory Reserve / Issue / Return"] -->|Internal Call| INVDB["omni_inventory<br/>Local Inventory Tx"]
    INVDB --> EVT["inventory.stock-movement.confirmed.v1<br/>inventory.supplier-return.confirmed.v1"]
    EVT --> FIN["FinanceStockMovementConsumer<br/>FinanceSupplierReturnConsumer"]
    FIN --> RESULT["finance.posting.result.v1"]
```

1. **Master Data Convergence**: `MasterSourceSyncServiceImpl.syncSourceEvent` sets the service identity inside a local transaction, first writes `md_sync_inbox` (unique on `(tenant_id,event_id)`), and then invokes `importSources` to create a master record or route it to manual review; duplicate keys are skipped, exceptions roll back, and the identity is cleared in `finally`. Inbound failure and business rejection are not the same outcome.
2. **Inventory to Finance**: Inventory stock-movement and supplier-return events are processed by Finance consumers, and Finance publishes posting results; CRM does not call Finance directly to generate accounts receivable. Event names, envelopes, idempotent Inbox tables, and failure retries must be verified against the respective domain source code and tests.
3. **Master Data to Downstream**: `MasterDomainEventPublisher` writes to the Outbox within the local business transaction and `mqRelayHandler` delivers asynchronously; at-least-once delivery does not mean downstream processing has already finished. Sales, Finance, and other consumers handle consumption and retries independently, and behavior on missing mappings varies by domain entry point.

## 3. Four Commonly Misstated Points

| Pitfall | How It Should Be Stated |
|---|---|
| All JSON numbers are strings | Only specific monetary fields in Finance and Asset explicitly require decimal strings; this cannot be generalized to all quantities, ordinary IDs, or every API. Verify request DTOs, database column types, and serialization rules item by item. |
| Every cross-domain write uses Outbox | There are synchronous internal calls as well as Outbox, domain events, and result events; enqueueing, delivery, consumption, and accounting each have separate states. Outbox uses a local transaction to guarantee enqueue atomicity, not immediate delivery upon commit. |
| Stock and vouchers can be freely edited | Immutability and red-ink reversals for movements/posted vouchers, stocktake variances, and cancel/restore flows each have their own state machines; the current Finance data-permission fix covers six tables and cannot be overstated as all tables being protected. |
| `sourceActionId` is a universal key for everything | Specific idempotency keys, Inbox unique constraints, tenant scoping, and aggregate ownership are defined per domain; one name cannot describe every call, nor can we claim that replaying a hundred times is identical under all faults and concurrency conditions. |

## 4. Continue Reading by Topic

- [Auto-Posting and Month-End Closing](erp-auto-posting-closing.en.md): First distinguish business events, posting results, vouchers, and exception replay; Finance capability scope is governed by [Finance Facts](../finance.en.md), and pruned projects without this module do not include these capabilities.
- [Inventory Valuation](erp-inventory-valuation.en.md): Distinguish the accounting boundaries of inventory quantity/amount from verified behavior; do not extrapolate from design vision that exact cost algorithms cover every scenario.
- [Manufacturing, Project, and HR](erp-mfg-project-hr-integration.en.md): Distinguish general financial aggregation capabilities from currently implemented domain integration entry points; modules without a producer must not be drawn as emitting events.
- For UI operations, see [Master Data](usage-master.en.md), [Sales](usage-sales.en.md), [Inventory](usage-inventory.en.md), [Manufacturing](usage-manufacturing.en.md), and [Finance](usage-finance.en.md); the presence of tutorial screenshots and menus does not equal end-to-end acceptance.
