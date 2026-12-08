# Human Resources Service (`omni-hr`) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | `omni-hr` / HTTP `8114` (internal governance `19914`) |
| Java Package / API Prefix | `com.omni.hr` / `/api/hr` |
| Database / Tenant Table Prefix | `omni_hr` / `hr_` (`sys_mq_message` is exempt from tenant interception) |
| Workbench Business Domain | `hr-org` (HR & Organization) |
| Required Dependencies / Optional Modules | `platform`, `auth`, `base`, `workflow` / optional `finance` |
| MQ Capabilities | Consumes `workflow-domain-event` to handle leave approval completion callbacks |
| Audit & Security | `@PreAuthorize` + `@OperLog` + `HrDataPermissionHandler` row-level data permission; integrates `XssConfigProvider` SPI |

## 2. Core Domain Model and Boundaries

- **Employee Profile and Explicit Account Mapping**: `hr_employee` and platform account `sys_user` are bound via explicit association table `hr_account_mapping`, enforcing separation of concerns (an employee's HR lifecycle is independent of their system login account).
- **Tiered Row-Level Data Permissions**: Enforces least privilege and row-level isolation by role—`EMPLOYEE` accesses only their own attendance/leave, `DEPT_LEADER` views employee profiles and attendance/leave within their department, and `HR_ADMIN` has access to all HR menus and data within the tenant.
- **Leave Requests and Flowable Approval**: Leave applications integrate with the `erp-hr-leave-approval` process model (including direct manager approval and recusal rules); approval outcomes asynchronously update leave requests and leave balances via `workflow-domain-event`.
- **Attendance and Payroll Handoff**: Maintains attendance summaries and external payroll input batch confirmation; once confirmed, batches hand off to `omni-finance`'s payroll payment flow (`finance:payroll-payment`) for approval, disbursement, and general ledger posting.

## 3. Permissions and Frontend Entry Points

- Permission root: `hr`.
- Dedicated frontend route pages: `hr:overview` (HR Overview), `hr:employee` (Employee Profiles), `hr:attendance` (Attendance), `hr:leave` (Leave & Balances), `hr:payroll` (Payroll & Input Batches).

## 4. Related Documents

- For the approval workflow engine, see [Workflow Engine](workflow.en.md); for payroll disbursement and financial posting, see [Finance Service](finance.en.md).
