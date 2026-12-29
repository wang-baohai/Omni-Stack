# 1. Cloud Console RBAC & Platform Base Governance (`omni-base`)

Authentication answers only "who you are." Everything that happens after sign-in — **which menus appear in the sidebar, which buttons are clickable on a page, how departments and org units are structured, how global dictionaries and security policies are distributed, and how malicious scripts are neutralized** — is governed centrally by the base console service `omni-base` (8101) working together with the cloud console frontend.

## 1. Core Concepts from Scratch: RBAC, Org Trees & Three-Layer Defense

| Core Concept | Plain-Language Explanation | Why This Design Is Essential |
|---|---|---|
| **RBAC (Role-Based Access Control)** | Rather than assigning hundreds of permissions directly to each employee, permissions are bundled into roles (such as Procurement Manager or Flight Controller) and roles are granted to users | When an employee changes roles or leaves, updating or revoking their role leaves zero orphaned permissions |
| **Menu Permissions vs. Button/API Permissions** | Menu permissions govern which pages appear in the sidebar; button/action permissions (e.g., `pricing:agreement:approve`) govern UI button visibility and backend endpoint access | Hiding a UI button is only a UX refinement; the real security boundary is server-side `@PreAuthorize` |
| **System Config & Dictionary Cache** | Global dropdown options and feature switches are managed centrally and cached in Redis for millisecond reads across all microservices | Eliminates hardcoded constants per service; one dictionary update propagates system-wide immediately |
| **Three-Layer XSS Defense** | Neutralizes malicious `<script>` injection across three layers: HTTP response headers, request parameter filters, and JSON deserialization sanitization | Prevents stored or reflected payloads from executing credential-stealing scripts when colleagues open a table |

## 2. End-to-End Authorization & Secure Request Flow

```mermaid
sequenceDiagram
    participant U as Browser (omni-frontend)
    participant GW as API Gateway (omni-gateway :8102)
    participant AUTH as Auth Center (omni-auth :8100)
    participant BASE as Console Base (omni-base :8101)
    participant BIZ as Business Microservices (8103-8117)

    U->>AUTH: 1. Sign in to obtain RS256 JWT (containing roles and scope permission codes)
    U->>BASE: 2. Fetch dynamic menu tree and dictionary enums (scoped by role and tenant)
    U->>U: 3. Register dynamic frontend routes, v-permission toggles button visibility
    U->>GW: 4. Send write request (carrying Bearer JWT)
    GW->>GW: 5. Verify JWT signature & blacklist, inject signed assertion and security headers
    GW->>BIZ: 6. Forward request to target business service
    BIZ->>BIZ: 7. XssFilter + Jackson sanitization → @PreAuthorize check → @OperLog audit
```

## 3. Core Design Rationale & Engineering Guardrails

### 3.1 Why Does Frontend `v-permission` Use `display:none` Instead of `removeChild`?
Inside Vue 3's reactive render tree, if a custom directive deletes an unauthorized button directly via DOM `removeChild`, subsequent reactive re-renders or state switches can cause Vue's virtual DOM diff to lose its mount anchor, triggering runtime errors or misaligned DOM patches. Omni-Stack therefore mandates that `v-permission` hides unauthorized elements using `display:none`, while strictly enforcing **`@PreAuthorize("hasAuthority('resource:action')")` on every backend Controller write endpoint** for defense in depth.

### 3.2 Fault-Tolerant Default `USER` Role Assignment
Across every user-creation path — admin console creation, public self-registration (`POST /api/auth/register`), and automatic account provisioning during GitHub/Gitee social login (prefixed with `gh_` / `ge_` to prevent username collisions) — the service must invoke `assignDefaultRole()` to grant the baseline `USER` role. If role assignment fails, the service logs a warning without aborting user creation, preventing transient role-configuration glitches from blocking sign-ups site-wide.

### 3.3 Three-Layer XSS Defense & Cache Consistency
1. **Gateway Response Header Layer**: `SecurityHeadersFilter` attaches `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, and `Referrer-Policy` to every response.
2. **Servlet Filter + Jackson Deserialization Layer**: `omni-common` auto-configures the XSS filter and JSON string-sanitizing deserializer. Any new microservice simply implements the `XssConfigProvider` SPI to inherit full three-layer protection with zero boilerplate.
3. **Write-Through Cache Invalidation**: Whenever the console toggles the global XSS switch or creates/updates/deletes XSS rules in `XssConfigServiceImpl`, it **must actively evict Redis keys `xss:enabled:{tenantId}` and `xss:rules:{tenantId}`** — never rely on TTL expiration, which causes policy drift across service instances.

## 4. Synergy with the 4-View Workspace Information Architecture

`omni-base` provides the authoritative storage and authorization backbone for users, roles, menus, organizations, dictionaries, and security policies. Layered on top of it, the cloud console frontend builds the **Overview / App Catalog / Approvals / Personal Jobs** 4-view workbench (covered in the next three workspace IA deep dives), realizing centralized platform governance paired with decentralized business execution.

## Continue Reading

- Next articles: [2. Workspace 4-View IA Evolution](workspace-ia-evolution.en.md) · [3. Unified App Drawer & Zero-Blocking Initial Load](workspace-navigation-and-perf.en.md) · [4. 4-Card Cap Governance & Zero-PII Telemetry](workspace-signal-governance-telemetry.en.md)
- Full four-layer auth & console architecture and data model: [3. Unified Auth & Console Four-Layer Architecture & Data Model](auth-console-architecture-and-data.en.md)
