# Project Management Service (omni-project) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | omni-project / HTTP 8113 (internal governance 19913) |
| Java Package / API Prefix | com.omni.project / /api/project |
| Database / Tenant Table Prefix | omni_project / prj_ (zero sys_mq_message, does not depend on MQ Outbox) |
| Required Dependencies | platform, auth, base (loosely coupled with finance, procurement, and sales via synchronous internal APIs) |
| Audit & Security | Write endpoints declare @PreAuthorize; integrates XssConfigProvider SPI; enables TenantLine (`prj_*`) and ProjectDataPermissionHandler row-level data permission (filtered with the project member table); currently does not depend on omni-common-operlog (zero @OperLog) |

## 2. Core Domain Model and Business-Finance Integration

- Project Ledger, Task Breakdown, and Member/Budget Boundaries: Maintains project initiation, start/end schedules, and WBS task breakdown; project member maintenance and budget management currently provide backend APIs only, and the frontend task list page uses a top-bottom layout ("project list on top + selected project's task table below").
- Project Timesheets as Managerial Cost (No Auto General Ledger Vouchers): When members log timesheets and confirm them (confirmTimesheet), the system freezes the current rate into the prj_rate_snapshot snapshot table to calculate managerial project labor cost; timesheet confirmation does not push automatic posting to omni-finance, and its voucherId is always null.
- Cross-Service HMAC Profit Delegation and Four-Tier Permission Trimming:
  - Purchase order lines, sales order lines, and financial project advance/expense payments (finance:project-finance) can all link to projectId;
  - The project profitability view invokes the financial profitability aggregation API across services through the HMAC-signed delegation mechanism ProjectProfitDelegation provided by omni-common-service; the backend strictly trims returned fields and voucher lists across four tiers according to the caller's permissions (finance:project-profit:read / detail permissions / voucher:list, etc.);
  - The frontend project profitability page supports selecting a project and entering an accounting period (default 2026-11) to trigger queries, distinguishing GL-backed revenue/expense vouchers from managerial-basis timesheet costs.

## 3. Permissions and Frontend Entry Points

- Permission root: project (including project:create, project:task:create, `project:timesheet:*`, etc.).
- Dedicated frontend route pages: project:overview (Projects & Timesheets), project:list (Projects & Tasks), project:timesheet (Project Timesheets), project:profit (Project Profitability).

The screenshot below shows the project management overview interface, summarizing shortcuts for project ledgers, timesheet accounting, and project profitability:

![Project management overview interface](images/en-US/project-overview.png)

## 4. Related Documents

- For business-finance integration and dual-basis profitability, see [Project Accounting: WBS, Managerial Timesheets & Four-Tier HMAC Profit Trimming](wiki/erp-project-profitability.en.md); for financial project expense payments, see [Finance Service](finance.en.md); for daily UI operations, see [Project Management Usage Tutorial](wiki/usage-project.en.md).
