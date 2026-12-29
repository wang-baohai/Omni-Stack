# 3. Unified Auth & Console Four-Layer Architecture & Data Model

After covering authentication fundamentals and OAuth2 design decisions, this article zooms out to a system-wide architectural view of **Auth Center (`omni-auth`) + Gateway Auth Layer (`omni-gateway`) + Console Base (`omni-base`) + Cloud Console Frontend (`omni-frontend`)** across all four layers — Business, Application, Data, and Technical — giving you a master map for code walkthroughs and production troubleshooting.

## 1. Business Architecture (L4): Identity, Authorization & Console Capability Domains

```mermaid
flowchart TB
    subgraph ID["Identity & Authentication Domain (omni-auth :8100)"]
        I1["Password + One-Time Captcha Login"]
        I2["Enterprise SSO (OAuth2 Auth Code + PKCE)"]
        I3["Device Code Grant / GitHub & Gitee Social Login"]
        I4["Public Self-Registration / Supplier & Freight Forwarder Portal Auth"]
    end
    subgraph RBAC["Authorization & Governance Domain (omni-base :8101)"]
        R1["Users / Org Units / Position Assignments"]
        R2["Roles / Menu Tree / Fine-Grained Functional Permissions"]
        R3["Dictionaries / System Config / XSS Protection Policies"]
    end
    subgraph CON["Cloud Console Experience Domain (omni-frontend :3000)"]
        C1["4-View Workbench (Overview / Catalog / Approvals / Jobs)"]
        C2["Dynamic Route Guards + v-permission Button Visibility"]
        C3["Isolated External Supplier / Forwarder Portals"]
    end
    ID --> RBAC --> CON
```

## 2. Application Architecture (L5): Zero-Trust Boundary & Signed Gateway Assertions

1. **Zero-Trust Single Entry Point**: All external browser and third-party traffic enters through `omni-gateway` (8102, built on reactive WebFlux with `omni-common-redis-reactive`; blocking Redis clients are strictly forbidden).
2. **Gateway Verification & Signed Assertion Injection**: The gateway verifies RS256 JWT signatures locally using the JWKS public key exposed by `omni-auth`, while asynchronously checking the Redis token blacklist `token:blacklist:{jti}`. Upon verification, it strips any client-forged `X-User-*` / `X-Tenant-*` headers and injects fresh trusted identity assertion headers signed with a shared secret before forwarding downstream.
3. **Hard Blocking of Internal Endpoints**: The gateway intercepts all external requests targeting `/api/internal/**` with `no://op + 404`. Service-to-service internal calls require `X-Internal-Token` and are reachable only inside the container network.
4. **Decoupling Auth Audit from Operation Logs**: `omni-auth` strictly excludes `omni-common-operlog` and `@OperLog`. All login, logout, account-lockout, and authorization events are written to the dedicated security audit table `sys_audit_log`; the admin "Login Logs" page is simply a read-only projection over those login events.

## 3. Data Architecture (L6): Core Identity/RBAC ER & Redis State Contracts

```mermaid
erDiagram
    sys_tenant ||--o{ sys_user : "isolates"
    sys_tenant ||--o{ sys_role : "defines"
    sys_tenant ||--o{ sys_org_unit : "organizes"
    sys_user ||--o{ sys_user_role : "assigned"
    sys_role ||--o{ sys_user_role : "grants"
    sys_role ||--o{ sys_role_permission : "binds"
    sys_permission ||--o{ sys_role_permission : "defines menu/api"
    sys_user ||--o{ sys_user_role_scope : "scoped approver"
    sys_role ||--o{ sys_user_role_scope : "role"
    sys_org_unit ||--o{ sys_user_role_scope : "unit scope"
    oauth2_registered_client ||--o{ oauth2_authorization : "issues code/token"
    sys_user ||--o{ sys_audit_log : "security events"
```

### Core Tables & Redis Key Contracts

| Storage Engine | Table / Redis Key | Owning Service | Core Responsibility & Constraints |
|---|---|---|---|
| MySQL `omni_auth` | `sys_user` / `sys_role` / `sys_permission` | `omni-auth` | User accounts (unique username per tenant), roles, and menu/API permission codes (`resource:action`) |
| MySQL `omni_auth` | `sys_user_role` / `sys_role_permission` | `omni-auth` | Many-to-many authorization bindings aggregated into JWT `roles` and `scope` claims on sign-in |
| MySQL `omni_auth` | `sys_user_role_scope` | `omni-auth` | Binds `(tenant_id, user_id, role_id, unit_id, scope_mode)` for workflow engine org-scoped approval candidate resolution |
| MySQL `omni_auth` | `oauth2_registered_client` / `oauth2_authorization` / `oauth2_authorization_consent` | `omni-auth` | Spring Authorization Server JDBC persistence storing PKCE authorization codes and user consents |
| MySQL `omni_auth` | `sys_audit_log` | `omni-auth` | Tamper-evident security audit events (login success/failure, lockout, logout, consent) backing the read-only login history view |
| Redis | `captcha:{uuid}` | `omni-auth` | One-time graphic captcha (default TTL 300s), verified with atomic `GETDEL` to prevent replay |
| Redis | `token:blacklist:{jti}` | `omni-auth` / `omni-gateway` | Revoked/logged-out token blacklist with TTL aligned to the token's remaining lifetime |
| Redis | `xss:enabled:{tenantId}` / `xss:rules:{tenantId}` | `omni-base` | Tenant-level XSS toggle and rule cache, actively evicted on write to prevent multi-node drift |

## 4. Technical Architecture (L7): Security Chains, Anti-Spoofing & Troubleshooting Checklist

1. **Isolated Dual Security Chains**: Standard REST APIs use a stateless Bearer JWT resource-server chain; OAuth2 authorization endpoints (`/oauth2/authorize`) and `/api/auth/session-login` run on a separate stateful `HttpSession` chain (rotating the Session ID upon authentication to defeat session fixation). The two chains never substitute for one another.
2. **Downstream Anti-Spoofing Guard**: Every business microservice auto-registers `GatewayPreAuthenticationFilter` via `omni-common-service`, strictly verifying the gateway's signed assertion headers. Missing or invalid signatures are rejected immediately (`WARN` log + 401/403), preventing `X-User-Id` spoofing even if an internal service port is inadvertently exposed.
3. **Consent Cross-Origin Validation**: `SasConsentOriginFilter` validates scheme/host/port consistency on `/oauth2/authorize` consent `POST` requests carrying an `Origin` header, returning `403` on any mismatch.
4. **Three-Step Troubleshooting Playbook**:
   - **401 Unauthorized**: First check whether the JWT has expired or entered `token:blacklist:{jti}`, then verify that the gateway and downstream service share the exact same assertion signing secret.
   - **403 Forbidden**: Decode the JWT's `scope` and `roles` claims and compare them against the target Controller's `@PreAuthorize` permission code (remember that role updates require signing in again to issue a fresh JWT).
   - **OAuth2 Callback Failure**: Verify the registered `redirect_uri` in `oauth2_registered_client` and confirm the PKCE `verifier` / `state` was not already consumed.

## Further Reading

- Authentication source-code deep dives: [4. Framework Internals & Protocol Validation](authentication-framework.en.md) · [5. Password & Captcha Login](authentication-password.en.md) · [6. Enterprise SSO & PKCE](authentication-oauth2.en.md)
- Cloud console governance: [Cloud Console RBAC & Platform Base Governance](console-rbac-and-governance.en.md) · [Workspace 4-View IA Evolution](workspace-ia-evolution.en.md)
- Authentication engineering truth (Chinese source): [Core Authentication & Authorization Flows](../core-flows.md)
