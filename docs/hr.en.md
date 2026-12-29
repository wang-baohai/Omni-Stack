# Human Resources Service (omni-hr) Engineering Facts

## 1. Module Boundaries and Runtime Properties

| Property | Current Value |
|---|---|
| Service ID / Port | omni-hr / HTTP 8114 (internal governance 19914) |
| Java Package / API Prefix | com.omni.hr / /api/hr |
| Database / Tenant Table Prefix | omni_hr / hr_ (zero sys_mq_message; MQ consumer only, emits no Outbox) |
| Workbench Business Domain | hr-org (HR & Organization) |
| Required Dependencies / Optional Modules | platform, auth, base, workflow / optional finance |
| MQ Capabilities | Consumes only workflow-domain-event to handle leave approval completion callbacks |
| Audit & Security | @PreAuthorize + HrDataPermissionHandler + @HrAnyDataScope row-level data permission; integrates XssConfigProvider SPI; currently does not depend on omni-common-operlog (zero @OperLog) |

## 2. Core Domain Model and Boundaries

- Employee Profile and Explicit Account Mapping (Scope Boundary): hr_employee and platform account sys_user are bound via explicit association table hr_account_mapping, enforcing separation of concerns. Note: employee management currently supports only profile creation and querying—employee editing, transfer, and offboarding APIs are not yet provided, and the employee list page does not display an account mapping column.
- Tiered Row-Level Data Permissions and DEPT_LEADER Narrowing Rule:
  - Supports multi-permission union resolution via @HrAnyDataScope, and the three payroll tables (hr_payroll_input_batch, hr_payroll_batch, hr_payroll_handoff) hard-restrict data scope to ALL / TENANT;
  - In the service layer HrServiceImpl, employee and attendance/leave visibility for non-HR-admin roles (including DEPT_LEADER) is strictly narrowed to self + direct reports (determined by manager_user_id), rather than automatically opening the entire department; sensitive compensation/identity fields are returned only to HR_ADMIN or holders of hr:employee:sensitive.
- Leave Requests and Flowable Dedicated Approval: Leave applications integrate with the dedicated controlled process model erp-hr-leave-approval, which must already be in PUBLISHED status before initiation (DRAFT models cannot auto-start); approval prioritizes ERP_LEAVE_MANAGER (an active direct manager who is neither the applicant nor a proxy submitter), falling back to an authorized ERP_LEAVE_HR user in the same organization when absent or recused, and outcomes asynchronously write back to leave requests and leave balances via workflow-domain-event.
- Three-Stage Payroll and Three-Fingerprint Tamper-Evident Chain: Payroll processing does not directly hand off frozen input to payment; instead, it strictly follows three stages chained by three SHA-256 fingerprints for tamper protection:
  1. Input Sealing (hr_payroll_input_batch): Aggregates attendance and leave data into an immutable input batch and computes sourceSha256;
  2. External Payroll Result Import and Approval (hr_payroll_batch): Imports gross/deduction/net results produced by an external payroll engine, computes contentSha256, and performs internal approval;
  3. Finance Accrual Handoff (hr_payroll_handoff): Synchronously hands off with requestSha256 to omni-finance to generate payroll payable accrual vouchers, after which finance initiates payroll disbursement approval and payment posting vouchers via finance:payroll-payment.

## 3. Permissions and Frontend Entry Points

- Permission root: hr (including hr:employee:sensitive, hr:leave:self, hr:leave:balance:manage, `hr:payroll:*`, etc.).
- Dedicated frontend route pages: hr:overview (Employees & Attendance), hr:employee (Employee Profiles), hr:attendance (Attendance), hr:leave (Leave & Balances), hr:payroll (Payroll & Input Batches).

The screenshot below shows the HR overview interface, summarizing entry points for employee profiles, attendance and leave, and three-stage payroll processing:

![Human resources management overview interface](images/en-US/hr-overview.png)

## 4. Related Documents

- For the approval workflow engine, see [Workflow Engine](workflow.en.md#62-erp-dedicated-leave-model); for the three-stage payroll chain and financial posting, see [Human Resources: Account Decoupling, Privacy Narrowing & Three-Stage Three-Fingerprint Payroll](wiki/erp-hr-privacy-payroll.en.md) and [Finance Service](finance.en.md); for daily UI operations, see [Human Resources Usage Tutorial](wiki/usage-hr.en.md).
