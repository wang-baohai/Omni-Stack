# Human Resources Tutorial: Employee Profiles, Attendance, Leave Approval, and Payroll Handover to Finance

Human resources records and system login accounts are not the same thing: onboarding, leave, and payroll calculation follow an independent personnel lifecycle with strict row-level privacy isolation (regular employees see only themselves, non-HR roles including department leaders are narrowed at the service layer to themselves and direct reports, and HR admins see the full tenant while the three payroll tables require `ALL`/`TENANT` scope). Omni-Stack Human Resources (`hr`) decouples system accounts through explicit `hr_account_mapping`, and seamlessly integrates with Flowable leave approval and the three-stage payroll-to-Finance loop.

After reading this tutorial, you will learn how to create employee profiles and bind system accounts, track attendance records and Flowable leave approval workflows, and walk through the three-stage, three-fingerprint payroll pipeline: "input freeze → external payroll import & approval → handover to Finance accrual → Finance payroll disbursement".

## Target Roles & Core Capabilities

- **Target Roles**: Granted under strict row-level privacy tiers — Regular Employee (`EMPLOYEE`, own attendance & leave only), Department Leader (`DEPT_LEADER`, narrowed at the service layer to profiles/attendance/leave of **self + direct reports** via `manager_user_id`, excluding sensitive salary fields), and HR Admin / Super Admin (`HR_ADMIN` / `SUPER_ADMIN`, holding `hr:employee:sensitive` with `ALL`/`TENANT` scope required for the three payroll tables).
- **Workbench Entry**: `My Workspace → App Catalog → HR & Organization → Human Resources`.

| Core Page | Primary Capabilities | Permissions & Cross-Module Integration |
|---|---|---|
| Employees & Attendance (Overview) | Centralizes quick entries for Employee Profiles, Attendance, Leave, and Payroll Handover | Dynamically trims views by Employee / Direct Manager / HR role |
| Employee Profiles | Creates and queries employee ID, legal entity, position, hire date, and direct manager (currently create & query only, with no edit/transfer/offboarding API; list does not display an account mapping column) | Decoupled from login accounts via `hr_account_mapping` |
| Attendance Management | Queries and maintains daily clock-in/out records, work hours, and attendance status | Primary data source for month-end payroll input aggregation |
| Leave & Quotas | Displays annual leave quotas and submits leave requests (`erp-hr-leave-approval` must be published) | Routes approval via `ERP_LEAVE_MANAGER` → `ERP_LEAVE_HR` and auto-deducts quota |
| Payroll & Input | **Three stages, three fingerprints**: freeze input (`sourceSha256`) → import external payroll results & approve (`contentSha256`) → hand over to Finance accrual (`requestSha256`) | Handover generates Finance accrual vouchers before Finance "Payroll Payments" executes disbursement & posting |

## End-to-End Business Flow

Once employee profiles are created and mapped to system accounts, daily attendance and approved leave data flow into month-end payroll input batches, pass through external payroll result import/approval and Finance accrual handover, and finally complete bank disbursement and GL posting in Finance:

```mermaid
flowchart LR
    EMP["1. Employee Profile<br/>Decoupled account map"] --> ATT["2. Attendance Records<br/>Auto-sum work hours"]
    EMP --> LEAVE["3. Leave Approval<br/>ERP_LEAVE_MANAGER / HR"]
    ATT --> INPUT["4. Stage 1: Freeze Input<br/>hr_payroll_input_batch (sourceSha256)"]
    LEAVE --> INPUT
    INPUT --> BATCH["5. Stage 2: Import & Approve<br/>hr_payroll_batch (contentSha256)"]
    BATCH --> HANDOFF["6. Stage 3: Finance Accrual<br/>hr_payroll_handoff (requestSha256)"]
    HANDOFF --> FIN["7. Finance Payroll<br/>Bank pay & GL post"]
```

## 1. Employees & Attendance Overview and Employee Profiles

- **Who can use it**: Granted by tiered row-level permissions — `EMPLOYEE` (own attendance/leave), `DEPT_LEADER` (employee profiles/attendance/leave for self and direct reports), `HR_ADMIN` / `SUPER_ADMIN` (tenant-wide HR menus and sensitive fields).
- **Where to enter**: Workspace "App Catalog" → "HR & Organization" → "Human Resources".

![Human Resources Overview Page: Central entry for employee profiles, attendance, leave, and payroll handover](../images/en-US/hr-overview.png)

Open "Employee Profiles" to create and query employee number, name, legal entity, position, hire date, and direct manager (employee account mappings are stored independently in `hr_account_mapping`, the current list does not display a mapping column, and employee edit/transfer/offboarding actions are not yet provided):

![Employee Profile Ledger: Displays employee number, name, legal entity, position, and status](../images/en-US/hr-employee.png)

## 2. Attendance Management & Leave Approval

### 2.1 Attendance Management

View and maintain daily employee clock-ins, work hours, and attendance status as the primary input for month-end payroll aggregation.

![Attendance Management Ledger: Displays clock-in/clock-out times, work hours, and attendance status by employee and date](../images/en-US/hr-attendance.png)

### 2.2 Leave & Quotas (Flowable Workflow Approval)

View annual leave total quota, used days, and remaining balance; before submitting a leave request, the `erp-hr-leave-approval` model must be in `PUBLISHED` state (a `DRAFT` model cannot be auto-started). Approval is assigned first to an active direct manager holding the `ERP_LEAVE_MANAGER` role (or routed to same-organization `ERP_LEAVE_HR` when the manager is absent, self-applying, or subject to proxy-submission recusal); once approved, reliable messaging automatically writes back the leave status and deducts the leave quota.

![Leave & Quotas Page: Displays annual leave balance, leave request approval status, and submission entry](../images/en-US/hr-leave.png)

## 3. Three-Stage Payroll Pipeline & Finance Accrual/Payment Handover

- **Where to enter**: Left menu "Payroll & Input" (the three payroll tables require `ALL` or `TENANT` data scope).
- **How to operate**:
  1. **Stage 1 · Freeze Payroll Input (`hr_payroll_input_batch`)**: preview aggregated attendance hours and approved leave days by legal entity and payroll period, then freeze to generate an immutable input batch stamped with a `sourceSha256` fingerprint;
  2. **Stage 2 · Import External Payroll Results & Approve (`hr_payroll_batch`)**: import gross pay, deductions, and net pay details generated by an external payroll engine, verify the `contentSha256` fingerprint, and approve;
  3. **Stage 3 · Hand Over to Finance Accrual (`hr_payroll_handoff`)**: hand over with `requestSha256` to `omni-finance` to automatically generate payroll payable accrual vouchers, after which Finance initiates approval, bank disbursement, and payment voucher posting under "Payables & Receivables → Payroll Payments".

![Payroll & Input Page: Displays payroll input preview, frozen batches, content digest, and finance payment handover status](../images/en-US/hr-payroll.png)

## Under the Hood

- Want to see how HR leave requests safely callback via Flowable and MQ events, and how payroll batches are tamper-proofed during handover to Finance? Read [Manufacturing MRP, Work Order Costing & Project/HR Cross-Domain Integration](erp-mfg-project-hr-integration.en.md) and [Workflow Core Principles](workflow-principles.en.md).

<details>
<summary>Verification Environment, Data & Scope Notes</summary>

- Screenshots on this page were captured from a live local Docker `omni-stack` runtime (`1440×900`), with provenance evidence stored in `docs/reference/evidence/erp-wiki-part2.json`.

</details>
