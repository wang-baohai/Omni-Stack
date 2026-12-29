# 7. Project Accounting: WBS, Management-Basis Timesheets & HMAC Four-Layer Profitability Trimming

The easiest mistake project-centric enterprises make during ERP integration is pushing member timesheets straight into Finance as GL vouchers—because employee salaries are already accrued in month-end payroll batches, posting timesheet labor again instantly double-counts labor cost in the statutory general ledger. Omni-Stack's Project Management service (omni-project, port 8113) enforces "zero MQ / zero Outbox / lightweight projectId tagging + management-basis timesheet snapshots + HMAC cross-service four-layer permission trimming", calculating accurate gross margin per project without ever polluting the statutory GL.

## 1. Module Boundaries & Row-Level Member Isolation

- Autonomous data boundary: Uses the `prj_*` table prefix (database omni_project), with no MQ Outbox and no @OperLog;
- Row-level member data permission: Enables ProjectDataPermissionHandler backed by project-membership tables to automatically filter unauthorized projects so regular members see only projects they belong to;
- UI/backend scope boundary: The frontend provides 4 pages—"Projects & Timesheets (Overview)", "Project Ledger & Tasks", "Project Timesheets", and "Project Profit"; project member administration and project budget management are currently exposed as governed backend APIs.

![Project ledger and WBS task creation dialog: maintaining project master records above and decomposing planned-hour WBS tasks below](../images/en-US/project-task-create-dialog.png)

## 2. Core Timesheet Accounting Design: Management-Basis Cost (prj_rate_snapshot), Zero GL Pollution

```mermaid
flowchart LR
    TS["Member logs timesheet<br/>project / task / workDate / hours"] --> CONFIRM["Project manager confirms timesheet<br/>confirmTimesheet(ratePerHour)"]
    CONFIRM --> SNAP["Freeze rate snapshot<br/>prj_rate_snapshot<br/>(voucherId always null)"]
    PO["Purchase / Sales order lines<br/>carrying lightweight projectId"] --> FIN["omni-finance<br/>GL revenue & expense vouchers"]
    EXP["Finance project advances & reimbursements<br/>finance:project-finance"] --> FIN
    SNAP --> VIEW["Project Profitability Dashboard<br/>Management timesheets + GL revenue/cost side by side"]
    FIN -- "HMAC ProjectProfitDelegation<br/>trimmed across 4 permission layers" --> VIEW
```

1. Why doesn't timesheet confirmation auto-post to the GL? Statutory employee labor cost is already accrued into payroll payable accounts through HR's three-stage payroll handoff. Project timesheets valued at hourly rates represent management-accounting labor investment for evaluating project gross margin and resource utilization. Therefore confirmTimesheet freezes the point-in-time rate snapshot in prj_rate_snapshot to compute management cost, never calls Finance posting, and leaves timesheet voucherId permanently null;
2. Return-and-revise loop: When a manager spots an erroneous entry, they can return it with a reason for the member to revise and resubmit; every confirmation and return action carries an idempotent actionId.

![Project timesheet submission dialog: linking project, WBS task, work date, and actual hours for manager review](../images/en-US/project-timesheet-confirm-dialog.png)

## 3. Cross-Service HMAC Profitability Delegation (ProjectProfitDelegation) & Four-Layer Trimming

Project revenues and external expenses naturally live across Sales, Procurement, and Finance. How do you present a unified project P&L without cross-database foreign keys and without leaking sensitive GL vouchers to ordinary project members?

1. Lightweight projectId tagging: Purchase order lines, sales order lines, and Finance "Project Expense & Payment (finance:project-finance)" record only a lightweight projectId reference so each domain evolves independently;
2. HMAC-signed delegation: When querying project profitability, omni-project uses ProjectProfitDelegation from omni-common-service to build an HMAC-signed internal delegation request that securely forwards the caller's actual permission set to omni-finance's profitability aggregation endpoint;
3. Four-layer dynamic permission trimming: Finance dynamically trims response fields and linked GL voucher lists according to the caller's permission tier (finance:project-profit:read summary, cost-detail permissions, voucher:list GL voucher drill-down, etc., across four layers). Project managers view margin summaries and management-basis timesheets, while finance accountants holding detail/voucher permissions can drill down into every GL voucher—and the dashboard prominently separates "GL-backed revenue/cost" from "unposted management-basis timesheet cost".

![Project profitability dashboard and GL voucher drill-down: dual-basis cost breakdown and voucher details by project and accounting period](../images/en-US/project-profit-voucher-drilldown.png)

## Further Reading

- Previous: [6. AP/AR Settlement, Zero-Tolerance Three-Way Match, Credit Pools & Bank/Tax Reconciliation](erp-finance-apar-treasury.en.md)
- Next: [8. Human Resources: Account Decoupling, Privacy Narrowing & Three-Stage Three-Fingerprint Payroll](erp-hr-privacy-payroll.en.md)
- Daily Operations: [Project Management Tutorial](usage-project.en.md) · Engineering Truth: [Project Service Spec](../project.en.md)
