# Personal Workspace Information Architecture (IA) Evolution: From Static Lists to a Cloud Console Workbench

> In one sentence: When an enterprise application grows from 5 modules to 16 ERP and platform modules, the workspace home page easily degrades into a "wall of tiles + slow-query swamp." This article explains how Omni-Stack restructures its information architecture through 4-view separation, routing separation between the operational workbench and ops dashboard, and an action-signals-first design so business users land directly on their most urgent work right after signing in.

## 1. Why an "All-in-One Home Page" Breaks Down at ERP Scale

Early on, with only 4–5 business modules, stacking "all app entries + approval tables + job lists + system monitoring" onto one home page seemed convenient. Once Omni-Stack evolved to 5 business domains and 16 business & platform applications, that legacy architecture exposed three classic anti-patterns:

| Intuitive Trap | Real Production Impact | Cloud Console IA Solution |
| --- | --- | --- |
| Flattening all 16 apps onto the first screen | Users scroll two screens every day just to see pending approvals; the more modules added, the lower the first-screen signal-to-noise ratio | Split out a dedicated apps view and global app drawer; keep overview focused solely on "what needs action today" |
| Pre-mounting heavy approval and job tables on initial load | Every home refresh fires 6–10 list requests simultaneously, forcing users to wait even if they only want to jump to a purchase order | Use mountedTabs first-activation lazy mounting; the initial load fetches only lightweight aggregate counts and at most 4 signal cards |
| Sharing one admin dashboard between business and ops accounts | Sales or procurement staff land on /admin/dashboard and see JVM/middleware technical baselines with no idea what to do | Enforce strict routing separation: pure business accounts visiting /admin/dashboard automatically redirect to /workspace; only `system:*` / `monitor:*` accounts see the ops diagnostics page |

## 2. 4-View Separation and Routing Split Panorama

The redesigned personal workspace (/workspace/overview) puts actions and business signals first, splitting overview, app catalog, approvals, and personal jobs into independently switchable views. The actual page is [workspace/index.vue](../../omni-frontend/src/views/workspace/index.vue), the catalog component is [WorkspaceAppCatalog.vue](../../omni-frontend/src/components/workspace/WorkspaceAppCatalog.vue), and the route guards are in [router/index.ts](../../omni-frontend/src/router/index.ts). The flow below only describes route splitting and does not imply that the ops page is open to pure business accounts.

```mermaid
flowchart TD
    LOGIN["Internal Login"] --> CHECK{"Has system:* or<br/>monitor:*?"}
    CHECK -- "Business visits ops" --> REDIRECT["Guard redirects<br/>to /workspace"]
    CHECK -- "Ops / SysAdmin" --> OPS["/admin/dashboard<br/>Tech baseline & ops"]
    CHECK -- "Default entry" --> WS["/workspace/overview<br/>Personal Workspace"]
    REDIRECT --> WS

    subgraph FOUR_VIEWS["4 Workspace Views (Lazy)"]
        V1["overview View<br/>Status · Signals · Rail"]
        V2["apps Catalog<br/>5 Domains · 16 Apps"]
        V3["approvals View<br/>Lazy · #approvals"]
        V4["jobs View<br/>Lazy · #my-tasks"]
    end

    WS --> V1
    WS --> V2
    WS --> V3
    WS --> V4
```

Each view's responsibilities and explicit prohibitions are codified in the engineering baseline [workspace-ia.md](../design/workspace-ia.md) to prevent future iterations from re-piling clutter:

| Route / View | Role & Responsibilities | Visible Audience | Explicit Prohibitions |
| --- | --- | --- | --- |
| /workspace/overview (overview) | Action hub (pending approval & personal job status cards + at most 4 business signal cards) + compact personal side rail (identity, recent top 6, favorites) | All internal admin/business accounts | Never flatten 16 app tiles; never pre-mount approval/job tables on initial load; never block the account card with menu loading state |
| /workspace/overview (apps) | Dedicated full-width app catalog WorkspaceAppCatalog (grouped into 5 domains + keyword filter + favorite toggle), sharing the same domain definitions with the global app drawer | All internal admin/business accounts | The catalog only shows applications authorized and visible to the current user; never fabricate unauthorized modules, and never re-render the right-hand info rail |
| /workspace/overview (approvals / jobs) | Full-width execution panel, mounted only on first activation, preserving #approvals / #my-tasks anchor compatibility | Visible by permission (`workflow:*` / authenticated) | Never unconditionally pre-mount with v-show to fire concurrent detail list fetches on initial load |
| /admin/dashboard | Platform tech-stack baseline and dev/ops diagnostics page | Only admin accounts with platform ops diagnostic permissions; supplier-only accounts cannot enter the admin console | Asset self-service restricted accounts return to the asset self-service entry; other accounts without ops permissions are redirected by the route guard and cannot be uniformly described as always landing on /workspace |

![Platform public home entry: separates public documentation browsing from navigation into the workspace and console for signed-in accounts](../images/en-US/platform-site-home.png)

::: tip Why preserve #approvals and #my-tasks anchor compatibility?
Many notification emails, todo reminders, and legacy bookmarks link directly to /workspace/overview#approvals or #my-tasks. On initialization, the workspace parses the URL hash, automatically switches to the matching view, and mounts that view's component on demand—upgrading the IA without breaking existing links.
:::

## 3. Two-Column Visual Hierarchy: Primary Workspace and Compact Side Rail

In the overview view, desktop screens use a "primary-left, auxiliary-right" two-column layout so attention falls naturally on what requires immediate action:

- Left Primary Area (Action Hub): At the top sit dual status cards for personal pending approvals and personal scheduled jobs, followed immediately by the strictly governed business signal cards zone (at most 4 cards). Each card shows only 2–3 monospaced numeric metrics and must bind a direct "Handle Now" action button leading to /admin/..., eliminating dead-end "numbers without an entry point."
- Right Compact Side Rail (Personal Context): Keeps only three high-frequency essentials—current signed-in account and tenant identity, Recent Top 6, and My Favorites. Whichever business domain you move through, returning to the workspace lets you resume your previous flow in one click.

![Personal workspace overview view: action hub and business signal cards on the left, compact personal context side rail on the right](../images/en-US/platform-workspace.png)

![Workspace approvals full-width view: lazy-mounted on demand while preserving direct #approvals hash navigation](../images/en-US/platform-approvals.png)

## 4. Further Reading

- Illustrated Guide: [Platform Global & Workspace Usage Guide](usage-platform.en.md) — Experience the 4-view switching, app drawer, and navigation paths with live screenshots in four languages
- Next Principle: [Unified App Drawer, 5 Domains / 16 Apps Grouping & Zero-Blocking Initial Load](workspace-navigation-and-perf.en.md) — Deep dive into the single-source registry, route pre-checks, and first-screen concurrency control
- Governance & Telemetry: [4-Card Cap Governance, Concurrent A/B Bucketing & Zero-PII Beacon Telemetry](workspace-signal-governance-telemetry.en.md) — See how code and unit tests enforce IA boundaries
- Design Specification: [Personal Workspace IA & Signal Card Governance Specification](../design/workspace-ia.md)
