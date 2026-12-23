# Manufacturing MRP, Work Order Costing, and Cross-Domain Rollup for Projects and HR

This article explains the actual mechanisms and accounting boundaries by which **Manufacturing (`manufacturing`), Project (`project`), and HR (`hr`)** in Omni-Stack roll up costs into the financial general ledger in a loosely coupled manner, clarifying the write-back scope of work-order `voucherId`, the management-cost basis of project timesheets, and the three-stage, three-fingerprint tamper-proof payroll chain.

## 1. Panorama of Loosely Coupled Cross-Domain Rollup

None of the Manufacturing, Project, or HR domains **creates cross-database foreign keys or embeds finance logic**; instead, they aggregate into finance through explicit synchronous Feign protocols or workflow callbacks while preserving domain autonomy:

```mermaid
flowchart LR
    MFG["Manufacturing Work Orders (Sync Feign, Zero MQ)<br/>Issue / Report (min) / Complete / Scrap"] --> WIP["Dual-Basis WIP Costing<br/>Only OPERATION/SCRAP write voucherId"]
    PRJ["Project Ledger & Timesheets (Zero MQ)<br/>prj_rate_snapshot management cost"] --> PROFIT["Project Profit View<br/>HMAC ProjectProfitDelegation 4-tier trim"]
    HR["HR 3-Stage Payroll (Zero Outbox)<br/>Input Freeze → External Import → Accrual Handoff"] --> PAY["Finance Accrual Voucher & Payroll Payments<br/>finance:payroll-payment"]
    WIP --> GL["Financial General Ledger<br/>omni-finance"]
    PROFIT --> GL
    PAY --> GL
```

## 2. Actual Rollup Boundaries and Design Details Across the Three Domains

### 1. Manufacturing Work Orders: Synchronous Calls, Minute-Based Reporting, Dual-Basis WIP, and Exact `voucherId` Scope
- All `omni-manufacturing` tables use the `manufacturing_` prefix, with **zero MQ / zero Outbox / zero `@OperLog`**; inventory material issue/completion receipt, in-transit procurement supply, and financial posting all use synchronous OpenFeign;
- **MRP Unmapped Supply Fallback**: When in-transit procurement material lacks a master SKU mapping, that supply entry is not skipped; it degrades to fallback matching on `(materialCode, unit)` and returns a non-persisted warning list `unmappedSupplyWarnings` in the current response;
- **Operation Reporting and Independent QC**: Operation labor reporting is measured in **minutes**, accruing labor and manufacturing overhead using the rate effective at that moment (`ratePerHour` + `rateApprovalRef`), so historical rate changes never retroactively recalculate completed work orders; tenants enabled with `OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID` enforce separation of duties for completion quality inspection;
- **Actual Scope of `voucherId`**: Among the four cost event types, **only `OPERATION` (operation reporting) and `SCRAP` (scrap) receive a synchronously written-back `voucherId` from Finance**; `MATERIAL` (material issue) and `COMPLETION` (finished-goods receipt) always have `voucherId = null` (inventory vouchers are posted by the inventory service), and `voucherId` on the frontend Cost & Genealogy page is displayed as plain text.

### 2. Project Profitability: Timesheets as Management Cost, Cross-Service HMAC Delegation With Four-Tier Trimming
- **Timesheets Are Not Automatic GL Posting**: Confirming a project member's timesheet (`confirmTimesheet`) only freezes a rate snapshot in `prj_rate_snapshot` to calculate **management-basis labor cost**; it does not push to Finance to auto-generate a GL voucher (timesheet `voucherId` is always `null`);
- **Lightweight `projectId` + HMAC Profitability Delegation**: Purchase order lines, sales order lines, and financial project advances/reimbursement payments reference `projectId`; when querying project profitability, the service invokes Finance's profitability aggregation via the HMAC-signed `ProjectProfitDelegation` provided by `omni-common-service`, and the backend trims response fields and voucher lists across four permission tiers (`read` / details / `voucher:list`), keeping management costs and GL vouchers clearly separated without fabrication or conflation.

### 3. HR & Payroll: Three Stages, Three SHA-256 Fingerprints, and `DEPT_LEADER` Direct-Report Narrowing
- `hr_employee` and `sys_user` are decoupled through an explicit `hr_account_mapping`; the service layer `HrServiceImpl` strictly narrows employee and attendance visibility for non-HR admins (including `DEPT_LEADER`) to **self + direct reports (`manager_user_id`)**, sensitive fields are visible only to `HR_ADMIN` / `hr:employee:sensitive`, and data permission on the three payroll tables is restricted to `ALL` / `TENANT`;
- **Dedicated Leave Approval**: Requires the `erp-hr-leave-approval` model to be published (not `DRAFT`), routed by `ERP_LEAVE_MANAGER` → `ERP_LEAVE_HR`;
- **Three Payroll Stages and Three Fingerprints**:
  1. Freeze the payroll input batch `hr_payroll_input_batch` (generating `sourceSha256`);
  2. Import external payroll calculation results and approve `hr_payroll_batch` (generating `contentSha256`);
  3. Hand off to Finance to generate the accrual voucher `hr_payroll_handoff` (carrying `requestSha256`), and finally complete disbursement approval and payment voucher posting under Finance → **Payroll Payments** (`finance:payroll-payment`).

## 3. Live Verification Entry Points

To view live operational screenshots for Manufacturing, Project, and HR, read the [Manufacturing Execution Tutorial](usage-manufacturing.en.md), [Project Management Tutorial](usage-project.en.md), and [Human Resources Tutorial](usage-hr.en.md).
