# Sales Service (omni-sales) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | omni-sales / HTTP 8111 (internal governance 19911) |
| Java Package / API Prefix | com.omni.sales / /api/sales |
| Database / Tenant Table Prefix | omni_sales / sal_ (sys_mq_message is exempt from tenant interception) |
| Required Dependencies | platform, auth, base, crm, master, inventory, finance |
| Cross-Service Interactions | Zero Outbox business event emission; consumes only 3 upstream read-only projection topics (master data / finance tax configuration, etc.); all interactions with inventory reservation/outbound/sales return, master data partner validation, and finance overdue & credit freeze use synchronous OpenFeign; financial AR billing is actively pulled by omni-finance via internal API from sales fulfillment records |
| Audit & Security | Write endpoints declare @PreAuthorize + @OperLog; integrates XssConfigProvider SPI; enables TenantLine (`sal_*`), omni.service.data-scope.enabled=false (no row-level data permission interception; governed by functional permissions, legal-entity permissions, and business guards) |

## 2. Core Domain Flows and Failure Recovery Contracts

- Tax-Inclusive Quote and Project Attribution: Supports creating tax-inclusive sales quotes (sal_quote, freezing tax rate snapshots from erp_tax_configuration_projection) referencing CRM opportunities/customers, target legal entities, standard SKUs, and optional line-level project_id, and generating formal sales orders (sal_order) upon confirmation.
- Strict Master Data Mapping Check and Recoverable HTTP 409 Guidance (Triggered at Quote Creation): Strictly verifies at createQuote() (during quote creation, not order conversion) that the CRM customer has an ACTIVE trading partner mapping in omni-master; if missing, the backend returns HTTP 409 with structured error code `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<sourceId>`, and the frontend quote page displays a dialog guiding the user with a one-click jump to pre-filled /admin/master/source-mapping to backfill the mapping, after which the quote can be resubmitted.
- Inventory Reservation/Release, Shipment Outbound, and Sales Return: After order confirmation, invokes omni-inventory via synchronous Feign to perform inventory reservation, release, shipment outbound (sal_fulfillment), and customer sales returns keyed by the original outbound action ID; outbound cost vouchers are driven asynchronously by omni-inventory via Outbox to finance, while sales AR billing and credit-memo AR are actively pulled by omni-finance and integrated with tax receipts—the sales service never pushes AR automatically via Outbox.
- Opening Import of Open Sales Orders (0007): Supports importing historical open sales orders via POST /api/sales/order/opening (requires sales:order:opening permission), included in finance full-ledger opening cutover reconciliation.

## 3. BP-MDM-2026 Four-Layer Order Guards and Credit Freeze Integration

1. Legal-Entity Access Guard: Both createQuote() and confirmQuote() strictly verify the current user's authorization for the target legal entity (no pilot bypass);
2. Partner Admission and Legal-Entity Binding Guard: On order conversion, synchronously calls omni-master to verify the partner is not blacklisted, is approved, is active, and has a valid binding to the target legal entity;
3. Hard Overdue AR Block: Before order conversion, verifies via omni-finance that the customer has no overdue receivables triggering the order-blocking policy;
4. Synchronous Credit Freeze, Rollback Compensation, and Sales Return Unfreeze:
   - For external partners (isInternal != 1), confirmQuote() calls omni-finance with the quote-scoped deterministic idempotency key SO_FREEZE:Q{quoteId}:{confirmRequestId} to perform credit pre-check and freeze, marks sal_order.credit_frozen = 1, and registers a local transaction rollback compensation unfreeze via TransactionSynchronization;
   - Credit release is invoked only in FulfillmentServiceImpl.returnGoods() (when credit_frozen == 1) with SO_RETURN_UNFREEZE:{orderId}:{actionId}; inventory reservation (reserve) never triggers unfreeze.

## 4. Permissions and Frontend Entry Points

- Permission root: sales (including sales:order:opening for opening import).
- Dedicated frontend route pages: sales:overview (Sales Overview), sales:quote (Sales Quotes), sales:order (Sales Orders & Fulfillment).

The screenshot below shows the sales management overview interface, summarizing entry points for quotations, sales orders, and fulfillment progress:

![Sales management overview interface](images/en-US/sales-overview.png)

## 5. Related Documents

- For master data mapping and partner credit control, see [Master Data Governance Specification](design/mdm-governance.md) and [Partner MDM & Credit Control Architecture](design/partner-mdm-architecture.md); for upstream CRM flows, see [CRM Domain Documentation](crm.en.md); for daily UI operations, see [Sales Management Usage Tutorial](wiki/usage-sales.en.md).
