# Project Management Tutorial: Project Setup & Tasks, Timesheet Approval, and Profitability Reconciliation

The most common pain point for project-driven organizations is finishing a project without knowing whether it made or lost money: labor hours sit scattered in Excel sheets, purchases and expense reimbursements are not attributed to projects, and revenue booked in the general ledger cannot be reconciled back to project execution. Omni-Stack Project Management (project) connects project ledger & tasks → member timesheet approval → cross-module aggregation of procurement/sales/expenses → project profitability dashboard with GL voucher drill-down.

After reading this tutorial, you will learn how to initiate projects and break down WBS tasks, submit member timesheets and confirm rate-based labor costing, and trace every cent of revenue and cost on the Project Profitability Dashboard back to Finance general ledger vouchers.

## Target Roles & Core Capabilities

- Target Roles: Project Manager, Project Member, Project Finance Accountant, Super Administrator.
- Workbench Entry: My Workspace → App Catalog → Manufacturing & Projects → Project Management.

| Core Page | Primary Capabilities | Business-to-Finance Value |
|---|---|---|
| Projects & Timesheets (Overview) | Centralizes entries for Project Ledger, Timesheet Approval, and Profitability Analysis | Unified daily entry point for project teams |
| Project Ledger & Tasks | Top-bottom layout: top maintains project master records (bound to a legal entity such as LE-PILOT-01), bottom decomposes WBS tasks of the selected project | Establishes accounting and scheduling baselines |
| Project Timesheets | Members submit actual hours; project manager pre-fills the hourly rate in the toolbar and confirms or rejects for revision | Freezes the current-period rate snapshot to calculate managerial labor cost (does not directly generate statutory GL vouchers) |
| Project Profit | Selects a project and accounting period to aggregate revenue, managerial timesheet cost, reimbursements, procurement, and inventory costs | Displays profit breakdowns tiered by role data permissions and supports drill-down reconciliation against Finance GL vouchers |

## End-to-End Business Flow

After project initiation, approved member timesheets and cross-module procurement/sales/expense documents converge onto the project along dual tracks, then feed the Project Profitability Dashboard for unified margin calculation and GL voucher verification:

```mermaid
flowchart LR
    PRJ["1. Project & WBS<br/>Setup & planned hrs"] --> TS["2. Timesheet Approval<br/>Rate-based labor cost"]
    PRJ --> FIN["3. Cross-Module Docs<br/>PO/SO & proj expenses"]
    TS --> PROFIT["4. Profit Dashboard<br/>Margin & GL drilldown"]
    FIN --> PROFIT
```

## 1. Project Overview & Project Ledger

- Who can use it: Project Manager, Project Member, or Super Admin.
- Where to enter: Workspace "App Catalog" → "Manufacturing & Projects" → "Project Management".

![Project Management Overview Page: Central entry for project ledger, timesheets, and profitability analysis](../images/en-US/project-overview.png)

Open "Project Ledger & Tasks", which uses a top-bottom layout: the top section manages project master records (enter project code, name, legal entity LE-PILOT-01, and start/end dates); clicking a project row displays and decomposes its subordinate work-package tasks below (task code, name, and planned hours):

![Project Ledger & Task Breakdown Page: Manage project master records on top and decompose tasks and planned hours for the selected project below](../images/en-US/project-list-tasks.png)

Click "Add Task" on the target project row, enter the task code, name, and planned hours, and save—the new work package immediately appears in the WBS task table below:

![New project WBS task dialog: enter task code, name, and planned hours to decompose project work packages](../images/en-US/project-task-create-dialog.png)

## 2. Project Timesheet Entry & Confirmation (Managerial Cost Basis)

- Where to enter: Left menu "Project Timesheets".
- How to operate: Select the target project and task, enter work date, actual hours, and notes, and submit. The project manager pre-fills the hourly rate in the top toolbar and clicks row-level "Confirm"; the system freezes the current-moment rate snapshot and calculates managerial labor cost (note: timesheet confirmation is used for internal project profitability evaluation and does not directly generate statutory GL vouchers in Finance). If an entry is incorrect, click "Reject" and provide a reason.

![Project Timesheets Page: Query timesheet records by project, hourly rate, aggregated cost, and confirm/reject actions](../images/en-US/project-timesheet.png)

Click "Log Timesheet" in the upper-right corner to open the dialog, choose the project task, work date, actual hours, and notes to submit; the project manager then pre-fills the hourly rate in the toolbar to confirm or reject:

![Project timesheet submission dialog: link a WBS task and work date to submit actual hours](../images/en-US/project-timesheet-confirm-dialog.png)

## 3. Project Profitability Dashboard & GL Reconciliation

- Where to enter: Left menu "Project Profit".
- What you see: Select the target project and enter an accounting period (defaults to 2026-11, editable in YYYY-MM format) to query. The system automatically coordinates with Finance to aggregate project revenue, managerial timesheet cost, expense reimbursements, procurement cost, inventory cost, and total profit. The page automatically trims sensitive cost details and the GL voucher list according to the caller's role permissions, clearly distinguishing statutory GL-voucher-backed revenue and expenses from managerial timesheet costs.

![Project Profitability Dashboard: Displays project revenue, cost breakdown, gross profit, and GL voucher drill-down](../images/en-US/project-profit.png)

Click "Query Profit" to expand full cost details and linked GL vouchers; the top banner clearly marks the boundary between managerial timesheet costs and statutory GL voucher entries:

![Dual-basis project profitability cost and voucher drill-down view: separates managerial timesheet cost from Finance GL revenue and expense vouchers](../images/en-US/project-profit-voucher-drilldown.png)

## Under-the-Hood Portal

- Want to learn about managerial timesheet costing and the four-tier profit permission trimming mechanism? Read [Project Accounting: WBS, Managerial Timesheets & Four-Tier HMAC Profit Trimming](erp-project-profitability.en.md).
- Next hands-on tutorial: Read [Human Resources Tutorial](usage-hr.en.md).

<details>
<summary>Verification Environment, Data & Scope Notes</summary>

- Screenshots on this page were captured from a live local Docker omni-stack runtime (1440×900), with provenance evidence stored in docs/reference/evidence/erp-wiki-part2.json and docs/reference/evidence/erp-wiki-deep-2026.json.

</details>
