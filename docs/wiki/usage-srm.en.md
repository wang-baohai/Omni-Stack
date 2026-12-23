# SRM and Supplier Portal Tutorial: From Onboarding to Evaluation, Risk, and Quotations

SRM (Supplier Relationship Management) and the Supplier Portal together cover a supplier's full lifecycle — from onboarding approval, profile maintenance, performance scoring, and risk alerts to online quotations. Internal procurement teams review onboarding, control risk, and evaluate performance inside the workspace, while external suppliers use standalone portal accounts to maintain company profiles, view evaluation results, and respond to RFQs, solving everyday collaboration problems of scattered qualifications, offline onboarding approvals, undocumented performance and risks, and email-based quote reconciliation. Internal and portal identities have separate entry points, stay strictly isolated from each other, and cannot impersonate one another.

### Quick Capability Reference

| What you want to do | Where to start |
| --- | --- |
| Check supplier counts, cooperation status, and risk | Section 1: Supplier Overview |
| Create a supplier internally and follow onboarding approval | Section 2: Creation and Approval |
| Look up company profiles, 360 view, and transfer ownership | Section 3: Everyday Lookup and 360 View |
| Suspend, resume, blacklist, and eliminate suppliers | Section 4: Lifecycle State Control |
| Maintain contacts, qualification certificates, and bank accounts | Section 5: Related Resource Maintenance |
| Score suppliers and compare multi-period performance | Section 6: Performance Evaluation |
| Check risk indicators and maintain scoring criteria and thresholds | Section 7: Risk Management and Configuration |
| Invite suppliers to self-register, onboard, and use the standalone portal | Sections 8–10: Invitations, Portal, and Online Quotations |
| Handle missing permissions, data conflicts, or disallowed states | Section 11: Common Failures and Recovery |

### Who Uses It and How to Enter

Internal staff open a standalone business tab via "My Workspace → Application Catalog → Supply Chain & Sales → SRM" (or the top-bar "Applications" drawer). That tab's left menu (Supplier Overview, Suppliers, Performance Evaluations, Risk Management, Risk Indicator Config, Invitations) and top-bar search serve SRM only; switch back to the original workspace tab to return to the workspace. External suppliers sign in to the standalone portal via "Supplier Entry" on the homepage.

| Your identity | Typical responsibilities | Data scope |
| --- | --- | --- |
| SRM Administrator | Company-wide supplier, invitation, evaluation, and risk management | Authorized data within the current company |
| Procurement Manager | Suppliers, evaluations, and risks for their department and child departments | Based on actual organization and role configuration |
| Procurement Staff | Assigned suppliers and everyday maintenance | Usually records owned by the user |
| Supplier | Own company profile, evaluations, and RFQ quotations | The company associated with the current account |

A portal account must first complete onboarding and company association: registering an ordinary account alone does not grant access to company profiles, and internal administrators cannot submit portal quotations on behalf of a supplier.

```mermaid
flowchart LR
    ONBOARD["Internal or Portal<br/>Submit Company & Certs"] --> APPROVE["Workflow Approval<br/>Reject & Resubmit"]
    APPROVE --> ACTIVE["Approved Supplier<br/>Sync Master Counterparty"]
    ACTIVE --> EVAL["Periodic Evaluation<br/>4-Dim Score & Risk Alert"]
    ACTIVE --> RFQ["RFQ Invitation<br/>Online Portal Quotation"]
    RFQ -. "Fulfillment" .-> PROC["ERP Procurement<br/>Compare, Order & Receive"]
```

::: tip Integration with ERP Master Data and Procurement
Once a supplier passes onboarding approval, its standard counterparty profile automatically converges into [Master Data and Reference Data Governance Tutorial](usage-master.en.md). For downstream requisitions, quotation comparison, purchase orders, and goods receipts, continue reading [Procurement Full-Feature Tutorial](usage-procurement.en.md).
:::

## 1. Supplier Overview: See What Is Happening First

Administrators or procurement managers with overview permission open "Supplier Overview" on the left sidebar of the current application.

![Supplier overview: counts, cooperation states, and risk dashboard](../images/en-US/srm-overview.png)

Check the total supplier count, cooperation status breakdown, and high/medium/low risk dashboard first. All numbers are strictly constrained by the current account's data scope; if totals differ from expectations, verify the current tenant, account scope, and filters first.

## 2. Create a Supplier and Onboarding Approval

### 2.1 How Internal Staff Create a Supplier

Open "Suppliers" and click "New Supplier" in the top-right corner. Fill in the required supplier name and type, then complete industry, category, unified social credit code, website, and contact information, and select an internal owner within your authorized scope.

![New supplier dialog: fill in company profile and owner preview (unsubmitted)](../images/en-US/srm-supplier-create.png)

Verify the company name and credit code before saving to avoid duplicate records. Saving normally triggers onboarding approval automatically; always judge progress by the list status and approval progress rather than equating "saved successfully" with "onboarding approved".

### 2.2 Approval Flow and Resubmission After Rejection

Approvers process onboarding tasks assigned to them under "My Workspace → My Approvals". Once approved, the list status updates to "Approved", and the system automatically converts the temporary `TMP-` number into a formal code and initializes the first comprehensive risk assessment. If rejected, review the approval comments and revise the company profile first: internal staff trigger a new approval round via "More → Resubmit" on the row, while portal suppliers submit revisions from the company profile page.

## 3. Find Suppliers, View 360 Profile, and Transfer Ownership

### 3.1 Search and Filter

In "Suppliers", filter by keyword, status, rating, category, or owner. The right-side action column integrates "360 View", "View Unified Partner 360", "Edit", and the "More" lifecycle menu, and supports orthogonal dual badges for status and blacklist state.

![Supplier list: formal supplier profiles, status, and unified partner 360 entry](../images/en-US/srm-suppliers.png)

### 3.2 360 View: Review Full Details Before Communicating

Click "360 View" on a supplier row to open a right-side drawer consolidating basic information, contacts, qualification certificates, bank accounts, recent performance evaluations, and risk indicators. An empty section may mean data has not been maintained yet or the current identity lacks permission; asterisks in contact numbers or bank accounts represent normal permission-based masking.

![Supplier 360 view: full panorama of basic info, contacts, qualifications, and bank accounts](../images/en-US/srm-supplier-detail.png)

### 3.3 Edit Basic Information and Transfer Ownership

Click "Edit" to maintain name, type, industry, category, website, contact details, and region/address. Supplier rating is automatically calculated by performance evaluation rules and cannot be arbitrarily overwritten through basic editing. Authorized users can search for and transfer to an internal owner in the edit dialog — the system strictly isolates identities so supplier portal accounts never appear as internal owner candidates, preventing cross-boundary privilege escalation.

## 4. Suspend, Resume, Blacklist, Eliminate, and Delete

Open the "More" dropdown menu on the corresponding row; available actions depend on the supplier's current status and your functional permissions:

| Current situation | Available action | What to confirm afterward |
| --- | --- | --- |
| Under approval and this round must end | The actual initiator withdraws or cancels approval with permission | Original to-do tasks end and the supplier returns to pending state |
| Approved, pausing cooperation temporarily | Suspend | List shows Suspended |
| Suspended, resuming cooperation | Use the Resume action for the suspended state | List shows Approved again |
| Approved or Suspended, prohibiting cooperation | Add to Blacklist (orthogonally records `pre_blacklist_status` and `blacklisted=1`) | List displays both the original status and blacklist badge, broadcasting synchronously to Master Data and downstream guardrails |
| Blacklisted, allowing cooperation again | Use the dedicated Remove from Blacklist action | Accurately restores the pre-blacklist state (Approved returns to Approved; Suspended returns to Suspended) |
| Approved or Suspended, deciding to terminate cooperation | Eliminate | Shows Eliminated while preserving complete business history |

Resuming from suspension and removing from blacklist are two separate commands and cannot be mixed. Eliminated is a formal terminal state with no ordinary recovery entry, and deleting historical records cannot be used to "reset the process".

## 5. Maintain Contacts, Qualifications, and Bank Accounts

Open the resource maintenance drawer via "More → Related Resources" on a supplier row and switch across the **Contacts, Qualifications, and Bank Accounts** tabs:

| Resource | Key fields to fill in and verify | Business constraints |
| --- | --- | --- |
| Contacts | Name, department, title, contact details, role, and primary contact flag | Only 1 primary contact is retained per supplier |
| Qualifications | Qualification name, certificate number, issuing authority, issue date, and expiry date | Expiry date cannot precede issue date; certificate changes trigger qualification risk recalculation |
| Bank Accounts | Account holder, account number, bank, branch, and default account flag | Only 1 default account is retained per supplier; account numbers are masked according to permissions |

![Contact maintenance: primary contact badge and create, edit, and delete actions](../images/en-US/srm-contacts.png)

![Qualification maintenance: certificate number, issuing authority, validity dates, and enabled status](../images/en-US/srm-qualifications.png)

![Bank account maintenance: default badge, bank, and branch details](../images/en-US/srm-bank-accounts.png)

## 6. Performance Evaluation: Track Multi-Period Changes from a Single Score

### 6.1 Start an Evaluation and View Details

Open "Performance Evaluations" to filter historical periodic evaluation records by supplier, or click "New Performance Evaluation" to score an approved supplier that already has an assigned owner. The default model covers four dimensions: Quality (30%), Delivery (30%), Price (20%), and Service (20%).

![Performance evaluation list: evaluation period, weighted total score, and rating](../images/en-US/srm-evaluations.png)

Click "Details" to verify each dimension's score, weight, remarks, and weighted total. Every new period is archived independently without overwriting historical results.

![Performance evaluation detail: four dimension scores, weights, and weighted total](../images/en-US/srm-evaluation-detail.png)

### 6.2 Total Score and Rating Mapping

| Weighted total score | Evaluation rating |
| --- | --- |
| 90 and above | Strategic |
| 75 to below 90 | Preferred |
| 60 to below 75 | Qualified |
| Below 60 | Eliminated |

"Eliminated" here is a performance evaluation conclusion and does not automatically trigger the supplier lifecycle "Eliminate" action; terminating cooperation remains an independent decision made by authorized staff in Suppliers.

## 7. Risk Management: Check Indicators Before Understanding Overall Level

### 7.1 Risk List and Indicator Details

Open "Risk Management" to filter by overall risk level and review each supplier's risk score, assessment timestamp, and history tracking entry. The overall level is determined by summing the scores of enabled indicators and comparing the total against the configured overall threshold intervals.

![Risk management list: overall risk level, total score, and detail entry](../images/en-US/srm-risks.png)

Click Details to inspect the six risk indicators (such as Financial, Compliance, Supply, Cooperation, Quality, and automatically calculated Qualification Certificate risk). Manual indicators can be updated according to scoring criteria to trigger recalculation, whereas automatic indicators like qualification certificates should be driven by maintaining genuine certificates in Section 5.

![Risk detail: actual indicator scores and current overall result](../images/en-US/srm-risk-detail.png)

### 7.2 Maintain Indicator Types, Scoring Criteria, and Overall Thresholds

Administrators open "Risk Indicator Config" to maintain indicator types on the left, manage scoring criteria for the selected type on the right (higher score means higher risk), and configure the Low/Medium/High overall score threshold intervals at the bottom. After adjustments, be sure to click "Save Thresholds" and verify there are no gaps or overlaps; configuration changes do not rewrite historical assessment snapshots and require triggering a new risk assessment as needed.

![Risk indicator config: indicator types, scoring criteria, and overall risk mapping thresholds](../images/en-US/srm-risk-config.png)

## 8. Invitation Management: Prepare the Onboarding Entry Internally

Authorized internal staff open "Invitations", configure the validity period and maximum usage count, and securely deliver the one-time invitation token to the target supplier contact after creation. The list only displays masked status, expiry time, used count, and current state (Active / Used Up / Expired / Revoked) without exposing the raw plaintext token long term; unused invitations can be revoked at any time.

![Invitation management: validity period, usage count, and current invitation status](../images/en-US/srm-invites.png)

## 9. Supplier Portal: Account Registration, Onboarding, and Self-Service

### 9.1 Two-Step Account Registration and Company Onboarding

After registering a portal account via "Supplier Entry" on the homepage, external suppliers must still submit a company onboarding application using a valid invitation token provided internally. Onboarding proceeds in three stages: "Application Accepted → Portal Role & Company Association Completed → Internal Onboarding Approval Passed". If role assignment fails, retry on the page once resolved; after association completes, sign in again to refresh portal permissions.

### 9.2 Company Profile and Performance Evaluations

After signing in to the supplier portal, verify your company code, unified social credit code, and onboarding status on the "Company Profile" tab, and maintain editable fields such as website, phone, email, region, and address (an ordinary save does not re-trigger onboarding approval; resubmit for review via the resubmission entry only when rejected).

![Supplier portal company profile: own company details and approved onboarding status](../images/en-US/srm-portal-profile.png)

Switch to the "Performance Evaluations" tab for read-only access to multi-period performance scores and ratings published by the internal team for your company.

![Supplier portal performance evaluations: historical period scores and ratings for your company](../images/en-US/srm-portal-evaluation.png)

## 10. Portal RFQ Quotations: Respond to Procurement Invitations

Switch to the portal "RFQ Quotations" tab to view all procurement RFQ invitations sent to your company (for example **RFQ-1-1**, currently in "Quoted" status with a total quotation amount of `CNY 1535`). Click the action column to open quotation details and submit or revise your quotation using the latest version number.

![Supplier portal RFQ quotations: invited RFQ list and current quotation amount](../images/en-US/srm-portal-quotation.png)

Quotation constraints and failure retry rules:
- You must enter a positive unit price, delivery lead time in days, and a quotation validity time no earlier than the RFQ deadline for every material line; quantities are locked by the RFQ and cannot be altered;
- If submission is locked due to a network timeout, use "Retry Same Request" to preserve idempotency, or click "Refresh Quotation Status" first to check the version saved on the server;
- Once an RFQ reaches its deadline, is cancelled, or is awarded, the portal retains read-only historical visibility only and no longer permits edits or submissions.

## 11. Permission Boundaries and Common Failure Recovery

Ordinary internal employees without SRM permissions trigger a 403 Access Denied response when directly visiting supplier management routes, ensuring clear isolation between internal/external identities and role boundaries.

![Access denied: ordinary employee visiting supplier management triggers 403](../images/en-US/srm-employee-403.png)

| What happened | What to check first | Next step |
| --- | --- | --- |
| Empty list | Current tenant, filter criteria, and account data scope | Clear filters and confirm owner and organization authorization |
| No permission or 403 error | Whether signed in with the right identity and whether portal association is active | Switch back to your own authorized entry point; never borrow another account |
| Cannot find an owner | Whether the target is a valid internal employee within assignable scope | Portal accounts not appearing in internal candidates is normal isolation |
| Page says record has changed | Whether updated in another window or by a colleague | Refresh to load the latest version number before submitting |
| Action disallowed in current state | Current cooperation status, blacklist badge, and approval initiator | Use the dedicated command for that state (such as Remove from Blacklist) |
| Portal shows no RFQ or blocks quoting | Company onboarding status, invitation eligibility, deadline, and RFQ status | Contact procurement to verify invitation and deadline without crossing boundaries |

<details>
<summary>Verification Boundaries and Screenshot Notes</summary>

- All 17 sets of four-language screenshots in this tutorial were captured via Playwright in a live local Docker runtime using the standard `1440×900` new shell, featuring formal seed suppliers ("华信精密制造有限公司" and "远启新材料股份有限公司") and a live `RFQ-1-1` quotation sample; controlled short-lived test sessions do not represent human CAPTCHA sign-in.

</details>
