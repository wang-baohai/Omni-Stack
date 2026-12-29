# 5. Agent Portal, OpenAPI & 6 Tenant Feature Flags

Air cargo must simultaneously provide external freight forwarders with frictionless self-service booking and rate calculation, expose standardized OpenAPI channels to external ERP/forwarder systems, and accommodate airline-specific transition rules during cutover. This chapter breaks down omni-booking's external identity isolation architecture, shared OpenAPI validation core, and security design of the 6 tenant-level feature flags.

## 1. Dual-Layer Isolation for the External Agent Portal

Just like the SRM Supplier Portal, external cargo agents must never access internal airline space-control consoles. The platform enforces hard isolation across routing, permissions, and server-side identity binding:

```mermaid
flowchart LR
    U["CARGO_AGENT Account<br/>Holds Only booking:portal:access"] --> ROUTER["Standalone Frontend Route<br/>/agent-portal"]
    ROUTER --> CTRL["BookingPortalController<br/>/api/booking/portal/**"]
    CTRL --> GUARD["AgentPortalAccessGuard<br/>Verifies bkg_agent_portal_user.status=ACTIVE"]
    GUARD --> BIND["Locks Authoritative Identity<br/>agentCode=AGT001 / accAgentCode=SH0001"]
    BIND --> ENGINE["Reuses BookingValidationEngine<br/>12-Step Validation Core"]
```

1. Zero permission overlap: The seed script scripts/sql/seed/cargo-permissions.sql explicitly excludes booking:portal:access from SUPER_ADMIN / CARGO_CONTROLLER admin menus while restricting CARGO_AGENT strictly to booking:portal:access only. Even if an agent crafts direct requests to `/api/booking/approve/**` or `/api/booking/cba/**`, @PreAuthorize rejects them with HTTP 403 immediately.
2. Backend-enforced authoritative identity—never trust client parameters: Every portal call first passes through AgentPortalAccessGuard, which looks up bkg_agent_portal_user to confirm the authenticated user_id exists with status = ACTIVE, then unconditionally overwrites query filters and reservation ownership fields with the database's agent_code / acc_agent_code. This completely closes horizontal privilege-escalation attacks attempting to spoof another agent's bookings or inspect another agent's AWBs.
3. Event-driven in-app notifications: Booking creation, SS/UU approval, no-AWB ALLOCATE_SS/ALLOCATE_NN, and single/cascaded flight transfers (TRANSFER/CASCADE_TRANSFER) are all automatically persisted to bkg_portal_notification by BookingPostProcessConsumer, surfacing immediately in the portal's Notifications tab.

![Live Agent Portal Notifications view delivering approval, allocation, and transfer receipts scoped to authoritative agent identity](../images/en-US/cargo-agent-portal-notify.png)

## 2. OpenAPI Channel: Unified Validation Core, Zero Rule Drift

The `/api/booking/open/**` channel (protected by booking:open:read / booking:open:write) for external forwarder ERPs and integration hubs does not fork a simplified copy of booking logic—it shares the exact same BookingValidationEngine 12-step validation and live rating core used by the admin console and Agent Portal. Regardless of whether a reservation arrives via Web admin, Agent Portal, or OpenAPI:
- IATA Mod-7 and 112 AWB stock ownership guardrails are identical;
- Embargo rules (REX), airport cutoffs, transit MCT, CRM agent credit, and charter cabin protections are identical;
- RFS auto-leg attachment validation, agreement quotas, and auto-confirm routing are identical.

## 3. Six Tenant-Level Feature Flags & On-Demand Workflow Decoupling

Airlines migrating from legacy cargo systems often require temporary compatibility adjustments (such as bypassing legacy stock checks or applying changes directly before external workflow onboarding). omni-booking defines 6 tenant-scoped feature flags in bkg_config_flag, strictly adhering to "All OFF by default (enabled = 0) + Zero hard Flowable dependency":

| Flag Key (flag_key) | Default | Runtime Semantics When Enabled | Production Security Recommendation |
|---|---|---|---|
| SPC_BOOKING_FLIGHT_DEP_SS | 0 (OFF) | Skips departed-flight time-window checks (approval, transfer, change, recovery, 24h no-AWB allocation, and 48h remark-edit treat flights as not yet departed) | Enable temporarily only for historical backfill or integration drills |
| SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION | 0 (OFF) | Checks only local flight space switches without intersecting against omni-pricing | Keep OFF in production to keep pricing and space policies aligned |
| SPC_AGENT_TICKET_SKIP_VALIDATION | 0 (OFF) | Creation, modification, and no-AWB allocation skip 112 AWB stock agent ownership checks | Never enable long term in production to prevent unauthorized stock usage |
| SPC_AGENT_TICKET_USE_INTERNAL | 0 (OFF) | Routes 112 AWB stock validation to the internal settlement range channel first | Configure according to airline stock settlement architecture |
| SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW | 0 (OFF) | Skips booking change workflow trigger; change requests stay in APPLYING for manual controller handling | May enable when omni-workflow is not deployed |
| SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL | 0 (OFF) | Applies booking changes directly inside the submission transaction and sets AGREED | Restrict to small rehearsal environments not requiring two-stage approval |

- Zero Flowable intrusion: omni-booking never pulls in the Flowable runtime or couples tightly to omni-common-workflow. All workflow orchestration remains isolated inside omni-workflow (8103), collaborating loosely through feature flags and reliable messaging.

![Live Rules & Feature Flags console managing the 6 default-off tenant compatibility flags alongside embargo and auto-confirm rules](../images/en-US/booking-approve-rules.png)

![Seed definition evidence for the 6 Air Cargo tenant feature flags](../images/en-US/evidence-cargo-booking-flags-sql.png)

## Further Reading

- Previous chapter: [4. CBA Preload Snapshots, FBL/4 Messages & Pull-Goods Revenue Rollover](cargo-cba-fbl-and-pull-goods.en.md)
- Hands-on guide: [Air Cargo Tutorial (4): Agent Portal & Approval Feature Rules](usage-cargo-portal-rules.en.md)
- Complete contract: [Air Cargo Booking Domain Engineering Facts](../cargo-booking.en.md)
