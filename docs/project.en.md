# Project Management Service (`omni-project`) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | `omni-project` / HTTP `8113` (internal governance `19913`) |
| Java Package / API Prefix | `com.omni.project` / `/api/project` |
| Database / Tenant Table Prefix | `omni_project` / `prj_` (`sys_mq_message` is exempt from tenant interception) |
| Required Dependencies | `platform`, `auth`, `base` (loosely coupled with `finance`, `procurement`, and `sales`) |
| Audit & Security | Write endpoints declare `@PreAuthorize` + `@OperLog`; integrates `XssConfigProvider` SPI; tenant isolation |

## 2. Core Domain Model and Business-Finance Integration

- **Project Ledger and Task Breakdown**: Maintains project initiation info, budget baselines, start/end schedules, and Work Breakdown Structure (WBS) tasks.
- **Project Timesheet Entry and Approval**: Supports project members logging timesheets, submitting them for approval, and using approved hours as the basis for project labor cost accounting.
- **Cross-Module Cost/Revenue Accumulation and Profitability Analysis**: Purchase order lines, sales order lines, and financial project advance/expense payments (`finance:project-finance`) can all link to `projectId`. The project profitability view aggregates revenue, labor cost, expense reimbursements, and procurement/inventory costs with drill-down reconciliation to financial general ledger vouchers—disclosing calculation scopes transparently with zero fabricated data.

## 3. Permissions and Frontend Entry Points

- Permission root: `project`.
- Dedicated frontend route pages: `project:overview` (Project Overview), `project:list` (Projects & Tasks), `project:timesheet` (Project Timesheets), `project:profit` (Project Profitability).

## 4. Related Documents

- For financial project expense payments, see [Finance Service](finance.en.md); for general development conventions, see [Backend Patterns](backend-patterns.en.md) and [API Contract](api-contract.en.md).
