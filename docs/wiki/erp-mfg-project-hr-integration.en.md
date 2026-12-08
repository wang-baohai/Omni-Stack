# Manufacturing MRP, Work Order Costing & Cross-Domain Rollup for Projects and HR

This article explains the core mechanisms by which Omni-Stack's **Manufacturing (`manufacturing`), Project (`project`), and HR (`hr`)** domains roll up costs into the financial general ledger in a loosely coupled way—achieving fine-grained accounting down to every routing operation, labor hour, and employee payslip while preventing direct database coupling to finance or retroactive tampering of historical data.

## 1. Why Loosely Coupled Cross-Domain Cost Rollup Matters

If "Procurement → Inventory → Sales → Finance" is the skeleton of a trading enterprise, then **Manufacturing, Project, and HR** are the capillaries that bring cost accounting down to the granularity of "every routing operation, every logged labor hour, and every employee's payroll." These three domains share one architectural challenge: **each must keep its own operational ledger accurate while rolling seamlessly into the financial general ledger—without tangling the microservices into a tightly coupled ball of mud.**

To achieve this, Omni-Stack lets each of the three domains finish its own operational aggregation (work-order WIP, project profitability ledger, and SHA-256-frozen payroll batches), then flows results one-way into `omni-finance`'s general ledger via standard voucher events and disbursement approval flows—keeping service boundaries sharp while letting every cent be drilled down by voucher number:

```mermaid
flowchart LR
    MFG["Work Order Execution<br/>Materials & labor hours"] --> WIP["WIP Cost Rollup<br/>FG transfer / scrap P&L"]
    PRJ["Project Ledger<br/>Timesheets & expenses"] --> PROFIT["Profitability View<br/>Drill down by voucher"]
    HR["HR Payroll Run<br/>Frozen SHA-256 batch"] --> PAY["Payroll Disbursement<br/>Approval & GL voucher"]
    WIP --> GL["General Ledger<br/>omni-finance"]
    PROFIT --> GL
    PAY --> GL
```

## 2. Three Design Highlights of Cross-Domain Cost Rollup

### 1. Manufacturing Work Orders: Pin Materials, Labor, and Scrap Directly to Each Work Order
- When a work order issues materials, it calls `omni-inventory` to ship at the current moving weighted average cost, attaching that cost directly to the work order's `collectedCost`;
- When reporting routing operations, labor and manufacturing overhead are accrued using the approved hourly rate effective at that moment (`ratePerHour` + `rateApprovalRef`)—**future rate changes never retroactively recalculate already completed work orders**;
- QC-passed completion receipts and scrap each trigger independent posting actions and record their `voucherId`, ensuring every cent of `endingWip` is backed by a verifiable GL voucher.

### 2. Project Profitability: Loosely Couple via `projectId`, Never Let Project Query Finance's Database
- Purchase order lines, sales order lines, and financial project advances/reimbursements only carry a lightweight `projectId` reference;
- While aggregating revenue, timesheet labor costs, expenses, and procurement/inventory costs, the project profitability view explicitly discloses its calculation basis and corresponding GL voucher numbers—eliminating the classic "the project manager's P&L never matches finance's P&L" dispute.

### 3. HR & Finance: Lock Payroll Inputs with `sourceSha256` to Prevent Silent Post-Calculation Tampering
- `hr_employee` and `sys_user` are decoupled via an explicit `hr_account_mapping` table (disabling login upon offboarding never conflicts with retaining historical payroll archives);
- Leave approval runs through `omni-workflow` (`erp-hr-leave-approval`) and asynchronously writes back leave balances via `workflow-domain-event`;
- Before month-end payroll runs, the payroll input batch is frozen and hashed into a `sourceSha256` content fingerprint before handing off to finance's Payroll Payment approval workflow—any post-freeze tampering is immediately caught during digest verification.

## 3. Hands-On Walkthrough

To see live screenshots of manufacturing, project, and HR operations, read the [Manufacturing Execution Tutorial](usage-manufacturing.en.md), [Project Management Tutorial](usage-project.en.md), and [Human Resources Tutorial](usage-hr.en.md).
