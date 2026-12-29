# Human Resources Tutorial: Employee Profiles, Attendance, Leave Approval, and Payroll Handover to Finance

When a company hires a new colleague, why isn't creating a system login account enough? Because "logging into the system" and "official employee profile, daily attendance clock-ins, annual leave quota, direct reporting line, and monthly payroll accruals" are two separate lifecycles—and an employee's phone number and salary are strictly sensitive personal data that unrelated departments must never view casually.

Omni-Stack **Human Resources** cleanly decouples employee profiles from system login accounts, strictly enforces a three-tier privacy boundary ("Self / Direct Manager / HR Specialist"), and connects daily attendance, leave approval, three-stage month-end payroll verification, and Finance accrual & disbursement into one closed loop.

## Target Roles & Core Capabilities

- Target Roles: Opened under strict tiered privacy controls — **Regular Employees** see only their own attendance and leave; **Department Leaders** see only their own and their direct reports' profiles, attendance, and leave (with no access to salary details); **HR Administrators and Super Administrators** manage company-wide profiles, sensitive information, and payroll batches.
- Workspace Entry: My Workspace → Application Catalog → HR & Organization → Human Resources.

| Core Page | Primary Capabilities | Problem It Solves |
|---|---|---|
| Employees & Attendance (Overview) | Centralizes quick entries for Employee Profiles, Attendance, Leave, and Payroll Handover | Dynamically trims views by Employee / Direct Manager / HR role |
| Employee Profiles | Creates and maintains employee ID, legal entity, position, hire date, direct manager, and system account binding | Keeps HR records independent from login accounts so account deactivation or role changes never disrupt HR or payroll history |
| Attendance Management | Queries and maintains daily clock-in/out records, work hours, and attendance status | Replaces scattered attendance spreadsheets and feeds month-end payroll input aggregation directly |
| Leave & Quotas | Displays annual leave quotas and submits leave requests (requires the leave approval workflow to be published first) | Automatically routes approval along "Direct Manager → Department HR" and deducts remaining annual leave in real time |
| Payroll & Input | Runs three-stage tamper-evident verification: "Freeze Input → Import & Approve External Payroll → Hand Over to Finance Accrual" | Eliminates silent mid-cycle payroll tampering and hands approved batches directly to Finance for bank disbursement and GL posting |

## End-to-End Business Flow

Once an employee profile is created and bound to a login account, daily attendance and approved leave data flow automatically into month-end payroll input batches, pass through three-stage tamper-evident digest verification, and hand over to Finance for accrual and bank disbursement:

```mermaid
flowchart LR
    EMP["1. Employee Profile<br/>Independent account binding"] --> ATT["2. Attendance Records<br/>Auto-sum work hours"]
    EMP --> LEAVE["3. Leave Approval<br/>Direct Manager → HR Review"]
    ATT --> INPUT["4. Stage 1: Freeze Input<br/>Generate tamper-evident digest"]
    LEAVE --> INPUT
    INPUT --> BATCH["5. Stage 2: Import & Approve<br/>Verify detail tamper-evident digest"]
    BATCH --> HANDOFF["6. Stage 3: Finance Accrual<br/>Auto-generate accrual voucher"]
    HANDOFF --> FIN["7. Finance Payroll Payment<br/>Bank disbursement & GL posting"]
```

## 1. Employees & Attendance Overview and Employee Profiles

- Who Can Do It: Regular Employees view their own attendance and leave; Department Leaders view profiles, attendance, and leave for themselves and direct reports; HR Administrators view and maintain company-wide profiles.
- Where to Enter: Workspace "Application Catalog" → "HR & Organization" → "Human Resources".

![Human Resources Overview Page: Central entry for employee profiles, attendance, leave, and payroll handover](../images/en-US/hr-overview.png)

Open "Employee Profiles" to create and query employee number, name, legal entity, position, hire date, and direct manager (account binding is maintained in an independent mapping and is not exposed directly on the employee list page):

![Employee Profile Ledger: Displays employee number, name, legal entity, position, and status](../images/en-US/hr-employee.png)

Click "New Employee" in the upper-right corner to open the profile creation dialog, where you enter employee number, name, legal entity, hire date, position, direct manager, and system user binding (sensitive phone numbers and base salaries are automatically masked by role):

![New employee profile dialog: independently maintain employee number, legal entity, position, direct manager, and system account mapping](../images/en-US/hr-employee-create-dialog.png)

## 2. Attendance Management & Leave Approval

### 2.1 Attendance Management

View and maintain daily employee clock-ins, work hours, and attendance status as the primary input for month-end payroll aggregation.

![Attendance Management Ledger: Displays clock-in/clock-out times, work hours, and attendance status by employee and date](../images/en-US/hr-attendance.png)

### 2.2 Leave & Quotas (Controlled Approval Workflow)

View annual leave total quota, used days, and remaining balance; before submitting a leave request, ensure the leave approval workflow has been published and activated. The system automatically routes leave requests to an active direct manager for approval (if the manager is absent, self-applying, or subject to proxy-submission recusal, it automatically routes to an HR specialist in the same organization for review). Once approved, the leave outcome is written back automatically and the remaining annual leave balance is deducted.

![Leave & Quotas Page: Displays annual leave balance, leave request approval status, and submission entry](../images/en-US/hr-leave.png)

Click "Apply Leave" in the upper-right corner, fill in leave type, start/end dates, and reason, and submit—the system immediately starts the controlled leave approval workflow:

![Employee leave application dialog: choose leave type, date range, and reason to trigger the controlled approval workflow](../images/en-US/hr-leave-apply-dialog.png)

## 3. Three-Stage Payroll Pipeline & Finance Accrual/Payment Handover

- Where to Enter: Left menu "Payroll & Input" (accessible only to HR specialists granted tenant-wide payroll permission).
- How to Operate:
  1. **Stage 1 · Freeze Payroll Input**: Preview aggregated attendance hours and approved leave by legal entity and payroll period; once confirmed, freeze in one click and generate a tamper-evident digest to lock the monthly payroll baseline;
  2. **Stage 2 · Import Payroll Results & Approve**: Import gross pay, deductions, and net pay details calculated by an external payroll system, verify the detail digest matches, and complete approval;
  3. **Stage 3 · Hand Over to Finance Accrual**: Hand over to Finance in one click to automatically generate payroll payable accrual vouchers, after which Finance colleagues initiate approval, bank disbursement, and payment voucher posting under "Payables & Receivables → Payroll Payments".

![Payroll & Input Page: Displays payroll input preview, frozen batches, content digest, and finance payment handover status](../images/en-US/hr-payroll.png)

Expand the top "Payroll Input Batch" collapsible section, enter the legal entity (e.g., LE-PILOT-01) and payroll period (e.g., 2026-11), and click "Preview Attendance & Leave" to complete Stage 1 reconciliation and freezing alongside Stage 2/3 Finance handover tracking on a single screen:

![Three-stage payroll live workflow: preview attendance hours and leave to freeze inputs above, and track Finance handover and disbursement batches below](../images/en-US/hr-payroll-three-stage-handoff.png)

## Under-the-Hood Portal

- Want to dive deeper into HR account decoupling, direct-manager privacy narrowing, leave callbacks, and the three-stage three-fingerprint tamper-evident payroll mechanism? Read [Human Resources: Account Decoupling, Privacy Narrowing & Three-Stage Three-Fingerprint Payroll](erp-hr-privacy-payroll.en.md) and [Approval Workflow Principles](workflow-principles.en.md).

<details>
<summary>Verification Environment, Data & Scope Notes</summary>

- Screenshots on this page were captured from a live local Docker omni-stack runtime (1440×900), with provenance receipts stored in docs/reference/evidence/erp-wiki-part2.json and docs/reference/evidence/erp-wiki-deep-2026.json.

</details>
