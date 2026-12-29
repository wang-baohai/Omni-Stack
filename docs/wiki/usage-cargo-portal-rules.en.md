# 5. [Space · Governance] Marketing Route Auth, Rules, Flags & Agent Portal

Space control extends beyond booking and preloading into fine-grained **backend marketing-domain route authorization and risk flags** plus a strictly isolated **external Agent Portal**. Following a clear governance-to-portal order, this chapter covers **Marketing & Route Authorization (`/booking/marketing-auth`)**, **Rules & 6 Compatibility Feature Flags (`/booking/rules`)**, and the **Standalone Agent Portal (`/agent-portal`)**.

## Target Roles & Entry Points

- Space Control Lead / Super Admin: Navigate to My Workspace → App Catalog → Air Cargo → Space & Booking → Marketing & Route Authorization / Rules & Feature Flags;
- Cargo Agent (`CARGO_AGENT`): Accesses the standalone route `/agent-portal` with `booking:portal:access` permission only, completely isolated from internal controller consoles.

```mermaid
flowchart LR
    ADMIN["Space Control Lead / Admin"] --> MK["1. Marketing Route Auth<br/>Dept / Office / Route Scope<br/>SPL Groups / 2-Layer Embargo / BUP / VIP"]
    ADMIN --> RULE["2. Rules & Feature Flags<br/>Embargo / Auto-Confirm / 6 Flags"]
    MK -. "Governs Booking & Approval Scope" .-> PORTAL
    RULE -. "Governs Booking & Approval Behavior" .-> PORTAL
    AGENT["External Forwarder Account<br/>CARGO_AGENT (AGT001 / SH0001)"] --> PORTAL["3. Standalone Agent Portal<br/>/agent-portal"]
    PORTAL --> T1["My Bookings / Alerts / v2 Live Quotes"]
```

---

## 0. Controller Console: Marketing & Route Authorization (`/booking/marketing-auth`)

- Where to enter: Space & Booking → Marketing & Route Authorization.
- What problem it solves: Airlines operate regional marketing departments and overseas offices where each controller governs specific routes, alongside centralized SPL code groups, two-layer embargoes, BUP build-up licenses, and agent VIP authorizations.
- Core governance tabs (backed by 15 marketing-scope & rule tables):
  1. **Marketing Departments & Offices**: Maintain organizational hierarchies and assign controller data-permission scopes and personal defaults;
  2. **Route Control & Charter Companies**: Define authorized origin/destination route scopes per office and charter company whitelists;
  3. **SPL Groups & Two-Layer Embargoes**: Maintain special-handling code groups (e.g., DG/cold-chain groups) and airport-level → rule-level embargoes;
  4. **BUP License Agreements & Agent VIP Auth**: Manage approved shipper-built ULD (BUP) agreements and VIP agent clearances enforced live by the 12-step validation engine.

---

## 1. Standalone Agent Portal (/agent-portal)

### 1.1 Authoritative Identity Binding & "My Bookings"

- Who can enter: Forwarder accounts assigned the CARGO_AGENT role with an active binding in the Agent Portal user table (for example, the demo account bound to AGT001 (SH0001)).
- What you see: A green badge in the upper right locks and displays the authenticated agent's authoritative code AGT001 (SH0001). The backend enforces data isolation strictly using this server-side binding so agents can never view or tamper with another agent's reservations or AWBs. The landing tab displays My Bookings.

![Standalone Agent Portal home locking agent identity AGT001 (SH0001) in the top right and listing My Bookings](../images/en-US/cargo-agent-portal-home.png)

### 1.2 Notifications: Real-Time Approval, Allocation & Transfer Receipts

- How to operate: Switch to the Notifications tab to inspect reverse-chronological alerts pushed automatically whenever controllers approve SS/UU, split 120% no-AWB allocations (ALLOCATE_SS / ALLOCATE_NN), or execute single/cascaded flight transfers (TRANSFER / CASCADE_TRANSFER). Click Mark as Read on any row to acknowledge it.

![Agent Portal Notifications tab streaming SS approvals, allocations, and flight transfer receipts with Mark as Read actions](../images/en-US/cargo-agent-portal-notify.png)

### 1.3 Transparent Live Rate Calculator (v2 Main Freight + Surcharge Breakdown + Trace ID)

- How to operate: Switch to the Rate Calculator tab, enter origin (PVG), destination (LAX), flight date, weight (e.g., 150.000 kg), and volume (0.900 m³), and click Calculate.

![Agent Portal Rate Calculator tab entry showing the self-service form for route and shipment parameters](../images/en-US/cargo-agent-portal-detail.png)

- What you see: Powered by Rating Engine v2, the result section goes far beyond a single opaque total and transparently breaks down the **matched source (e.g., `TACT_N`), chargeable weight (`150.000 kg`), applicable unit rate (`30.20 CNY`), main freight (`4530.00 CNY`), surcharge total (`650.00 CNY`), TACT commission, total freight (`5180.00 CNY`), and unique calculation trace ID**, alongside an itemized surcharge table listing fuel `MY` (480.00), security `MS` (120.00), and AWB fee `AW` (50.00)—helping forwarders quote shippers and reconcile charges at a glance.

![Agent Portal v2 transparent live quote displaying rate source TACT_N, main freight 4530.00, MY/MS/AW surcharges 650.00, total freight 5180.00, and trace ID](../images/en-US/pricing-agent-portal-v2.png)

---

## 2. Controller Console: Rules & 6 Compatibility Feature Flags

### 2.1 Overview of the Three Rule Tabs

- Where to enter: Space & Booking → Rules & Feature Flags.
- Three management tabs:
  1. Compatibility Feature Flags (default tab): Centrally controls all 6 tenant-level feature flags;
  2. Embargo Rules: Maintains network-wide or route/carrier-specific special cargo embargoes (e.g., the seeded sample embargo blocking REX explosives across all routes);
  3. Auto-Confirm Rules: Maintains station or agreement auto-confirm rules (e.g., PEK → PVG on MU5101 + STD_112 + GEN automatically confirming to SS when space is available).

![Rules & Feature Flags console managing the 6 tenant compatibility flags, embargo rules, and auto-confirm rules across three tabs](../images/en-US/booking-approve-rules.png)

### 2.2 Semantics & Safety Baseline of the 6 Tenant Feature Flags

All 6 flags are initialized to OFF (false) by default in production to enforce the strictest risk-control baseline. Only admins with booking:rule:write permission should toggle them on demand during approved drills or controlled airline cutovers:

| Flag Key | Description | Effect When Enabled (All OFF by Default) |
|---|---|---|
| SPC_BOOKING_FLIGHT_DEP_SS | Skip departed-flight time window check | Approval, transfer, change, pull-goods, 24h no-AWB allocation, and remark-edit windows treat departed flights as not yet departed |
| SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION | Skip external pricing policy intersection | Checks only local flight space switches without intersecting against omni-pricing |
| SPC_AGENT_TICKET_SKIP_VALIDATION | Skip 112 agent AWB stock validation | Creation, modification, and no-AWB allocation bypass 112 stock ownership checks |
| SPC_AGENT_TICKET_USE_INTERNAL | Prefer internal settlement channel for 112 stock | Routes 112 AWB stock checks to the internal settlement range channel first |
| SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW | Skip booking change approval workflow trigger | Submitted change requests remain in APPLYING without automatically triggering Flowable |
| SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL | Apply booking changes directly without workflow | Submitted change requests execute immediately in the submit transaction and become AGREED |

::: warning Production Change Warning
Never leave SPC_AGENT_TICKET_SKIP_VALIDATION or SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL enabled long term in production, as doing so bypasses AWB stock ownership guardrails and change approval audit trails. Every flag toggle is recorded in operation logs for post-facto audit.
:::

## Under the Hood

- Want to examine the Agent Portal identity guard, OpenAPI channel, 15 marketing-scope tables, and 6 feature flags? Read [9. Agent Portal, OpenAPI & 6 Tenant Feature Flags](cargo-portal-openapi-and-flags.en.md) · [9. Capacity SSOT, Season SCR-SSIM, 5-Mode Gantt & 4-Tier Realtime Availability Views](cargo-capacity-season-scr-and-gantt.en.md).
- Previous step (Space · Fulfillment): [4. Space · Fulfillment — Changes, CBA Preloading, Pull-Goods, Oversize & Trucks](usage-cargo-change-cba-pull.en.md).
- Back to the Air Cargo navigation hub: [0. Air Cargo Overview: Capacity, Pricing & Space Control End-to-End Map](usage-cargo.en.md).
