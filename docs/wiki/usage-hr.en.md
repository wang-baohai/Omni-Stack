# Human Resources Tutorial: Employee Profiles, Attendance, Leave Approval, and Payroll Handover to Finance

Human resources records and system login accounts are not the same thing: onboarding, transfers, leave, and payroll calculation follow an independent personnel lifecycle with strict row-level privacy isolation (regular employees see only themselves, department leaders see their department, and HR admins see the full tenant). Omni-Stack Human Resources (`hr`) decouples system accounts through explicit `hr_account_mapping`, and seamlessly integrates with Flowable leave approval and the Finance payroll disbursement loop.

After reading this tutorial, you will learn how to maintain employee profiles and bind system accounts, track attendance records and Flowable leave approval workflows, and freeze tamper-proof payroll input batches for secure handover to Finance disbursement.

## Target Roles & Core Capabilities

- **Target Roles**: Granted under strict row-level privacy tiers — Regular Employee (`EMPLOYEE`, own attendance & leave only), Department Leader (`DEPT_LEADER`, department employee profiles/attendance/leave), and HR Admin / Super Admin (`HR_ADMIN` / `SUPER_ADMIN`, tenant-wide HR & payroll handover).
- **Workbench Entry**: `My Workspace → App Catalog → HR & Organization → Human Resources`.

| Core Page | Primary Capabilities | Permissions & Cross-Module Integration |
|---|---|---|
| HR Overview | Centralizes quick entries for Employee Profiles, Attendance, Leave, and Payroll Handover | Dynamically trims views by Employee / Leader / HR role |
| Employee Profiles | Maintains employee ID, legal entity, position, hire date, direct manager, and account binding | Decoupled from login accounts via `hr_account_mapping` |
| Attendance Management | Queries and maintains daily clock-in/out records, work hours, and attendance status | Primary data source for month-end payroll input aggregation |
| Leave & Quotas | Displays annual leave quotas and submits leave requests (`erp-hr-leave-approval`) | Runs Flowable approval (with manager recusal) and auto-deducts quota |
| Payroll & Input | Previews attendance/leave summaries and freezes batches with a `sourceSha256` fingerprint | Hands over after approval to Finance "Payroll Payments" for disbursement & posting |

## End-to-End Business Flow

Once employee profiles are created and mapped to system accounts, daily attendance and approved leave data flow into month-end payroll input batches, which are frozen, confirmed, and handed over seamlessly to Finance for bank disbursement and GL posting:

```mermaid
flowchart LR
    EMP["1. Employee Profile<br/>Decoupled account map"] --> ATT["2. Attendance Records<br/>Auto-sum work hours"]
    EMP --> LEAVE["3. Leave Approval<br/>Manager & recusal"]
    ATT --> PAY["4. Payroll Input<br/>Freeze w/ SHA-256"]
    LEAVE --> PAY
    PAY -- "Handover" --> FIN["5. Finance Payroll<br/>Bank pay & GL post"]
```

## 1. HR Overview & Employee Profiles

- **Who can use it**: Granted by tiered row-level permissions — `EMPLOYEE` (attendance/leave), `DEPT_LEADER` (department employee profiles/attendance/leave), `HR_ADMIN` / `SUPER_ADMIN` (tenant-wide HR menus).
- **Where to enter**: Workspace "App Catalog" → "HR & Organization" → "Human Resources".

![Human Resources Overview Page: Central entry for employee profiles, attendance, leave, and payroll handover](../images/en-US/hr-overview.png)

Open "Employee Profiles" to maintain employee number, name, legal entity, position, hire date, direct manager, and system account binding (without affecting the underlying system login account itself):

![Employee Profile Ledger: Displays employee number, name, legal entity, position, status, and system account mapping](../images/en-US/hr-employee.png)

## 2. Attendance Management & Leave Approval

### 2.1 Attendance Management

View and maintain daily employee clock-ins, work hours, and attendance status as the primary input for month-end payroll aggregation.

![Attendance Management Ledger: Displays clock-in/clock-out times, work hours, and attendance status by employee and date](../images/en-US/hr-attendance.png)

### 2.2 Leave & Quotas (Flowable Workflow Approval)

View annual leave total quota, used days, and remaining balance. Submitting a leave request automatically starts the `erp-hr-leave-approval` workflow (supporting direct manager approval and self-approval recusal rules); once approved, reliable messaging automatically writes back the leave status and deducts the leave quota.

![Leave & Quotas Page: Displays annual leave balance, leave request approval status, and submission entry](../images/en-US/hr-leave.png)

## 3. Payroll Input & Handover to Finance Payment

- **Where to enter**: Left menu "Payroll & Input".
- **How to operate**: Preview aggregated attendance hours and approved leave days by legal entity and payroll period → freeze the batch to generate a payroll input batch with a `sourceSha256` fingerprint → upon approval confirmation, hand it over to Finance "Payables & Receivables → Payroll Payments" to complete bank disbursement and GL voucher posting.

![Payroll & Input Page: Displays payroll input preview, frozen batches, content digest, and finance payment handover status](../images/en-US/hr-payroll.png)

## Under the Hood

- Want to see how HR leave requests safely callback via Flowable and MQ events, and how payroll batches are tamper-proofed during handover to Finance? Read [Manufacturing MRP, Work Order Costing & Project/HR Cross-Domain Integration](erp-mfg-project-hr-integration.en.md) and [Workflow Core Principles](workflow-principles.en.md).

<details>
<summary>Verification Environment, Data & Scope Notes</summary>

- Screenshots on this page were captured from a live local Docker `omni-stack` runtime (`1440×900`), with provenance evidence stored in `docs/reference/evidence/erp-wiki-part2.json`.

</details>
