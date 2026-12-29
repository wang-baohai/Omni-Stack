# 8. Human Resources: Account Decoupling, Privacy Narrowing & Three-Stage Three-Fingerprint Payroll

The Human Resources service (omni-hr, port 8114) houses an enterprise's most sensitive employee identity, direct-reporting hierarchy, leave approval, and payroll disbursement data. Merging the employee table directly into system login accounts (sys_user), or letting department managers view salary breakdowns across entire organization subtrees by default, quickly causes severe privilege-escalation leaks and audit failures. This chapter explains omni-hr's explicit account decoupling, service-layer direct-report narrowing, dedicated Flowable leave approval, and three-stage three-SHA-256-fingerprint tamper-evident payroll pipeline.

## 1. Employee Master / Login Account Decoupling & Tiered Privacy Isolation

### 1. Explicit hr_account_mapping Separation of Concerns
- hr_employee stores only HR master attributes (employee code, name, legal entity, position, hire date, direct manager, etc.) and links explicitly to platform login accounts (sys_user) through a dedicated hr_account_mapping table.
- This allows shop-floor workers without system accounts to be onboarded into HR records first, and lets IT disable login accounts upon offboarding without breaking historical attendance and payroll audit trails.
- Current scope note: Employee records currently support creation and querying (the list view does not expose the account-mapping column); edit, transfer, and offboarding transitions do not yet expose standalone APIs.

![Create employee record dialog: independently maintaining employee code, legal entity, position, direct manager, and system account mapping](../images/en-US/hr-employee-create-dialog.png)

### 2. Three-Layer Row-Level Privacy Narrowing & Hard ALL/TENANT Constraint on Payroll Tables
omni-hr enables HrDataPermissionHandler and @HrAnyDataScope (supporting multi-permission-code union resolution) and layers two critical defense-in-depth red lines on top:
- Service-layer DEPT_LEADER hard narrowing: Inside HrServiceImpl, non-HR-admin roles (including department managers DEPT_LEADER) have visibility over employee records, attendance, and leave hard-narrowed to "self + direct reports (determined by manager_user_id)"—never automatically opening the entire department subtree.
- Sensitive fields & three payroll tables hard isolation: Phone numbers, ID numbers, base salary, and other sensitive fields are returned only to HR_ADMIN or holders of hr:employee:sensitive. The three payroll tables (hr_payroll_input_batch, hr_payroll_batch, hr_payroll_handoff) hard-restrict data scope to ALL or TENANT, preventing partial-scope miscalculations or omitted employees during legal-entity payroll runs.

## 2. Dedicated Flowable Leave Approval & Asynchronous Callback

omni-hr has zero sys_mq_message (no Outbox publishing) and acts solely as a consumer subscribing to workflow-domain-event for leave approval callbacks:

- Published-state pre-guard: Before an employee submits a leave request, the dedicated governed workflow model erp-hr-leave-approval must be in PUBLISHED status (DRAFT models are never auto-launched; the page retains a retry-start action).
- Direct manager first + automatic recusal fallback: Approval tasks route first to a valid direct manager holding the ERP_LEAVE_MANAGER role; if the manager is absent, self-applying, or submitting on someone's behalf in violation of separation-of-duties rules, routing automatically falls back to an authorized ERP_LEAVE_HR reviewer in the same organization.
- Idempotent async write-back: Upon approval, workflow-domain-event automatically updates the leave request status and deducts the employee's annual leave balance for the corresponding year.

![Employee leave application dialog: selecting leave type, date range, and reason to launch the erp-hr-leave-approval workflow](../images/en-US/hr-leave-apply-dialog.png)

## 3. Three-Stage Three-SHA-256-Fingerprint Tamper-Evident Payroll Pipeline

To establish an end-to-end verifiable tamper-evident chain across "attendance & leave aggregation → external payroll engine tax & social-security calculation → financial accrual & bank disbursement", omni-hr rejects "one-click payout" and enforces a three-stage, three-fingerprint handoff protocol:

```mermaid
flowchart LR
    ATT["Attendance logs + Approved leave"] --> S1["Stage 1: Freeze Input<br/>hr_payroll_input_batch<br/>Generate sourceSha256"]
    S1 -- "Export standard input JSON" --> EXT["External Payroll Engine<br/>Tax / Social Security / Net Pay"]
    EXT --> S2["Stage 2: Import & Approve Results<br/>hr_payroll_batch<br/>Verify & seal contentSha256"]
    S2 --> S3["Stage 3: Handoff to Finance Accrual<br/>hr_payroll_handoff<br/>Sync call to omni-finance with requestSha256"]
    S3 --> FIN["Finance posts payroll payable accrual voucher<br/>finance:payroll-payment approval & payout"]
```

1. Stage 1 · Freeze Payroll Input (sourceSha256): Preview aggregated attendance hours and approved leave days by legal entity (e.g., LE-PILOT-01) and payroll period (e.g., 2026-11), enter the approval reference, and freeze into an immutable hr_payroll_input_batch sealed with sourceSha256.
2. Stage 2 · Import & Approve External Payroll Results (contentSha256): Import calculated payroll results into hr_payroll_batch, binding upstream inputBatchKey and inputSourceSha256, computing full-detail digest contentSha256, and performing internal approval.
3. Stage 3 · Handoff to Finance Accrual & Bank Payout (requestSha256): Synchronously hand off to omni-finance with idempotent digest requestSha256 to post the payroll-payable accrual voucher; Finance cashiers then complete bank disbursement approval and payment voucher posting under "AP/AR & Settlement → Payroll Payment (finance:payroll-payment)".

![Three-stage payroll handoff screen: expanding Stage 1 attendance/leave preview & freeze above, and tracking batch handoff and payment status below](../images/en-US/hr-payroll-three-stage-handoff.png)

![Finance payroll payment screen: receiving HR three-stage handoff batches for payment approval, bank disbursement, and GL voucher linkage](../images/en-US/finance-payroll-payment.png)

## Further Reading

- Previous: [7. Project Accounting: WBS, Management-Basis Timesheets & HMAC Four-Layer Profitability Trimming](erp-project-profitability.en.md)
- Back to Overview: [1. ERP Architecture Panorama and Seven-Service Collaboration Boundaries](erp-architecture-panorama.en.md)
- Daily Operations: [Human Resources Tutorial](usage-hr.en.md) · Engineering Truth: [HR Service Spec](../hr.en.md)
