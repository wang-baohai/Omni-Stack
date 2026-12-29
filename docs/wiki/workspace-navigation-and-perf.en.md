# Unified App Drawer, 5 Domains / 16 Apps Grouping & Zero-Blocking Initial Load

> In one sentence: After removing 16 applications from the first screen, how do you let users jump to any module within two seconds inside the workspace while keeping independent business tabs focused on the active module without cross-module distractions, and without menu requests slowing down initial rendering? This article breaks down Omni-Stack's 5-domain single-source app catalog, workspace header global app drawer, and zero-blocking tiered concurrency strategy.

## 1. Why Group 16 Applications into "5 Business Domains"?

A classic finding in cognitive psychology shows that when people scan an ungrouped list longer than 7–9 items, search time grows nonlinearly. Omni-Stack's full-stack ERP spans 16 core and business modules; if listed alphabetically or by launch order, finding "Fixed Assets" or "Master Data Governance" feels like rummaging through a cluttered drawer.

Therefore, both the workspace apps view and the workspace header global app drawer share one declarative grouping specification (omni-frontend/src/utils/workspace-domains.ts) that organizes all 16 applications into 5 business domains aligned with enterprise roles:

```mermaid
flowchart LR
    REGISTRY["Single App Catalog<br/>apps & Header Drawer"] --> D1["Finance & Tax<br/>Financial Accounting"]
    REGISTRY --> D2["Supply Chain & Sales<br/>CRM/SRM/Proc/Sales/Inv"]
    REGISTRY --> D3["Mfg & Projects<br/>Mfg · Project · Asset"]
    REGISTRY --> D4["HR & Organization<br/>Human Resources"]
    REGISTRY --> D5["Platform & Gov<br/>MDM/Sys/Base/Mon/Job/WF"]
```

| Business Domain (Code) | Core Applications (Permission Root) | Primary Roles | Permission & Deployment Trimming Integration |
| --- | --- | --- | --- |
| Finance & Tax (finance-tax) | Financial Accounting (finance) | Accountant, Cashier, Finance Manager | Automatically hides apps disabled by preset or lacking menu permissions |
| Supply Chain & Sales (supply-sales) | CRM (crm), SRM (srm), Procurement (procurement), Sales (sales), Inventory (inventory) | Sales Rep, Buyer, Warehouse Clerk | Supports direct cross-module entries and dynamically renders authorized modules |
| Manufacturing & Projects (mfg-project) | Manufacturing (manufacturing), Project Management (project), Fixed Assets (asset) | Planner, Shop-Floor Supervisor, Project Manager, Asset Manager | Shown only to tenants/roles with the corresponding modules enabled |
| HR & Organization (hr-org) | Human Resources (hr) | HR Specialist, HR Manager | Strictly isolates sensitive organization, HR, and payroll entries |
| Platform & Governance (platform-gov) | Master Data Governance (master), System (system), Base Dictionary & Codes (base), Monitoring (monitor), Scheduling (job), Workflow (workflow) | MDM Admin, Platform & Ops Admin | Opens sensitive entries only to accounts with governance/ops permissions |

::: tip Single-Source Design and Workspace / Business Page Isolation
The workspace apps view and the workspace header "All Apps" drawer (non-moduleOnly mode of ConsoleHeader) read the exact same app metadata, permission filter functions, and favorite state (localStorage + reactive store). Favorite "Master Data Governance" in the apps view, switch back to overview, and open the workspace header app drawer—it is already synced at the top favorites bar, eliminating naming mismatches or out-of-sync favorites.

In an independent business module tab opened by clicking an application, ConsoleHeader runs in moduleOnly mode: it intentionally hides the global app drawer and scopes top-bar search to the current business module so users handling documents are not distracted by cross-module jumps. To switch across business domains, simply return to the workspace tab.
:::

![Workspace apps catalog view: search and favorite authorized business applications grouped across 5 business domains](../images/en-US/platform-workspace-apps.png)

![Workspace top-bar global app drawer: shares the same 5-domain catalog source and live favorite state with the apps view](../images/en-US/platform-app-drawer.png)

## 2. Zero-Blocking Initial Load: Turning Serial Waits into Tiered Concurrency

A common cause of sluggish admin home pages is chaining "fetch dynamic menu tree → wait for menus → render left nav → fire business stats requests → mount approval tables" into one long serial waterfall, or even covering the entire screen with a global loading spinner.

Omni-Stack's workspace uses a three-tier decoupled loading strategy:

```mermaid
sequenceDiagram
    participant U as Browser Initial Screen
    participant STORE as Workspace Store
    participant SIG as WorkspaceSignals Store
    participant AUTH as Permissions & Menu API
    participant BIZ as Business Overview APIs (max 4)

    U->>STORE: Immediately render page skeleton + account card (zero blocking)
    par Parallel independent fetches
        U->>AUTH: Fetch user permission codes & dynamic menus
    and
        U->>STORE: Fetch pending approval count & personal job count
    end
    AUTH-->>SIG: Permission codes & deployed module flags ready
    SIG->>SIG: Dual gate check (moduleCode + *:overview:list)
    SIG->>BIZ: Fire parallel read-only overview requests only for passing cards
    BIZ-->>U: Each card renders independently or silently degrades to unavailable
```

### Three Key Engineering Details

1. Menu loading never blocks the account or status cards: Account identity comes from the decoded session context, and pending-approval/job count endpoints are independent of the menu tree, so menu API jitter never causes a blank screen.
2. Independent signal store with zero-request gating: Business signal card data lives in a dedicated stores/workspaceSignals.ts, completely decoupled from base system cards (stores/workspace.ts). Before any card sends a request, it must pass both the deployed module flag and the backend overview permission code (`*:overview:list`) checks; failing cards are immediately marked unavailable with 0 network requests, eliminating walls of 403 Forbidden console errors for unprivileged accounts.
3. First-activation lazy loading via mountedTabs: Paginated table components for approvals and jobs are never silently pre-mounted via v-show when opening overview. Instead, a mountedTabs set records activated tabs—mounting and fetching lists only on the user's first click (or direct #approvals / #my-tasks anchor navigation), preserving filter state on tab switches while minimizing initial request count.

![Workspace jobs full-width view: triggers mounting and list fetching only on first activation or #my-tasks hash entry](../images/en-US/platform-jobs.png)

::: warning Why not destroy on every switch with v-if, or pre-mount everything with pure v-show?
Pure v-if destroys and rebuilds tables and loses filter state every time users toggle between overview and approvals; pure v-show triggers onMounted fetches for every hidden table on initial load. Adding to mountedTabs on first activation (v-if) + keeping alive afterwards (v-show) achieves both a lightweight initial load and zero-reload tab switching.
:::

## 3. Further Reading

- Previous: [Personal Workspace Information Architecture (IA) Evolution](workspace-ia-evolution.en.md) — Understand 4-view separation and business/ops routing splits
- Next: [4-Card Cap Governance, Concurrent A/B Bucketing & Zero-PII Beacon Telemetry](workspace-signal-governance-telemetry.en.md) — Dive into source code to see how unit tests enforce the 4-card cap and privacy-safe telemetry
- Illustrated Tutorial: [Platform Global & Workspace Usage Guide](usage-platform.en.md)
