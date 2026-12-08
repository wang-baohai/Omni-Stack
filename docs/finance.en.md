# Finance Service (`omni-finance`) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | `omni-finance` / HTTP `8110` (internal governance `19910`) |
| Java Package / API Prefix | `com.omni.finance` / `/api/finance` |
| Database / Tenant Table Prefix | `omni_finance` / `fin_` (`sys_mq_message` is exempt from tenant interception) |
| Required Dependencies | `platform`, `auth`, `base`, `master`, `workflow` |
| MQ Capabilities | Consumes business posting events from procurement, inventory, sales, manufacturing, project, and HR; produces tax configuration publication and financial closing events |
| Audit & Security | Write endpoints declare `@PreAuthorize` + `@OperLog`; integrates `XssConfigProvider` SPI; tenant and ledger isolation |

## 2. Core Domain Model and Business-Finance Invariants

- **Multi-Ledger and Master Reference Data**: `fin_ledger`, `fin_account` (`AccountController`: `/api/finance/accounts`), `fin_exchange_rate` (`MultiLedgerController`: `/api/finance/multibook/rates`), `fin_tax_configuration` (`TaxConfigurationController`: `/api/finance/tax/configurations`).
- **Immutable Vouchers and Reversal**: `fin_voucher` and `fin_voucher_line` enforce debit-credit balance (`totalDebit == totalCredit`); posted vouchers are strictly forbidden from direct modification or physical deletion—corrections must generate a reversing voucher via `/api/finance/voucher/{id}/reverse`.
- **Document-Driven Auto-Posting and Exception Replay**: Domain events automatically generate vouchers based on posting rule versions and idempotency key `sourceActionId`; validation failures or late-arriving events for locked periods enter the `fin_posting_exception` queue for troubleshooting and idempotent replay.
- **Three-Way Matching, AP/AR Settlement, and Bank Reconciliation**: Purchase invoice three-way matching (zero-tolerance variance blocking and approved re-matching), supplier payments (integrated with Flowable approval), customer AR ledger and cash receipt clearing, bank statement import with automatic/manual cash flow matching, and external tax receipt reconciliation.
- **Stocktake Variance Accounting and Period-End Closing**: Stocktake variances are first posted to a suspense sub-ledger and reclassified upon approval; before period-end closing, the system runs automated sub-ledger to general-ledger reconciliation and open-item blocking checks, then generates immutable snapshots, trial balance, and the three primary financial statements while locking the period.

## 3. Permissions and Three-Group Frontend Entry Points

- Permission root: `finance` (top-level overview `finance:overview`), organized into 3 secondary groups and 14 dedicated business pages:
  - **General Ledger & Accounting (`finance:gl`)**: `finance:voucher`, `finance:exception`, `finance:closing`, `finance:stocktake`, `finance:account` (`finance:account:list` / `finance:account:manage`).
  - **AP/AR & Settlement (`finance:ap-ar`)**: `finance:invoice-match`, `finance:supplier-payment`, `finance:ar`, `finance:payroll-payment`, `finance:project-finance`.
  - **Treasury & Tax (`finance:treasury-tax`)**: `finance:bank-statement`, `finance:tax-receipt`, `finance:exchange-rate`, `finance:tax-config`.

## 4. Related Documents

- For general conventions, see [Backend Patterns](backend-patterns.en.md), [API Contract](api-contract.en.md), and [Workflow Engine](workflow.en.md).
