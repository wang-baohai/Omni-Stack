# Finance & Month-End Closing Tutorial: General Ledger Vouchers, Three-Way Matching, AP/AR Settlement, Treasury & Tax, and Period Closing

The most painful root cause of month-end overtime reconciliation is the disconnect between operational documents and financial vouchers: the warehouse receives goods without finance knowing, a supplier invoice bills two extra units without being blocked, or someone overwrites a posted voucher directly and triggers an audit trail failure. Omni-Stack Finance (`finance`) adopts **document-driven auto-posting + immutable voucher reversal (red-ink offset) + zero-tolerance three-way matching + automated reconciliation & period locking**, organizing 14 core pages cleanly under 3 secondary groups.

After reading this tutorial, you will walk through the complete business-to-finance closed loop from general ledger fundamentals, procurement AP three-way matching and payment, sales AR collection, and bank/tax reconciliation to trial balance and month-end period locking.

## Target Roles & Core Capabilities

- **Target Roles**: General Ledger Accountant, AP/AR Accountant, Cashier, Tax Specialist, Finance Manager, Super Administrator (the three secondary menu groups are isolated by least-privilege role permissions).
- **Workbench Entry**: `My Workspace → App Catalog → Finance & Tax → Finance Management`.

| Secondary Navigation Group | Included Core Pages | Core Capabilities & Internal Control Boundaries |
|---|---|---|
| General Ledger & Accounting (`finance:gl`) | Voucher Management, Posting Exceptions, Stocktake Variance Accounting, Chart of Accounts, Period Closing & Statements | Immutable auto-posting, red-ink reversal, idempotent exception replay, trial balance & period locking |
| Payables & Receivables (`finance:ap-ar`) | AP Three-Way Matching, Supplier Payments, Customer AR, Project Expense Payments, Payroll Payments | Zero-tolerance procurement 3-way matching, approved disbursements & cross-module AP/AR write-offs |
| Treasury & Tax (`finance:treasury-tax`) | Bank Statements, Tax Receipts & Reconciliation, Exchange Rates, Tax Configuration | Line-by-line bank reconciliation, tax receipt traceability, rate snapshots & tax version governance |

## End-to-End Business Flow

Upstream operational documents trigger the auto-posting engine to generate immutable vouchers (while exceptions land in a queue for resolution and replay), then flow sequentially through AP/AR settlement, bank/tax reconciliation, and month-end period locking:

```mermaid
flowchart LR
    BIZ["Business Events<br/>PO/SO/Mfg/Proj/HR"] --> AUTO["Auto-Posting Engine<br/>Check rules & period"]
    AUTO -- "Balanced" --> VOUCHER["Immutable GL Voucher<br/>Reversal-only fixes"]
    AUTO -- "Config / Lock error" --> EX["Exception Queue<br/>Idempotent replay"]
    VOUCHER --> APAR["AP / AR Settlement<br/>3-Way Match / Pay"]
    APAR --> BANK["Treasury & Tax<br/>Bank / Tax Recon"]
    BANK --> CLOSE["Period-End Closing<br/>Recon → Lock Period"]
```

## 1. Finance Overview & Three-Group Navigation

- **Who can use it**: GL Accountant, AP/AR Accountant, Cashier, Finance Manager, or Super Admin (each specialized role sees only its authorized groups under least-privilege access).
- **Where to enter**: Workspace "App Catalog" → "Finance & Tax" → "Finance Management".

![Finance Overview Page: Displays current-period voucher count, posting exception count, and quick entry cards for the three groups](../images/en-US/finance-overview.png)

## 2. General Ledger & Accounting (`finance:gl`)

### 2.1 Voucher Management & Reversal

- **Where to enter**: General Ledger & Accounting → "Voucher Management".
- **What you see**: GL vouchers automatically generated across all business domains (as shown, 65 `POSTED` vouchers from domains such as `MANUFACTURING`, `PAYROLL`, and `PROJECT_REVENUE`, with strict debit-credit balance). Posted vouchers can never be edited or deleted; to correct an error, click "Reverse" to generate an offsetting reversal voucher.

![GL Voucher Management Page: Query immutable vouchers by period and source domain, inspect balanced debit/credit amounts, and trigger reversals](../images/en-US/finance-voucher-detail.png)

### 2.2 Posting Exception Queue & Idempotent Replay

When a business event fails to post due to a missing account, unregistered exchange rate, or locked accounting period, it is never silently dropped; instead, it lands in the "Posting Exceptions" queue. Once the configuration is fixed, click "Retry" to idempotently replay the original action key and generate the voucher.

![Posting Exception Queue Page: Displays failed source domain, error code, retry count, and one-click replay button](../images/en-US/finance-posting-exception.png)

### 2.3 Stocktake Variance Accounting & Chart of Accounts

- **Stocktake Variance Accounting**: Receives pending inventory surplus/shortage subledger entries pushed from warehouse stocktakes, submits them for approval, and reclassifies them to profit & loss based on approved reasons.
- **Chart of Accounts**: Maintains creation and enable/disable lifecycle for the 5 major GL account categories (see [Master & Reference Data Governance Tutorial](usage-master.en.md)).

![Stocktake Variance Accounting Page: Displays pending stocktake subledger items and approval/reclassification entry](../images/en-US/finance-stocktake-accounting.png)

### 2.4 Trial Balance, Financial Statements & Period Closing Lock

- **Where to enter**: General Ledger & Accounting → "Period Closing & Statements".
- **How to operate**: Enter the accounting period (such as `2026-11` or `2026-12`), verify the Trial Balance, Balance Sheet / Income Statement, and Subledger-to-GL reconciliation items (confirming zero open blockers), and then execute period closing. Closing generates an immutable snapshot and locks the period to prevent late documents from altering historical statements.

![Period Closing & Statements Page: Provides trial balance, financial statements, subledger reconciliation, and month-end period lock controls](../images/en-US/finance-closing-statements.png)

## 3. Payables & Receivables (`finance:ap-ar`)

### 3.1 Procurement AP Invoice Three-Way Matching

- **Goal**: Strictly compare quantities and amounts across the Purchase Order (PO), qualified Goods Receipt (GR), and Supplier Invoice. Zero-tolerance checks intercept over-billed or over-priced invoices into the variance queue; only after review, adjustment, and re-matching does the system clear GR/IR accruals and create a formal payable.

![AP Invoice Three-Way Matching Page: Displays the three-way variance queue and approval/re-match entry](../images/en-US/finance-invoice-match.png)

### 3.2 Supplier Payment Approval & Cashier Confirmation

Matched AP bills initiate a payment draft here → submit for Flowable payment approval → once approved, the cashier records the bank account, bank receipt number, and payment date to confirm disbursement, automatically generating cash-outflow records and bank reconciliation candidate transactions.

![Supplier Payment Page: Displays payment order state machine, approval progress, and cashier confirmation entry](../images/en-US/finance-supplier-payment.png)

### 3.3 Customer Accounts Receivable (AR)

Tracks the original amount, collected amount, credit memo offsets, and open balance of every sales invoice, supporting receipt write-off and linking to bank cash-inflow records.

![Customer AR Ledger: Displays partner original receivable amount, collected amount, offsets, and open balance](../images/en-US/finance-ar-ledger.png)

### 3.4 Project Expense Payments & Payroll Payments

Respectively receive project advance/reimbursement payment approvals pushed from `omni-project` and payroll batch payment approvals & bank disbursements handed over from `omni-hr`.

![Project Finance & Payment Page: Handles project advances, reimbursements, and payment approvals](../images/en-US/finance-project-finance.png)

![Payroll Payment Page: Handles HR payroll batch approvals, bank disbursements, and voucher linkage](../images/en-US/finance-payroll-payment.png)

## 4. Treasury & Tax (`finance:treasury-tax`)

- **Bank Statements**: Import bank CSV statement batches and match line-by-line against system customer receipts and supplier payments/refunds; unmatched or discrepant lines are surfaced directly as month-end closing blockers.
- **Tax Receipts & Reconciliation**: Reconcile issuance/verification receipts and red-ink reversal records from external tax platforms; for exchange rates and tax configuration versioning, see [Master & Reference Data Governance Tutorial](usage-master.en.md).

![Bank Statements Page: Displays statement batches, unmatched lines, and cash candidate matching](../images/en-US/finance-bank-statement.png)

![Tax Receipts & Reconciliation Page: Reconciles input/output tax receipts and posting status](../images/en-US/finance-tax-receipt.png)

## Under the Hood

- Want to understand why vouchers are immutable and how three-way matching and period locking prevent distributed accounting drift? Read [Document-Driven Auto-Posting & Period Closing Principles](erp-auto-posting-closing.en.md).
- Next hands-on tutorials: Read [Project Management Tutorial](usage-project.en.md) and [Human Resources Tutorial](usage-hr.en.md).

<details>
<summary>Verification Environment, Data & Scope Notes</summary>

- All 12 finance UI screenshots on this page were captured from a live local Docker `omni-stack` runtime (`1440×900`), with provenance evidence stored in `docs/reference/evidence/erp-wiki-part2.json`.
- Examples are based on real pilot ledger data (65 posted vouchers, 1 posting exception, 3 AR open balances, 3 supplier payments, and 2 bank statement batches).

</details>
