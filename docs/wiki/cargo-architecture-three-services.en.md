# 5. Three-Service Split, 144-Table Boundaries & Schedule-to-Space Sync

> New to air cargo? If concepts like freighters vs. passenger bellies, volumetric vs. chargeable weight, 112 AWB Mod-7 validation, no-AWB 120% split allocation, CBA FBL/4 messages, and pull-goods revenue rollover are still unfamiliar, read the 3 foundation guides at the front of this chapter first: [1. Air Cargo Basics & IATA Language](cargo-fundamentals-basics.en.md) -> [2. Why Booking & Approval Are Complex](cargo-fundamentals-mechanics.en.md) -> [3. Air Cargo Evolution & Future Trends](cargo-fundamentals-evolution.en.md), then continue here for the microservice architecture breakdown.

From a physical and commercial standpoint, air cargo spans three fundamentally different workload profiles: **upstream scheduling** (daily batch refreshes of 14-day sellable capacity across freighter, belly, and RFS templates — read-heavy batch I/O), **pricing and AWB stock** (tiered tariffs, agreement quotas, and 112 AWB ranges requiring high-frequency strongly consistent lookups and independent releases), and **booking, space approval, and load-plan closure** (high-concurrency short transactions, strict state machines, and complete audit trails). Cramming all three into one monolith and one shared database causes overnight 14-day batch schedule refreshes to contend for locks against daytime reservation traffic, while tariff updates force downtime on the booking core.

Accordingly, Omni-Stack adopts a collaborative `omni-flight` (8115) + `omni-pricing` (8116) + `omni-booking` (8117) + `omni-crm` (8104 incremental rating) microservice architecture, cleanly partitioning **144 business tables + 5 MySQL 8 realtime availability views** (refactored `flt_*` 41 tables + pricing engine v2 `prc_*` 52 tables + full-modal space control `bkg_*` 51 tables and 5 realtime views, plus `crm_customer_rating`) by domain boundary and uniting them through synchronous OpenFeign calls and asynchronous Transactional Outbox/Inbox messaging.

## 1. Why Three Independent Microservices Are Essential

| Microservice | Ports (HTTP / Mgmt / Job) | Database & Table Prefix | Change Cadence & I/O Profile | Core Responsibilities |
|---|---|---|---|---|
| omni-flight | 8115 / 19915 / 9915 | omni_flight / `flt_*` (41 tables, `0001`–`0006`) | Daily batch generation + seasonal Gantt publish, read-heavy | Two-table SSOT dynamics ($C_n^2$ logical legs + 8-state merge), airports/RFS/MCT, aircraft cabin doors, IATA seasons & SCR-SSIM, 80% execution rate, loop routes & daily pools, 5-mode Gantt planning & 3-file ZIP export |
| omni-pricing | 8116 / 19916 / 9916 | omni_pricing / `prc_*` (52 tables, `0001`–`0007`) | Low-frequency policy/template/agreement approval publish; high-frequency two-level cached live rating & stock validation | Polymorphic groups / base weight / 3-hop FX, two-level templates & agreement approval (3-table read model), TACT / special cargo / extra charges / single-AWB adjustments / guides, rating engine v2 & 6-tab trace diagnostics, 5-tab quota assessments & penalties, 112 AWB stock ranges |
| omni-booking | 8117 / 19917 / 9917 | omni_booking / `bkg_*` (51 tables + 5 realtime views, `0001`–`0010`) | High-concurrency short transactions, strict state machines & audit trails | 4-tier realtime availability views, 15 marketing/rule tables, 12-step validation (15 refinements), 5-panel approval (4-dim ratios / 10k-CNY margin), live-SQL 120% split, 4-strategy changes, full-modal CBA/FBL/4, pull-goods, oversize cargo, charter trucks & Agent Portal |
| omni-crm (incremental) | 8104 / 19904 / 9904 | omni_crm / crm_customer_rating (+1 table) | Centralized customer credit governance, read-only sync lookup | Real-time agent credit rating and blacklist verification |

```mermaid
flowchart LR
    GW["omni-gateway (8102)<br/>3 External Routes + 3 Internal Block Routes"] --> FLT["omni-flight (8115)<br/>41 flt_* Tables"]
    GW --> PRC["omni-pricing (8116)<br/>52 prc_* Tables"]
    GW --> BKG["omni-booking (8117)<br/>51 bkg_* Tables + 5 Realtime Views"]
    FLT -- "Outbox: flight.dynamic.changed.v1" --> BKG
    BKG -- "Outbox: booking.quota.usage.v1" --> PRC
    PRC -- "Sync Feign + Outbox Callback" --> WF["omni-workflow (8103)<br/>PRICING_AGREEMENT / DELETE"]
    BKG -- "Sync Feign (X-Internal-Token)" --> FLT
    BKG -- "Sync Feign (X-Internal-Token)" --> PRC
    BKG -- "Sync Feign: customer-rating" --> CRM["omni-crm (8104)<br/>crm_customer_rating"]
```

In the cloud console Workspace App Catalog, all three services are unified under the standalone `cargo-ops` (Air Cargo) domain so business users move seamlessly across workflows without seeing underlying service boundaries:

![Unified Air Cargo three-service view inside the Workspace App Catalog](../images/en-US/cargo-workspace-catalog.png)

## 2. Tenant Isolation, Gateway Defenses & Internal Channel Boundaries

1. Prefix-scoped `TenantLine` isolation: Each service injects `tenant_id` predicates strictly on its own business table prefix (`flt_*`, `prc_*`, `bkg_*`). `sys_mq_message` and `sys_tenant_provision_receipt` are explicitly excluded so the Outbox relay `mqRelayHandler` can scan across tenants and tenant provisioning receipts remain globally readable.
2. Explicit external routes & zero internal exposure at Gateway: `omni-gateway` exposes `/api/flight/**`, `/api/pricing/**`, and `/api/booking/**`, while blocking `/api/internal/**` from public access via `block-internal-flight`, `block-internal-pricing`, and `block-internal-booking` (`no://op` + HTTP 404). Every internal Feign call carries `X-Internal-Token`, which each downstream service validates.
3. Security & audit baseline: All external write endpoints declare `@PreAuthorize` (**114 fine-grained permission codes total**: original 66 + 4 menus and 21 pricing v2 permissions in `auth/0054` + 9 menus and 14 capacity/space permissions in `auth/0055`, governing 30 admin pages, granted in full to `SUPER_ADMIN` and `CARGO_CONTROLLER`, with zero grants to `CARGO_AGENT`) and `@OperLog`, and each service implements the `XssConfigProvider` SPI to join the platform's three-layer XSS defense.

## 3. Asynchronous Initialization Chain: 14-Day Schedules to 95 Space Pools

Capacity preparation chains XXL-JOB and Transactional Outbox together, completely avoiding distributed XA transactions:

```mermaid
sequenceDiagram
    participant JOB as XXL-JOB<br/>flightScheduleGenerateHandler
    participant FLT as omni-flight (omni_flight)
    participant RELAY as Outbox Relay<br/>mqRelayHandler
    participant BKG as omni-booking (omni_booking)

    JOB->>FLT: Trigger daily at 00:30 (or manually via UI)
    FLT->>FLT: Idempotently generate next 14-day legs from 7 templates (126 legs)
    FLT->>FLT: Insert sys_mq_message in same local TX<br/>(flight.dynamic.changed.v1)
    RELAY-->>BKG: Deliver asynchronously via RocketMQ (at-least-once)
    BKG->>BKG: Deduplicate via bkg_event_inbox unique key
    BKG->>BKG: Combine with bkg_preset_sp_switch to initialize<br/>bkg_flight_quota (95 pools) + bkg_flight_sp_sale (400 switches)
    BKG->>BKG: Write initialization audit trail to bkg_flight_init_log
```

- Upstream dynamic schedules: `flightScheduleGenerateHandler` rolls out the next 14 days of legs using aircraft payload templates (freighter B77F at 102000 kg / 612 m³; passenger belly A359 deducting 280 passengers and 4200 kg baggage), while also allowing one-click idempotent generation and ad-hoc aircraft swaps in the UI:

![Live Flight Schedules & Simulated Generation view showing 126 legs across 14 days and one-click generation](../images/en-US/flight-schedule.png)

- Downstream space pools & policy switches: After deduplicating incoming events via `bkg_event_inbox`, `omni-booking` populates flight quotas and sellable policy switches automatically; controllers can also rebuild space by flight or airport via Space Preset & Rebuild after emergency aircraft swaps or preset updates:

![Live Space Preset & Rebuild view showing initialized daily flight space quotas and open policies](../images/en-US/booking-space-preset.png)

## 4. Choosing Between Synchronous Feign and Asynchronous Outbox

| Interaction Scenario | Communication Pattern | Core Rationale |
|---|---|---|
| Schedule update -> Initialize/refresh space pools | Async Outbox (`flight.dynamic.changed.v1`) | Batch throughput workload; transient booking spikes must never block schedule publishing |
| Booking confirmation -> Write back agreement used weight | Async Outbox (`booking.quota.usage.v1`) | Consumed idempotently via `prc_event_inbox`, avoiding row-lock contention on quota ledgers during peak booking |
| Reservation validation of AWB stock / rates / cutoffs / CRM credit | Sync OpenFeign | Governs oversell prevention, embargoes, blacklists, and exact pricing — requires immediate strong consistency |

## Further Reading

- Next chapter: [6. 12-Step Serial Validation Engine & Live Tiered Rating](cargo-validation-and-pricing-engine.en.md)
- Capacity & Space Deep Dive: [9. Capacity SSOT, Season SCR-SSIM, 5-Mode Gantt & 4-Tier Realtime Availability Views](cargo-capacity-season-scr-and-gantt.en.md)
- Hands-on guide: [Air Cargo Tutorial (1): Flight Capacity & Tariff Quota Preparation](usage-cargo-capacity-pricing.en.md)
- Authoritative reference: [Air Cargo Booking Domain Engineering Facts](../cargo-booking.en.md)
