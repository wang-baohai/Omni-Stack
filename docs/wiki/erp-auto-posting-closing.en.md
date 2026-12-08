# Document-Driven Auto-Posting: From GR Accrual & Three-Way Match to Month-End Period Lock

This article breaks down `omni-finance`'s **document-event-driven auto-posting engine, zero-tolerance three-way matching, and immutable-voucher month-end period lock**, addressing core pain points of traditional accounting: error-prone manual voucher entry at month-end, premature payments on over-billed or over-shipped purchases, tampered historical vouchers, and late documents corrupting published statements.

## 1. How General Ledger Vouchers "Grow" Automatically From Business Documents

In traditional software, after business operators finish their transactions, accountants have to manually key hundreds of documents into journal vouchers at month-end—which is not only slow, but notoriously prone to account and amount mistakes. In Omni-Stack's `omni-finance`, **95% of general ledger vouchers are never typed by hand; they "grow" automatically from business events carrying a unique `sourceActionId` across procurement, inventory, sales, manufacturing, project, and HR according to posting rules**.

When a business event enters the posting rule engine, the system automatically validates rule version, accounting period status, and debit-credit balance: compliant documents persist directly as immutable `POSTED` vouchers; missing accounts, missing FX rates, or locked periods isolate the event into `fin_posting_exception` for investigation and original-key replay; corrections always go through `/voucher/{id}/reverse` to issue red-ink reversals; and month-end closes with subledger-to-GL reconciliation, trial balance verification, and period locking:

```mermaid
flowchart LR
    EV["Business Event<br/>Unique idempotency key"] --> RULE["Posting Rule Engine<br/>Check version & period"]
    RULE -- "Open & balanced" --> POST["Immutable Voucher<br/>Status: POSTED"]
    RULE -- "Missing acct / locked" --> EX["Exception Queue<br/>Replay with same key"]
    POST -- "Error found" --> REV["Red-Ink Reversal<br/>Never edit original"]
    POST --> CLOSE["Month-End Close<br/>Trial balance & lock"]
```

## 2. Three Most Common Financial Design Traps

### 1. Why Are Accounting Vouchers Strictly Forbidden from `UPDATE`?
- **Intuitive trap**: If a voucher amount is wrong, why not just open the form, edit it, and hit save?
- **Engineering solution**: Accounting laws and internal audit controls require **every posted entry to remain permanently traceable**. In `omni-finance`, once a voucher is `POSTED`, it becomes an immutable fact; corrections must invoke the reversal endpoint to generate a red-ink voucher with opposite debits and credits, followed by a new positive voucher from the corrected business document. Any auditor can reconstruct the complete audit trail at a glance.

### 2. Why Does Procurement Invoicing Enforce Zero-Tolerance Three-Way Matching?
- Suppose the warehouse received 6 units (`GR`), the purchase order was for 10 units (`PO`), and the supplier sends an invoice for 8 units (`Invoice`).
- If you only check against the PO (8 ≤ 10), finance ends up prepaying for 2 units that never arrived! During three-way matching, `omni-finance` strictly compares quantities and unit prices across `PO / GR / Invoice`. Any excess quantity or price immediately routes to the exception variance queue; only after approval and `rematch` against the original document does the system reverse the GR accrual and book formal accounts payable.

### 3. Why Perform Subledger-to-GL Reconciliation and Period Locking Before Month-End Close?
- If November's statements have already been sent to the CEO, and on December 5th a late backdated November event writes directly into November, last month's income statement silently changes!
- Before closing, `omni-finance` runs automated reconciliation checks (unmatched bank transactions, unresolved posting exceptions, and pending stocktake items all block closing). Once closed, the period is locked and an immutable financial statement snapshot is frozen; any late-arriving events are routed to `fin_posting_exception` so finance can replay them into the next open period.

## 3. Hands-On Walkthrough

To see step-by-step screenshots of general ledger vouchers, posting exception replay, three-way matching, bank reconciliation, and period-end closing, read the [Finance & Month-End Closing Tutorial](usage-finance.en.md).
