# 6. AP/AR Settlement, Zero-Tolerance Three-Way Match, Credit Pools & Bank/Tax Reconciliation

If the general-ledger engine is the "heart" of Finance, then AP/AR settlement (finance:ap-ar) and treasury & tax (finance:treasury-tax) are the "arteries" connecting external customers, suppliers, banks, and tax authorities. This chapter explains omni-finance's zero-tolerance three-way AP matching, three-tier inherited settlement terms & partner-specific FX rates, credit control pools (Option A prepaid buffer & same-transaction AR receipt cancellation rollback), six-table legal-entity data permission isolation, and bank/tax reconciliation loop.

## 1. Accounts Payable: Zero-Tolerance Three-Way Match & Audited Rematch

The most common source of procurement leakage is a supplier invoicing a few extra units or quietly bumping unit prices above the qualified receipt while Finance books payment without verification. omni-finance enforces a zero-tolerance PO (Purchase Order) / GR (Qualified Goods Receipt) / Invoice three-way match:

```mermaid
flowchart LR
    INV["Supplier Invoice Entry"] --> MATCH{"Zero-Tolerance Three-Way Match<br/>PO / GR / Invoice qty & unit price"}
    MATCH -- "Exact match" --> AP["Clear GR/IR accrual<br/>Post formal AP + GL voucher"]
    MATCH -- "Qty or price variance" --> EX["Route to variance exception queue<br/>fin_invoice_exception (OPEN)"]
    EX -- "Enter audit ref & correction reason, rematch" --> MATCH
    AP --> PAY["Supplier Payment Flowable Approval<br/>Cashier confirms payout → Bank candidate line"]
```

- Invoices that trigger any variance are never booked silently; they stop in fin_invoice_exception. Finance must provide an audit reference number and correction reason, verify PO line quantities and tax-excluded unit prices, and run an idempotent rematch on the original invoice. Only after matching passes does the system clear GR/IR accrual and release the invoice to "Supplier Payment" for Flowable approval and disbursement.

![AP invoice three-way match variance correction and rematch dialog: requiring audit reference, reason, and line quantity/price verification](../images/en-US/finance-invoice-match-rematch-dialog.png)

## 2. Three-Tier Inherited Settlement Rules & Partner-Specific FX Rates

To support multi-entity, multi-currency group settlement, omni-finance establishes two structured parameter foundations under BP-MDM-2026:

1. Three-tier inherited settlement rules (fin_partner_settlement_rule): Maintains tenant-level payment-term templates (fin_payment_term, such as NET30, EOM+15). When invoicing calculates AR terms and due_date, resolution strictly falls back in three priority tiers: PARTNER_ENTITY (legal entity + partner override) → PARTNER_DEFAULT (partner default) → ENTITY_DEFAULT (legal entity / tenant default).
2. Partner-specific FX rates (fin_partner_fx_rate): Maintains contracted exchange rates per legal entity and partner, taking precedence over general multi-ledger FX rates (fin_exchange_rate). The screen also surfaces partner overdue AR summaries—exceeding thresholds directly triggers omni-sales's confirmQuote() hard order block.

![Partner finance, settlement terms, and FX rate screen: managing payment terms, three-tier inherited settlement rules, and partner-specific FX rates](../images/en-US/finance-partner-finance.png)

## 3. Partner Credit Pools, Option A Prepaid Buffer & AR Receipt Cancellation Rollback

### 1. Pool Structure & Append-Only Ledger
- Dedicated legal-entity pools & group shared pools (`*`): Credit pools (fin_credit_pool) can be created per partner or partner group, unifying fixed credit limits, deposits/collateral, temporary credit limits (governed by the dedicated credit_temp_limit_approval / credit_limit workflow), and prepaid balances.
- Immutable credit ledger (fin_credit_ledger): Every freeze (SO_FREEZE), return unfreeze (SO_RETURN_UNFREEZE), invoice occupation, receipt release, and cancellation rollback (RECEIPT_ROLLBACK) is written append-only with unique idempotency key source_action_id—historical snapshots are never overwritten.
- Dual scheduled governance jobs: Backed by XXL-JOB tasks creditReconciliationJobHandler (cross-tenant daily credit-balance reconciliation and discrepancy logging) and creditTempLimitExpiryJobHandler (automatic reclamation of expired temporary limits).

![Partner credit-pool temporary limit request dialog: specifying adjustment type, increment amount, expiry timestamp, and reason to start approval](../images/en-US/finance-credit-temp-limit-dialog.png)

### 2. Option A Prepaid Buffer & Same-Transaction Receipt Cancellation Rollback
- Option A accounting semantics: prepaid_balance acts strictly as an available-credit buffer and does NOT directly reduce fin_ar_balance.outstanding_amount. Invoice occupation freezes/draws from prepaid balance first (recording prepaid_occupied), receipt clearing restores prepaid proportionally, and credit memos reverse proportionally.
- AR receipt cancellation rollback (POST /api/finance/ar/receipt/{id}/cancel): When an erroneous receipt must be voided, Finance cancels and confirms it from the AR "Receipts" tab. Within a single local transaction, the backend completes three atomic steps: restores AR open balance, calls CreditControlService.rollbackOnReceiptCancel to append a RECEIPT_ROLLBACK credit ledger entry (blocking with 409 if prepaid balance is insufficient), and reverses the linked GL voucher.

![AR receipt cancellation and three-way rollback confirmation dialog: rolling back AR clearing, credit occupation, and GL voucher in one transaction](../images/en-US/finance-ar-receipt-cancel-dialog.png)

### 3. Six-Table Row-Level & Legal-Entity Data Permission Isolation
omni-finance enables omni.service.data-scope.enabled: true, applying fine-grained isolation via FinanceDataPermissionHandler + FinanceLegalEntityScopeAspect across 6 sensitive governance tables:
- 4 credit-control tables (fin_credit_pool, fin_credit_ledger, fin_credit_limit_request, fin_credit_reconciliation_log): Filtered by authorized legal entities plus shared pool `*` (limit requests intersect with applicant/org scope; reconciliation logs inherit via their credit pool).
- 2 parameter tables (fin_partner_settlement_rule, fin_partner_fx_rate): Filtered by authorized legal entities (partner FX does not open `*`; settlement rules grant restricted users read-only visibility into PARTNER_DEFAULT). Internal invoicing and posting conversions explicitly enter system scope via FinanceSystemScope and restore the snapshot in finally.

## 4. Treasury & Tax: Bank Statements and Tax Receipt Closure

- Bank statements (BankController): Validates bank account bindings against partners/legal entities, imports bank CSV statement batches, and matches lines 1-to-1 against system receipt/payment candidates; unmatched lines act directly as month-end closing blockers.
- Tax configurations & receipts (TaxConfigurationController / TaxReceiptController): Published tax configurations sync to Procurement and Sales read-only projections; external tax invoice receipts undergo verification, batch reconciliation, and credit recovery/deduction posting.

![Bank statement reconciliation view: matching bank statement lines one-by-one against system cash candidate flows](../images/en-US/finance-bank-statement.png)

## Further Reading

- Previous: [5. General Ledger: Auto-Posting, Immutable Vouchers, Opening Cutover & Period Closing](erp-auto-posting-closing.en.md)
- Next: [7. Project Accounting: WBS, Management-Basis Timesheets & HMAC Four-Layer Profitability Trimming](erp-project-profitability.en.md)
- Daily Operations: [Finance & Period Closing Tutorial](usage-finance.en.md) · Engineering Truth: [Finance Service Spec](../finance.en.md)
