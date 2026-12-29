# Finance Service (omni-finance) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | omni-finance / HTTP 8110 (internal governance 19910) |
| Java Package / API Prefix | com.omni.finance / /api/finance |
| Database / Tenant Table Prefix | omni_finance / fin_ (sys_mq_message is exempt from tenant interception) |
| Required Dependencies | platform, auth, base, master, workflow |
| MQ Capabilities | Consumes business posting events from procurement, inventory, sales, manufacturing, project, and HR; produces tax configuration publication and financial closing events |
| Audit & Security | Write endpoints declare @PreAuthorize + @OperLog; integrates XssConfigProvider SPI; tenant and ledger isolation |

## 2. Core Domain Model and Business-Finance Invariants

- Multi-Ledger and Master Reference Data: fin_ledger, fin_account (AccountController: /api/finance/accounts), fin_exchange_rate (MultiLedgerController: /api/finance/multibook/rates), fin_tax_configuration (TaxConfigurationController: /api/finance/tax/configurations).
- Immutable Vouchers and Reversal: fin_voucher and fin_voucher_line enforce debit-credit balance (totalDebit == totalCredit); posted vouchers are strictly forbidden from direct modification or physical deletion—corrections must generate a reversing voucher via /api/finance/voucher/{id}/reverse.
- Document-Driven Auto-Posting and Exception Replay: Domain events automatically generate vouchers based on posting rule versions and idempotency key sourceActionId; validation failures or late-arriving events for locked periods enter the fin_posting_exception queue for troubleshooting and idempotent replay.
- Three-Way Matching, AP/AR Settlement, and Bank Reconciliation: Purchase invoice three-way matching (zero-tolerance variance blocking and approved re-matching), supplier payments (integrated with Flowable approval), customer AR ledger and cash receipt clearing, bank statement import with automatic/manual cash flow matching, and external tax receipt reconciliation.
- Stocktake Variance Accounting and Period-End Closing: Stocktake variances are first posted to a suspense sub-ledger and reclassified upon approval; before period-end closing, the system runs automated sub-ledger to general-ledger reconciliation and open-item blocking checks, then generates immutable snapshots, trial balance, and the three primary financial statements while locking the period.

## 3. Permissions and Frontend Page Entry Points

- Permission root: finance (top-level overview finance:overview), organized into 3 secondary groups and 16 dedicated business pages, for 17 menu pages in total including the overview:
  - General Ledger & Accounting (finance:gl): finance:voucher, finance:exception, finance:closing, finance:stocktake, finance:account (finance:account:list / finance:account:manage).
  - AP/AR & Settlement (finance:ap-ar): finance:partner-finance, finance:credit-pool, finance:invoice-match, finance:supplier-payment, finance:ar, finance:payroll-payment, finance:project-finance.
  - Treasury & Tax (finance:treasury-tax): finance:bank-statement, finance:tax-receipt, finance:exchange-rate, finance:tax-config.
- Finance partners (finance:partner-finance) reuse the shared PartnerOverviewDrawer for master data and finance supplements. Payment terms, partner FX rates, and credit pools are covered in Section 5. finance:ar provides receivables and receipts as two tabs; cancelling a receipt has its own permission and failure-recovery flow. The authoritative menu definitions are [menu.ts](../omni-frontend/src/constants/menu.ts) and [router/index.ts](../omni-frontend/src/router/index.ts).

The screenshot below shows the finance service overview workbench, aggregating key metrics and menu entries for general ledger accounting, AR/AP settlement, and treasury/tax:

![Financial accounting and business-finance monitoring overview interface](images/en-US/finance-overview.png)

## 4. Related Documents

- For general conventions, see [Backend Patterns](backend-patterns.en.md), [API Contract](api-contract.en.md), [Workflow Engine](workflow.en.md), and [Partner MDM & Credit Control Architecture](design/partner-mdm-architecture.md).

## 5. BP-MDM-2026 Partner Payment Terms, Custom FX Rates, and Credit Control Pools

- Financial Parameter Foundation: Adds fin_payment_term (payment term templates), fin_partner_settlement_rule (ENTITY_DEFAULT → PARTNER_DEFAULT → PARTNER_ENTITY three-tier inheritance), and fin_partner_fx_rate (partner-specific FX rates taking precedence over fin_exchange_rate); fin_ar_invoice and fin_ar_balance add payment_term_code and due_date.
- Credit Engine and Option A Prepaid Buffer Policy: Adds fin_credit_pool, fin_credit_limit_request, fin_credit_ledger (append-only ledger with unique idempotency key source_action_id), fin_credit_invoice_alloc, and fin_credit_reconciliation_log. prepaid_balance acts solely as a credit availability buffer and does not offset fin_ar_balance.outstanding_amount; invoice occupation freezes/deducts prepaid into prepaid_occupied, receipt clearing restores prepaid proportionally, and credit notes reverse proportionally.
- Receipt Cancellation Rollback: Adds POST /api/finance/ar/receipt/{id}/cancel (finance:receipt:cancel) and GET /api/finance/ar/receipts, atomically rolling back AR allocation, invoking CreditControlService.rollbackOnReceiptCancel (RECEIPT_ROLLBACK, returning 409 on prepaid shortfall), and reversing the GL voucher.
- Row and Legal-Entity Data Permissions: Enables omni.service.data-scope.enabled: true with FinanceDataPermissionHandler and FinanceLegalEntityScopeAspect for fin_credit_pool, fin_credit_ledger, fin_credit_limit_request, fin_credit_reconciliation_log, fin_partner_settlement_rule, and fin_partner_fx_rate. Credit pools, ledgers, limit requests, and reconciliation logs include authorized legal entities plus the shared pool `*`. Limit requests also apply requester/organization scope, and reconciliation logs inherit scope through their pool. Settlement rules and partner FX rates use authorized legal entities only; partner FX never grants `*`. Restricted users can read tenant-level PARTNER_DEFAULT settlement rules (blank legal-entity code), but maintaining a rule requires unrestricted/tenant-level scope or an authorized target legal entity; otherwise the request returns 403. Controller @PreAuthorize and service-entry @ServiceDataScope (finance:payment-term:list, finance:payment-term:manage, finance:partner-fx:list, finance:partner-fx:manage, finance:partner-fx:import) resolve permissions for payment-term templates and rules and for partner FX query, maintenance, and import. Internal invoicing and overdue term resolution and posting FX lookup explicitly switch to system scope through FinanceSystemScope and restore the snapshot in finally; they do not inherit the operator's parameter-maintenance scope. These six tables do not imply a blanket guard for every other finance table or entry point.
- Scheduled Jobs and Approval: Registers XXL-JOB handlers creditReconciliationJobHandler (cross-tenant reconciliation) and creditTempLimitExpiryJobHandler (temporary limit expiry); credit limit requests route through omni-workflow (credit_limit) to the CREDIT_LIMIT_APPROVER role.
