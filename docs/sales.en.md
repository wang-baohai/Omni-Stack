# Sales Service (`omni-sales`) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | `omni-sales` / HTTP `8111` (internal governance `19911`) |
| Java Package / API Prefix | `com.omni.sales` / `/api/sales` |
| Database / Tenant Table Prefix | `omni_sales` / `sal_` (`sys_mq_message` is exempt from tenant interception) |
| Required Dependencies | `platform`, `auth`, `base`, `crm`, `master`, `inventory`, `finance` |
| Cross-Service Interactions | Resolves master data partner and SKU mappings via Feign; coordinates inventory reservation/outbound and financial AR via Outbox MQ |
| Audit & Security | Write endpoints declare `@PreAuthorize` + `@OperLog`; integrates `XssConfigProvider` SPI; tenant isolation |

## 2. Core Domain Flows and Failure Recovery Contracts

- **Quote-to-Order Conversion**: Supports creating sales quotes (`sal_quote`) referencing CRM opportunities/customers, pilot legal entities, and standard SKUs, and generating formal sales orders (`sal_order`) upon confirmation.
- **Strict Master Data Mapping Check and Recoverable HTTP 409 Guidance**: When converting a quote to an order, the backend strictly verifies that the CRM customer has an `ACTIVE` partner mapping in `omni-master`; if missing, it returns HTTP 409 with structured error code `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<sourceId>`. The frontend quote page displays a dialog guiding the user with a one-click jump to pre-filled `/admin/master/source-mapping` to backfill the mapping, after which retrying the same quote succeeds.
- **Fulfillment Outbound and Sales Return**: Order confirmation drives inventory reservation and shipment outbound (`sal_fulfillment`), supports customer sales returns keyed by the original outbound action ID, and synchronously triggers financial AR billing and credit reversals.

## 3. Permissions and Frontend Entry Points

- Permission root: `sales`.
- Dedicated frontend route pages: `sales:overview` (Sales Overview), `sales:quote` (Sales Quotes), `sales:order` (Sales Orders & Fulfillment).

## 4. Related Documents

- For master data mapping and event sync boundaries, see [Master Data Governance Specification](design/mdm-governance.md); for upstream CRM flows, see [CRM Domain Documentation](crm.en.md).
