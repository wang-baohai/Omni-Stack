# Platform tutorials in pictures: site, workspace, system, dictionaries, jobs, and approvals

Omni-Stack's platform foundation serves as the unified storefront and governance hub for all enterprise applications: externally it offers a sign-in-free project Wiki home and supplier portal entry, while internally it provides the "My Workspace" launchpad alongside six core capabilities — user permissions, dictionaries & codes, operations & auditing, scheduled jobs, and approval workflows — solving everyday issues of scattered entry points, fragmented todos, unclear permission boundaries, and inconsistent dictionary enums. This tutorial is for every colleague using the platform day to day, guided entirely by real screens and step-by-step screenshots — no code or deployment.

| Platform Capability | Problem Solved | Section |
| --- | --- | --- |
| Site & Dual-Entry Sign-In | Read docs without signing in; route internal staff and suppliers separately | Section 1: The site and sign-in entries |
| My Workspace | Scan todos and 4 business signals on one screen; reach 16 apps across 5 domains | Section 2: Cloud Console Workspace |
| System & Security Governance | Maintain users, roles, organizations, tenants, audit logs, and security policies | Section 3: System management |
| Dictionaries & Codes | Centrally maintain controlled enum dropdowns and refresh cache immediately | Section 4: Dictionaries & Codes |
| Operations & Async Messages | Trace business operation logs; inspect and resolve abnormal async messages | Section 5: Operations |
| Jobs & Approval Flows | Manage personal and system scheduled jobs; inspect published workflows and instances | Sections 6 & 7: Jobs and Approvals |

::: tip What Four Common Identities See
- Administrator: sees all deployed 5 business domains, 16 applications, and platform governance menus, plus the operations dashboard /admin/dashboard.
- Ordinary Business User: lands on /workspace by default and only sees authorized business signals and modules (navigating directly to /admin/dashboard automatically falls back to /workspace).
- Asset User: sees only the "My Assets" self-service view.
- Supplier: enters the standalone portal via "Supplier Entry" and cannot see any internal management menus.
:::

```mermaid
flowchart LR
    HOME["Public Wiki Home<br/>Open Docs & Dual Entry"] -- "Internal Login" --> WS["My Workspace<br/>Todos / Apps / Approvals"]
    HOME -- "Supplier Entry" --> PORTAL["Supplier Portal<br/>Profile / Eval / Quotes"]
    WS -- "New Tab" --> APP["5 Domains, 16 Apps<br/>Local Sidebar & Search"]
```

## 1. The site and sign-in entries

### 1.1 Read the project Wiki without signing in

What you want to do: learn about the project and read tutorials, then find the sign-in and supplier entries.
Who can do it: everyone, no sign-in required.
Where to start: open `http://localhost:3000` in a browser.

![Wiki home: light-mode unified top bar with Omni-Stack branding, language switcher, theme switcher, Supplier Entry, and Login buttons; below it, the 14-group chapter sidebar and project Wiki body](../images/en-US/platform-site-home.png)

What you will see: Home uses light mode by default (the frontend application default theme is light), with a unified top bar displaying the “Omni-Stack” brand, language switcher, theme switcher, “Supplier Entry”, and “Login” buttons; directly below are the 14-group chapter sidebar on the left, the project Wiki body in the centre, and the on-page outline on the right. Click any left group or reading entry in the body to open an article, use search to locate content quickly, and use the right outline to jump to a section. “Login” at the top right opens internal sign-in, while “Supplier Entry” opens the supplier portal. Signed-in internal users still read the same Wiki here. If you have workspace access, “My Workspace” is the account area's only business entry; clicking it opens a new browser tab and keeps the Wiki home tab open.
How to recover: if the document cannot load, use the page's retry button or open the Wiki separately. If the whole site is unreachable, confirm that the application is running and that the address and port match your environment, then reload. Avoid repeated sign-in submissions.

### 1.2 Signing in as an administrator

What you want to do: sign in, open My Workspace and find the available platform applications.
Who can do it: colleagues with an administrator account.
Where to start: “Login” on the home page, or open the sign-in page directly.

![Centred sign-in form with tenant, account, password and CAPTCHA; enterprise SSO, device and social entries below](../images/en-US/platform-login.png)

What to click and fill in: select the account's tenant, enter the account and password, type the current CAPTCHA characters (click the image to replace it), then submit.
What you will see: a normal sign-in from the home page returns to the Wiki home when no return page was specified. Your account appears at the top; select “My Workspace” to enter the business workspace. If you originally opened a protected page, sign-in returns you there. Your permissions determine the available applications and management menus.

How to open a business module next: choose a module in the workspace's “Application Catalog” or “Applications” drawer. The browser opens a new business tab and keeps the original workspace tab. The business page shows only its module menus and searches only that module; it has no global Applications button, other-module candidates, or home/workspace return button. To return to your workspace, switch to the original workspace tab or close the business tab you just opened.

How to recover: if the CAPTCHA is rejected, fetch a new image and retype it — the old CAPTCHA is invalid immediately. If the password is rejected, check case and input method instead of retrying repeatedly. If the account is disabled, ask an administrator to confirm its status.

### 1.3 Self-service registration

What you want to do: let a new colleague create an account, then have an administrator assign roles.
Who can do it: new colleagues in a tenant that permits self-registration. Internal account registration does not require a supplier invitation token.
Where to start: the “Register” entry below the sign-in form.

![Unsubmitted registration form: account, password, confirmation, optional nickname/email, tenant and CAPTCHA](../images/en-US/platform-register.png)

What to click and fill in: enter the account and password twice, optionally add nickname/email, select the correct tenant, then enter the CAPTCHA and submit. This screenshot does not submit the form or prove an account was created.
What you will see: the account can sign in, but it only has the base identity and sees no business menus; an administrator must add roles and the organization later in user management.
How to recover: if the account already exists, pick another name; if the CAPTCHA is rejected, fetch a new image; if registrations are rate-limited, try again later instead of scripting bulk registrations.

### 1.4 Suppliers signing in and registering through the portal

What you want to do: let a supplier work only in the portal — profile, evaluation and quotation — without touching internal management pages.
Who can do it: supplier contacts. Create an account first if needed; company enrollment separately requires a valid invitation and does not happen automatically during account registration.
Where to start: “Supplier Entry” on the home page, or open the portal sign-in page directly.

![Supplier portal sign-in: a separate entry from internal sign-in, with its own guidance](../images/en-US/platform-portal-login.png)

![Supplier account registration: tenant, account, password twice and CAPTCHA; company details are entered later](../images/en-US/platform-portal-register.png)

What to do: this form creates only an authentication account. Sign in through the portal and use the invitation token to apply for company enrollment. Approved enrollment, the supplier role and an active account association are needed for the authorized profile, evaluation and quotation functions.
What you will see: an enrolled supplier enters its own portal without internal management menus. Typing an internal address does not grant access. These two images show unsubmitted entry forms, not successful enrollment or approval.
How to recover: check the sign-in tenant, invitation expiry, enrollment review and account association with your procurement contact. Do not register the same company repeatedly.

### 1.5 Device authorization

What you want to do: sign in on a device that has no browser.
Who can do it: colleagues who need to sign in.
Where to start: the “Device Authorization” entry on the sign-in page.

![Device authorization: a real short-lived user code, QR code, countdown and waiting state](../images/en-US/platform-device.png)

What to do and expect: open the current verification address on another device where you can sign in, or scan the current QR code. Check the request before confirming, then wait on the original device. This image shows waiting, not completed authorization. Its address belongs to the Docker network; use your deployment's reachable address, and never copy the expired code, QR code or example URL.
How to recover: if the code expires, start again; never confirm a request you do not recognize on an unfamiliar device.

### 1.6 Authorization consent

What you want to do: confirm that a third-party application may access certain information on your behalf.
Who can do it: colleagues signing in through a third-party application.
Where to start: the sign-in flow redirects here automatically.

![Authorization entry before sign-in: choose a tenant, enter credentials and CAPTCHA, then continue](../images/en-US/platform-consent.png)

What to do and expect: sign in through a flow initiated by a legitimate application, then review the application and requested scopes before deciding whether to consent. The screenshot shows only the pre-login entry, without a scope list or successful grant. Displaying this form does not mean the application has received permission.
How to recover: if the request is reported as invalid, start the sign-in again from the original application; do not assemble the address by hand and retry.

### 1.7 Social sign-in callback (real external account connection not verified here)

What you want to do: sign in with an external platform account.
Current state: a real external-provider account connection was not completed here. Opening a callback without a legitimate authorization context only shows a login or rejection state; it proves neither success nor failure of the complete social flow. After configuring the provider, start authorization through the normal entry. This project's own OAuth2 sign-in and a real external social-provider connection are separate flows.

### 1.8 No permission, and pages that do not exist

What you want to do: understand what happened when you were blocked, and who to ask.
Who can do it: any identity can run into this.
Where to start: an ordinary employee opening a management page, or anyone typing an address that does not exist.

![Private permission denial for an ordinary employee, without cross-module menus or Home/Workspace entries](../images/en-US/platform-access-denied.png)

![Public anonymous 404 for a wrong address, with Home and Back buttons](../images/en-US/platform-not-found.png)

What you will see: private permission denial hides the target content and provides no Home, Back or Workspace buttons. Switch to the original Workspace tab or close the business tab. A wrong public anonymous address uses a separate 404 with Home/Back recovery; these are different contexts.
How to recover: check whether you are using the wrong identity (for example an employee account opening a management page). If you genuinely need access, ask an administrator to grant the menu to your role — do not share an administrator account.

### 1.9 Recovering from a menu load failure

What you want to do: recover the workspace when menu loading fails.
What you will see: the workspace reports that the feature menu failed to load and offers a retry; the application directory is empty.
How to recover: click “Reload” on the page. The directory returns after loading succeeds. If retries keep failing, ask an administrator to check service status instead of refreshing the browser repeatedly and creating duplicate requests.

## 2. Cloud Console Workspace (Action & Business Signals First)

Clicking "My Workspace" on Home opens a new browser tab while keeping the Wiki tab open. The workspace top uses a 52px centered-search header + 46px sticky secondary nav, split into 4 clear views: Overview (overview) / Application Catalog (apps) / Pending Approvals (approvals) / Personal Jobs (jobs). Approvals and personal jobs mount lazily on first click so initial load makes no redundant requests.

### 2.1 Overview Launchpad (2 System Stat Cards + 4 Business Signal Cards)

- What you want to do: scan pending todos, job/workflow stats, and actionable signals across CRM, SRM, Procurement, and Assets in 3 seconds at the start of the day.
- What you will see: the main column displays "Todos & Status", 2 system stat cards (Job Stats, Workflow Stats), and a full set of 4 business signal cards (CRM Sales Follow-up, SRM Supplier Governance, Procurement Fulfillment Todos, Asset Disposal & Transfer). The right rail pins your account roles, Top 6 recent visits (with an "All Applications" shortcut), and Favorites.

![New workspace overview launchpad: main column focused on todos, 2 system stat cards, and 4 business signal cards; right rail for account, recent visits, and favorites](../images/en-US/platform-workspace.png)

### 2.2 Full-Width Application Catalog & Top-Bar "Applications" Drawer (5 Domains, 16 Apps)

- Where to start: click "Application Catalog" in the secondary nav, or click "Applications" at the top-left of the header from any view to open the global drawer.
- What you will see: workspace overview statistics and business signal cards are aggregated directly by the frontend from read-only endpoints of the corresponding microservices (omni-base does not act as a workspace BFF). Both "Application Catalog" and the top-bar "Applications" drawer share the same source and organize all 16 application modules across 5 business domains:
  - Finance & Tax (1): Finance (17 pages)
  - Supply Chain & Sales (5): CRM, SRM, Procurement, Inventory, Sales
  - Manufacturing & Projects (3): Asset Management, Manufacturing, Project Management
  - HR & Organization (1): Human Resources
  - Platform & Governance (6): System Management, Dictionaries & Codes (formerly Basic Data), Job Scheduler, Monitoring, Workflow, Master Data (8 pages)

![Workspace standalone full-width application catalog: all 16 apps grouped across 5 business domains, with Master Data under Platform & Governance](../images/en-US/platform-workspace-apps.png)

![Top-bar global application drawer: one-click launch from any workspace view, with domain and keyword filtering](../images/en-US/platform-app-drawer.png)

- How to open a business module: clicking any module card or search result opens that module in a new business tab while keeping the original workspace tab open. Standalone business pages show only that module's sidebar and local search, with no cross-module switcher; switch back to the workspace tab to open another module.

### 2.3 Full-Width View for "Pending Approvals"

- Where to start: click "Pending Approvals" in the secondary nav, or "Pending My Approval → View Details" on Overview.
- What you will see: full-width "Pending My Approval", "Initiated by Me", and "Completed by Me" tabs, no longer cramped side by side with the jobs table.

![Workspace standalone pending approvals view: full-width pending, initiated, and completed task lists](../images/en-US/platform-approvals.png)

### 2.4 Full-Width View for "Personal Jobs"

- Where to start: click "Personal Jobs" in the secondary nav, or "My Jobs → View Details" on Overview.
- What you will see: full-width management of your own scheduled jobs (create, edit, pause/resume, run now, view logs, delete) with single-line action buttons that do not wrap. For full scheduling and recovery steps, see [Distributed Scheduled Jobs Usage Guide](distributed-jobs-usage.en.md).

![Workspace standalone personal jobs view: full-width filters, toggles, and single-line action column](../images/en-US/platform-jobs.png)

::: warning Default Landing Boundary for /admin/dashboard
/admin/dashboard is scoped to operations permissions (`system:*` / `monitor:*`) and displays the tech stack and monitoring summary only for platform administrators; pure business accounts visiting /admin/dashboard are automatically redirected back to the /workspace launchpad.
:::

## 3. System management

### 3.1 User management

What you want to do: create colleague accounts, assign roles and disable accounts of people who have left.
Who can do it: administrators.

![User list: account, nickname, contact, status and actions; contact data has an additional mask](../images/en-US/platform-users.png)

![Unsubmitted Create User dialog: account, password, nickname, email, phone and tenant; background contacts use native redaction](../images/en-US/platform-user-dialog.png)

What to click and fill in: click “Create User” at the top right, fill in the account, password and basic information, choose the tenant and confirm. A duplicate account is refused and an empty password cannot be submitted.
What you will see: after an actual successful creation, the user appears with the base identity and needs the required roles assigned. The blank form in this image has not created a user.
How to recover: if the user name already exists, choose another; if the password is required, fill it in. After assigning roles, ask the colleague to sign in again — an existing session does not gain new permissions automatically.

### 3.2 Role management

What you want to do: define the menus and action scope for a class of positions.
Who can do it: administrators.

![Role management list: role name, data scope and actions](../images/en-US/platform-roles.png)

What to do and expect: the list shows data scope such as all data, department or self. Edit maintains basic information and selects the scope. Use the separate “Assign Functional Permissions” for menus/actions; “Assign Data Permissions” selects organizations only when the scope is Custom. Role names are shared business data and do not translate when the interface language changes.
How to recover: if a colleague cannot see menus after authorization, ask them to sign in again first. Do not “fix” an individual account by editing shared grant data; check the role and organization first.

### 3.3 Organization management

What you want to do: maintain the department tree and keep people attached to the right department.
Who can do it: administrators.

![Organization, department and workgroup tree; the root's name is existing business data](../images/en-US/platform-orgs.png)

What you will see: organizations, departments and workgroups have parent/child relationships. Creating a department does not assign people automatically; membership is maintained separately. Department-based data scope combines membership with this tree. The root named Default Tenant is an organization, not a tenant-switching control.
How to recover: check people and business-data ownership before moving or deleting an organization. Verify the effect in a test organization rather than deleting one still in use.

### 3.4 Tenant management

What you want to do: view and manage tenant information.
Who can do it: administrators (some tenant operations are reserved for super administrators).

![Tenant management: tenant list and configuration entries](../images/en-US/platform-tenant.png)

What you will see: tenant and initialization status are listed here; selecting a row does not switch your current identity. To use another tenant, sign in again with a legitimate account for that tenant. Each tenant's users and business data remain subject to its authorization boundary.
How to recover: if expected data is missing, confirm the current tenant first instead of assuming data loss.

### 3.5 OAuth2 clients

What you want to do: manage third-party applications allowed to connect.
Who can do it: administrators.

![OAuth2 clients: client list and configuration entries](../images/en-US/platform-oauth2.png)

What you will see: application name, client identifier, grant types, redirect URI and the PKCE requirement. This page has no client-disable control or status column. It manages applications connecting to this project's authorization server, rather than configuration for GitHub, Google or other social providers.
How to recover: check the client identifier, allowed grant, exact redirect URI and PKCE requirement. A real social-provider connection also needs that provider's legitimate configuration; see 1.7.

### 3.6 Audit log, login records and authorization records

What you want to do: trace who did which security-related action and when.
Who can do it: administrators.

![Audit log: event type, user name, source address, description and time](../images/en-US/platform-audit.png)

![Read-only login list with result, method and source address by time; further rows continue below](../images/en-US/platform-login-record.png)

![Authorization records: OAuth2 client grant history](../images/en-US/platform-auth-record.png)

What you will see: the audit log lists sign-in success/failure and role assignment/revocation in reverse time order. Login records are a read-only projection, defaulting to seven days with a ninety-day maximum per query. Authorization records show client, authorized user, grant type and scopes; a record ID is not an access token. None can be edited here. The page redacts source addresses, and dedicated test sign-ins also leave real audit records.
How to recover: use the time range and event filters allowed by the page. Do not alter the database or manually back-fill audit records.

### 3.7 Online users

What you want to do: view current sessions and, when necessary, take an abnormal session offline.
Who can do it: administrators.

![Online users: session list and force-offline action](../images/en-US/platform-online.png)

What you will see: user ID, username and session Token ID, without a sign-in-time column. Session identifiers are masked in this image. Force-offline requires the user to sign in again; this capture did not perform that action.
How to recover: the action only affects the session, not the account; after a mistake, ask the person to sign in again.

### 3.8 System configuration and XSS protection

What you want to do: adjust this tenant’s login-failure protection policy and maintain cross-site scripting protection rules.
Who can do it: administrators.

![System configuration: login-failure lockout threshold and counting window](../images/en-US/platform-config.png)

![XSS protection: switch and rule list](../images/en-US/platform-xss.png)

What you will see: the lockout threshold and counting window can only be tightened within the form's limits. Newly created failure windows use the saved policy; existing windows retain their creation-time policy and expire naturally without resetting. The XSS page manages filtering rules and its switch. The actual screenshot has the global switch off while rules remain enabled; this is not a recommended configuration, and capture changed neither.
How to recover: note the original value before changing it and restore it if something looks wrong; do not adjust it during peak hours when the impact is unclear.

## 4. Dictionaries & Codes (Formerly Basic Data)

- What you want to do: centrally maintain controlled enum dropdowns across the platform — such as procurement/SKU units proc_material_unit, SKU categories md_sku_category, asset categories asset_category, and supplier categories srm_supplier_category.
- Where to start: Workspace "Application Catalog" → "Platform & Governance" → "Dictionaries & Codes" → "Dictionary Management".

![Dictionaries & Codes management page: select dictionary type on the left, maintain controlled items and refresh cache on the right](../images/en-US/platform-dict-encoding.png)

What to do and expect: select a dictionary type on the left, then view and maintain its items on the right. After adding or editing items, always click "Refresh Cache" so business form dropdowns update immediately. For cross-module legal entities, SKUs, and counterparty master records, see [Master Data & Reference Data Governance Tutorial](usage-master.en.md).

## 5. Operations

### 5.1 Operation logs

What you want to do: see who performed the operations covered by the application's recording rules.
Who can do it: administrators.

![Operation logs: module, operator, result and time](../images/en-US/platform-operlog.png)

What you will see: recorded queries, creates, updates and deletes by module; the image contains real query records. Not every query is automatically recorded. Authentication behaviour belongs to security audit/login records. Reading an endpoint with operation logging may itself produce a log and an asynchronous collection message.
How to recover: if a record is missing, first confirm the action actually succeeded, then check the time and module filters.

### 5.2 Message records

What you want to do: inspect asynchronous message delivery and handle messages that reached the dead-letter state.
Who can do it: administrators.

![Message records: status, retry count and actions](../images/en-US/platform-mq-messages.png)

::: warning Aggregation Scope Boundary
The current "MQ Messages" page backend (MqMessageAggregationServiceImpl) aggregates Outbox messages only from omni-base and omni-crm, and does not include messages from the remaining 9 Outbox-enabled services (omni-auth, omni-workflow, omni-srm, omni-procurement, omni-asset, omni-master, omni-inventory, omni-finance, omni-sales). To troubleshoot async message backlogs or dead letters in other business services, use the Grafana "MQ and Outbox" dashboard, the corresponding service's internal endpoint, or its database Outbox table.
:::

What you will see: the page displays PENDING, SENT, FAILED, DEAD_LETTER, and SKIPPED states for omni-base and omni-crm; both FAILED and DEAD_LETTER messages can be resent according to permissions, and dead letters can also be marked as skipped. Pending has not reached the broker; Sent means the sender successfully handed it to the broker, without proving that the receiving business operation completed.
How to recover: when a message stays pending, first confirm the scheduler and message service are healthy; before resending, confirm whether the business side effect already happened so you do not process it twice.

## 6. Jobs

### 6.1 Personal job types

What you want to do: define the job types colleagues can create.
Who can do it: administrators.

![Job type list and create entry; the create form is not open](../images/en-US/platform-job-types.png)

What you will see: a type determines the template available for personal jobs, and creation requires a type code and name. Chinese type names in the image are shared business data. Registering a type does not deploy its execution logic; a matching application handler is also needed.
How to recover: if the type does not appear on the personal job page after defining it, confirm it is enabled; do not overwrite an existing type with a duplicate code.

### 6.2 System jobs

What you want to do: view built-in system jobs and their scheduling status.
Who can do it: administrators.

![System jobs: built-in job list and execution entry](../images/en-US/platform-system-jobs.png)

What you will see: system jobs registered by the current Base service, with handler, schedule, parameters and state. The two rows in this image are not the platform's entire job inventory. Stop, Trigger Now and Unregister are real operations; this capture only viewed the page. For the cross-service picture, see [distributed job administration](distributed-jobs-admin.en.md).
How to recover: if execution fails, check the scheduler and job logs first; do not manually edit job state to “make the demo succeed”.

## 7. Approvals

### 7.1 Process definitions

What you want to do: view published approval processes; to create or change one, design and publish it on the “Process Models” page first.
Who can do it: administrators or process maintainers.

![Process definitions: name, key, category, version and run state of published processes](../images/en-US/platform-workflow-models.png)

What you will see: the list shows process name, key, category, version and run state, and a published process can be simulated, suspended or deleted. A process that fails validation cannot be published. Each model has a unique key within its tenant; publishing again reuses that key and creates a new version, rather than requiring a new key each time.
How to recover: when publishing on the “Process Models” page fails, check that the diagram has start and end nodes and that approvers are configured; do not overwrite a published version that is in use.

### 7.2 Process instances

What you want to do: see where a process is and who is handling it.
Who can do it: administrators.

![Process instances: instance list and current step](../images/en-US/platform-workflow-instances.png)

What you will see: real historical instances, including completed and terminated records, with title, process key, business key, initiator, category, state and times. Open flow progress or approval records to inspect the history. This capture did not start, approve or terminate a process.
How to recover: if an instance stays on the same step for a long time, first confirm the candidates received their todos, then contact the process maintainer; do not edit process data directly.

## 8. Common problems and recovery

- No menus after signing in: confirm your identity and roles; an ordinary employee having no business menus is the correct result. Sign in again after role changes.
- A page opens but the list is empty: confirm the tenant, the data scope and the business prerequisites (for example, no requests yet); do not treat empty data as a fault.
- Permission denied: use an identity that has access, or ask an administrator to grant the menu to your role; do not share an administrator account.
- Menu load failure: click “Reload”; if it keeps failing, ask an administrator to check service status.
- Messages stay pending: confirm the scheduler and message service, then look at retry counts; do not treat “a row exists” as “delivered”.
- Cannot enter the portal after registration: confirm the invitation was sent and admission review is complete.

## Under-the-Hood Portal

- Want hands-on walkthroughs for approval workflow modeling, multi-approver countersigning/add-signer/delegation, scheduled job orchestration, one-click dead-letter recovery, and full-stack monitoring & alerting dashboards? Continue with [Approval Workflow Tutorial](usage-workflow.en.md) and [Daily Operations, Scheduled Jobs, and Monitoring & Alerting Tutorial](usage-ops-monitor.en.md).
- Want to learn why the workspace evolved from an "app wall" into an "action launchpad", along with the 4/4 signal-card capacity governance and zero-PII telemetry design? Read [Workspace IA Evolution & Subtraction Philosophy](workspace-ia-evolution.en.md) and [Signal Card Governance & Lightweight Telemetry](workspace-signal-governance-telemetry.en.md).
- Next, continue into core business tutorials: [Master Data & Reference Data Governance Tutorial](usage-master.en.md) or [CRM Tutorial](usage-crm.en.md).

<details>
<summary>Verification Environment, Data, and Boundary Notes</summary>

- Screenshots of the new workspace and Dictionaries & Codes were captured from a real local Docker omni-stack environment (1440×900), with provenance receipts at docs/reference/evidence/erp-wiki-part1.json; other system governance screenshots retain existing live evidence captures.
- Real external social-provider account connections and first-time installation on an empty database were not tested in this environment; form screenshots do not represent submitted mutations, and short-lived CAPTCHAs, user codes, and QR codes cannot be reused.

</details>
