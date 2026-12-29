# Approval Workflow Tutorial: Visual Modeling, Version Publishing, Multi-Approver Countersigning, and Analytics

Every company needs manager approvals for leave requests, procurement, supplier payments, price adjustments, and asset disposals. Relying on chat messages, emails, or paper signatures quickly leads to four everyday headaches: nobody knows whose desk a request is stuck on, approvals stall when a manager is on leave, every rule tweak requires developers to change code, and no audit trail exists afterward.

Omni-Stack's **Workflow Engine (Approval Workflows)** turns approval rules into visual flowcharts and brings initiating, approving, countersigning, adding/removing signers, delegating, rejecting, withdrawing, and efficiency dashboards into one unified interface. Business administrators can adjust approval chains without writing code, and every colleague can process all pending tasks from a single workspace screen.

## 1. Five Core Concepts Explained Simply

| Common Term | Plain-English Explanation | Problem It Solves |
|---|---|---|
| Process Model & Draft/Published Dual Versions | The flowchart you are editing is a "Draft"; it only takes effect for live requests once you verify and click "Publish" | Editing a workflow never disrupts in-flight requests—existing requests finish on the old version while new requests follow the new version |
| Countersign (All Approve) vs. Any-One Approval | Countersign requires every approver at a step to approve before moving on; Any-One passes as soon as any single approver approves | Balances strict collective review for high-risk documents with fast turnaround for routine requests |
| Add Signer / Remove Signer / Delegate | Temporarily invite an extra specialist mid-review (Add Signer), remove a redundant reviewer (Remove Signer), or hand off a task to a backup colleague (Delegate) | Handles real-world exceptions like business trips or ad-hoc consultations with a full audit trail instead of informal workarounds |
| Reject & Withdraw | An approver can "Reject" an incomplete or incorrect document back for revision; the initiator can actively "Withdraw" a request before final completion if they spot a mistake | Prevents erroneous documents from continuing down the chain or forcing a full void-and-recreate |
| Process Instance & Progress Tracking | Every submitted business document spawns an independent "process instance" that highlights the active step in real time | Lets initiators and managers see at a glance who holds the document and how long it has been waiting |

```mermaid
flowchart LR
    M["1. Draw Flowchart<br/>Create model & save draft"] --> V["2. Validate & Publish<br/>Block broken configs before go-live"]
    V --> S["3. Submit Business Request<br/>Leave / Procurement / Payment / Pricing"]
    S --> A["4. Workspace Approval Actions<br/>Approve / Reject / Add Signer / Delegate / Withdraw"]
    A --> T["5. Progress & Analytics<br/>Full audit trail + turnaround dashboard"]
```

## 2. Visual Modeling, Validation, and Dual-Version Publishing

- Target Roles: Workflow Administrator, Business Rule Owner, Super Administrator.
- Where to Enter: My Workspace → Application Catalog → Platform & Governance → Workflow → Process Models.

### 2.1 Creating a Process Model and Canvas Design

Open the "Process Models" ledger to browse all approval models by category along with their draft and published version statuses. Click "New Model", fill in the model key, name, and business category, and launch the visual flowchart designer. Drag and drop approval steps onto the canvas, and use the right-hand panel to configure candidate roles, Any-One / Countersign rules, and fallback strategies for each step.

![Process Models ledger: view all approval models along with draft and published version statuses in one place](../images/en-US/workflow-models.png)

![New process model form: configure model key, name, and business category](../images/en-US/workflow-ui-model-create-form.png)

![Visual workflow designer canvas: drag approval steps and configure candidate roles and countersign rules on the right](../images/en-US/workflow-ui-model-initial-canvas.png)

### 2.2 Pre-Publish Validation and Version History

Click "Validate" before publishing to check for missing connectors, unconfigured approvers, or invalid nodes—if anything is incomplete, the system displays a clear error message and blocks publishing so broken workflows never reach production. Once validation passes, click "Publish" to generate an incremented active version while keeping all historical versions intact for future reference.

![Pre-publish workflow validation: automatically checks connectors and approver configuration completeness](../images/en-US/workflow-ui-model-validation.png)

![Process model version history ledger: preserves drafts and every published version so old and new requests never interfere](../images/en-US/workflow-model-versions.png)

### 2.3 Viewing Published Process Definitions and Process Instances

After publishing a model, open "Process Definitions" to view all active workflow versions across the tenant. In "Process Instances", search every running or completed request by document number and status, and click details to inspect the live active step and complete approval history.

![Published process definitions list: view all currently active approval workflow versions across the tenant](../images/en-US/workflow-definitions.png)

![Process instances ledger: track all running and completed approval instances by document and status](../images/en-US/workflow-instances.png)

![Visual document approval progress view: see completed steps, current pending approver, and upcoming path at a glance](../images/en-US/workflow-instance-progress.png)

## 3. Daily Approval Actions: Approve, Reject, Countersign, Add Signer, Delegate, and Withdraw

- Target Roles: All Employees (initiate and withdraw), Line Managers and Specialized Approvers (review and decide).
- Where to Enter: My Workspace → top secondary navigation "Pending Approvals".

Open the "Pending My Approval" tab and click a document to open the approval form. Review the request details and prior comments on one screen, then take the appropriate action:

![Workspace pending approval form: review request details, enter comments, and choose Approve, Reject, Add Signer, or Delegate](../images/en-US/workflow-ui-approval-form.png)

- **Fast Pass with Any-One Approval**: At a multi-person Any-One step, as soon as any single approver clicks "Approve", pending tasks for the remaining approvers at that step clear automatically and the document advances immediately.

![Any-One approval progress view: automatically advances and closes remaining peer tasks once any approver agrees](../images/en-US/workflow-ui-any-auto-approved-progress.png)

- **Collective Review with Countersigning**: A countersign step requires every assigned approver to approve before advancing; while reviews are still in progress, the progress view clearly shows how many have approved and who is still pending.

![Countersign live progress view: transparently shows approved votes and remaining pending countersigners](../images/en-US/workflow-ui-all-partial-progress.png)

- **Add Signer / Remove Signer / Delegate**: For cross-department cases, click "Add Signer" directly from the approval dialog to bring in an extra reviewer, or click "Delegate" to hand the task to a backup colleague. Every change is recorded verbatim in the approval history table.

![Add-signer record in approval history: preserves who added which colleague, when, and their approval comments](../images/en-US/workflow-teaching-add-signer-records.png)

![Delegation record in approval history: clearly records the original approver, delegatee, and final decision](../images/en-US/workflow-teaching-delegate-records.png)

- **Reject and Initiator Withdraw**: When an approver clicks "Reject" with a reason, the request immediately returns and notifies the initiator. Before final completion, the initiator can also actively "Withdraw" the request; all rejection and withdrawal reasons are permanently recorded for audit review.

![Rejection audit trail in approval history: preserves the rejected step, operator, and return reason](../images/en-US/workflow-teaching-reject-records.png)

![Initiator withdrawal audit trail: shows withdrawal timestamp, reason, and final state](../images/en-US/workflow-teaching-withdraw-records.png)

## 4. Workflow Statistics and Approval Efficiency Dashboard

- Where to Enter: Workflow → "Workflow Statistics".
- Problem It Solves: Helps management see how many approval requests are submitted each month, average turnaround times, and which workflows accumulate bottlenecks or overdue tasks—so approval layers can be streamlined with real data.

![Workflow statistics dashboard: summarizes request volume, approval rates, and turnaround trends across processes](../images/en-US/workflow-stats.png)

## Under-the-Hood Portal

- Want to learn how the workflow engine was selected, how dual-version publishing prevents concurrency conflicts, how multi-instance countersign completion conditions are evaluated accurately, and how approval outcomes are reliably written back to business microservices? Read [Approval Workflow Principles](workflow-principles.en.md).
- Previous tutorial: [Platform Tutorials in Pictures](usage-platform.en.md) · Next tutorial: [Daily Operations, Scheduled Jobs, and Monitoring & Alerting Tutorial](usage-ops-monitor.en.md).
