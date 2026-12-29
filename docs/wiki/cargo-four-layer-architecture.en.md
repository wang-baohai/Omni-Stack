# 4. Air Cargo Four-Layer Architecture, 87-Table Boundaries & 91-Permission Governance

The previous three foundation articles walked through airline cargo essentials: freighters vs. passenger bellies, volumetric vs. chargeable weight, 112 AWB Mod-7 validation, no-AWB 120% split allocation, CBA `FBL/4` messages, and pull-goods revenue rollover. As the master architectural blueprint of the **Air Cargo series (WIKI-17)**, this article consolidates `omni-flight` (8115) + `omni-pricing` (8116) + `omni-booking` (8117) + `omni-crm` (8104 agent rating) + `omni-workflow` (8103 pricing approvals) — covering **87 business tables, 21 admin pages + standalone Agent Portal, and 91 fine-grained permissions** — across **L4 Business Architecture -> L5 Application Architecture -> L6 Data Architecture -> L7 Technical Architecture**.

---

## 1. L4 Business Architecture: Five Core Capability Domains & 7-Stage Lifecycle Map

Air cargo is a precision coordination game centered on **maximizing revenue from scarce, perishable belly and freighter capacity**. Omni-Stack partitions airline cargo capabilities into five autonomous business domains:

| Capability Domain | Owning Service | Frontend Entry (21 Admin Pages + Portal) | Core Business Value |
|---|---|---|---|
| **1. Capacity & Scheduling** | `omni-flight` (8115) | 3 pages: Capacity Overview, Airports & Interline Rules, Flight Schedules & Payload | Rolls forward 14-day dynamic legs daily from 7 freighter/belly/RFS templates, automatically deducting passenger and baggage weight on passenger flights |
| **2. Pricing Engine v2 & Quotas** | `omni-pricing` (8116) | 8 pages: Pricing Overview, Sales Policies, 5-Tab Agreement Quotas, 112 AWB Stock, 6-Tab Master Config, Templates & Agreement Rates, 6-Tab TACT/Special/Extra Charges, Rating Workbench & Trace | Two-level templates, agreement approval publishing (3-table read model), 6-step short-circuit / 9-step filtering / 12 billing formulas, 3-hop FX, 6-tab trace diagnostics, face-charge switch, quota assessments & dead-freight penalties, and two-stage `.xlsx` import |
| **3. Booking Approval & Changes** | `omni-booking` (8117) | 7 pages: Booking Overview, Space Preset, Booking Management, 5-Panel Approval Desk, 120% No-AWB Split, Change Review, Approval Feature Flags | 12-step serial validation, hard `blnUld` gate for no-AWB block space, 120% elastic auto-confirm with overflow downgrade to `NN`, and 4-strategy hybrid change auto-splitting |
| **4. Pre-Loading CBA & Pull-Goods** | `omni-booking` (8117) | 3 pages: Pre-Loading (CBA), Station Pull-Goods & Rebooking, ULD Transit & Yard Capacity | Aggregates `SS` shipments into monotonically versioned CBA snapshots, generates standard IATA `FBL/4` messages, and rolls pull-goods freight cleanly into next-day `pullGoodsFee` |
| **5. Agent Ecosystem & Credit Control** | `omni-booking` + `omni-crm` | Standalone `/agent-portal` + OpenAPI `/api/booking/open/**` | Self-service booking, changes, and station receipts for agents; synchronous `omni-crm` credit-rating & blacklist checks; `CARGO_AGENT` strictly blocked from admin pricing and flight-control endpoints |

### 91 Fine-Grained Permissions & Role Boundaries

The air cargo stack governs **91 RBAC permissions** in total (66 original permissions + 4 menus and 21 action permissions added in `auth/0054` for pricing v2, covering `pricing:master:*`, `pricing:agreement:*`, `pricing:tact:*`, `pricing:extra:*`, `pricing:adjust:*`, `pricing:guide:*`, `pricing:rule:*`, `pricing:calc:*`, `pricing:quota:relief/penalty`, and `pricing:import:execute`):
- **`SUPER_ADMIN` / `CARGO_CONTROLLER` (Flight Control & Pricing Admins)**: Granted all 91 permissions.
- **`CARGO_AGENT` (External Freight Forwarders)**: Scoped strictly to `/agent-portal` self-service booking, own reservations, and change requests; any call to admin pricing or flight-control endpoints returns `403`.

---

## 2. L5 Application Architecture: 3+2 Microservice Collaboration, Sync Checks x Async Outbox

```mermaid
flowchart TB
    subgraph Entry["Frontend & External Access"]
        AdminUI["Workspace cargo-ops (21 Admin Pages)"]
        PortalUI["Standalone Agent Portal /agent-portal"]
        OpenAPI["External Forwarder ERP /api/booking/open/**"]
    end

    GW["omni-gateway :8102<br/>3 External Routes + 3 Internal Blocks (no://op 404)"]

    subgraph Cargo["Three Core Air Cargo Services"]
        FLT["omni-flight :8115<br/>7 flt_* Tables<br/>flightScheduleGenerateHandler"]
        PRC["omni-pricing :8116<br/>52 prc_* Tables<br/>3 Pricing Jobs + Two-Level Cache"]
        BKG["omni-booking :8117<br/>28 bkg_* Tables<br/>12-Step Check + 5-Panel + CBA + Pull-Goods"]
    end

    subgraph Platform["Platform Collaborating Services"]
        CRM["omni-crm :8104<br/>crm_customer_rating Credit Rating"]
        WF["omni-workflow :8103<br/>PRICING_AGREEMENT / DELETE Approval"]
        MQ["RocketMQ + XXL-JOB"]
    end

    AdminUI --> GW
    PortalUI --> GW
    OpenAPI --> GW
    GW --> FLT
    GW --> PRC
    GW --> BKG

    BKG -->|"Sync Feign: Airports/RFS/MCT/Dynamic"| FLT
    BKG -->|"Sync Feign: Products/AWB/Rating v2"| PRC
    BKG -->|"Sync Feign: Blacklist/Credit Rating"| CRM
    PRC -->|"Sync Feign: Idempotent Agreement Approval"| WF

    FLT -->|"Outbox: flight.dynamic.changed.v1"| MQ --> BKG
    BKG -->|"Outbox: booking.quota.usage.v1"| MQ --> PRC
    WF -->|"Outbox: workflow-domain-event"| MQ --> PRC
```

### Four XXL-JOB Business Schedulers + Three Outbox Relays
- **`omni-flight`**: `flightScheduleGenerateHandler` (runs daily at `00:30` by default to roll forward 126 legs across 14 days) + `mqRelayHandler`.
- **`omni-pricing`**: `guideGenerateJobHandler` (batch rate-guide generation), `quotaFlightAdjustJobHandler` (recalculates agreement quotas on flight changes), `quotaCheckCalcJobHandler` (periodic quota assessment & dead-freight penalty calculation) + `mqRelayHandler`.
- **`omni-booking`**: `mqRelayHandler` (delivers agreement quota usage and domain events).

---

## 3. L6 Data Architecture: 87 Business Tables Grouped by Subdomain & Core ER Model

The three air cargo databases hold **87 business tables** (`omni_flight` 7 tables + `omni_pricing` 52 tables + `omni_booking` 28 tables), each protected by prefix-scoped `TenantLine` interception while explicitly excluding `sys_mq_message` and `sys_tenant_provision_receipt`:

| Database & Scale | Migration Evolution & Subdomain Breakdown |
|---|---|
| **`omni_flight` (7 tables)** | Airports & shared cutoffs (2), RFS trucking routes & interline MCT (2), aircraft templates & 14-day dynamic payloads (3) |
| **`omni_pricing` (52 tables, `0001`–`0007`)** | Core products/policies/tiers/AWB ranges/SLM costs (7), polymorphic groups/ULD base weights/region rounding/30-day 3-hop FX (12), 2-level templates/agreement lifecycle/3-table published read model (11), TACT/special cargo/extra charges/single-AWB adjustments/guides/4 rules (13), rating v2 traces/abnormal queue/accumulator pool (3), 5-tab quota assessments/reliefs/penalties (6) |
| **`omni_booking` (28 tables)** | Rules & 6 feature flags (7), flight space pools & init logs (3), reservations/segments/attachments/history/change requests (6), CBA pre-loading & `FBL/4` messages (5), ULD/AWB yard capacity & pull-goods (4), Agent Portal & event inbox (3) |

### Core Aggregates & Cross-Service Relations (ER)

```mermaid
erDiagram
    flt_dynamic_leg ||--o{ bkg_flight_quota : "initializes_via_outbox"
    bkg_flight_quota ||--o{ bkg_flight_sp_sale : "controls_policy_sale"
    prc_agreement ||--o{ prc_rate_published : "publishes_read_model_on_approval"
    prc_rate_published ||--o{ prc_freight_calc_log : "evaluated_by_engine_v2"
    bkg_reservation ||--o{ bkg_segment : "has_legs"
    bkg_reservation ||--o{ bkg_reservation : "120pct_master_to_sub"
    bkg_reservation ||--o{ bkg_change_request : "mutated_by_4_strategies"
    bkg_reservation ||--o{ bkg_cba_publish_content : "snapshotted_in_cba"
    bkg_cba_publish ||--o{ bkg_cba_msg_log : "emits_iata_fbl4"
    bkg_reservation ||--o{ bkg_pull_goods_item : "rolls_pullGoodsFee_next_day"

    bkg_reservation {
        bigint id PK
        bigint tenant_id
        varchar booking_no UK
        char awb_type "A=No-AWB Block, B=With-AWB"
        varchar active_awb_key UK "Active 112 AWB anti-collision key"
        varchar bln_uld "Required ULD config for no-AWB SS"
        decimal chargeable_weight
        decimal total_freight
        varchar status "NN/SS/CANCELLED"
    }
    prc_rate_published {
        bigint id PK
        bigint tenant_id
        bigint agreement_id FK
        varchar origin_code
        varchar dest_code
        datetime publish_time "Idempotent publish latch"
    }
    prc_freight_calc_log {
        bigint id PK
        bigint tenant_id
        varchar trace_no UK "6-tab diagnostic trace ID"
        varchar hit_source "AGREEMENT/TACT_N/ADJUST_ZQ"
        decimal final_freight
    }
```

---

## 4. L7 Technical Architecture: High-Concurrency Rating Cache, Transaction Boundaries & Six Tenant Flags

### 4.1 High-Availability Rating Engine v2 Pillars (`omni-pricing`)
1. **Two-Level Cache + Single-Flight + Circuit Breaker (`PricingTwoLevelCache`)**: The 3-table published read model runs behind Caffeine L1 + Redis L2 (with jittered TTL against cache stampedes) and `CompletableFuture` single-flight coalescing. **5 consecutive Redis failures open a 30-second circuit breaker** that degrades gracefully to local evaluation so Redis hiccups never stall airline booking. Mutations broadcast cluster-wide invalidation via Redis Pub/Sub (`prc:cache:evict`) inside database transaction `afterCommit`.
2. **Real-Time Domestic Face-Charge Switch (`FaceChargeSwitchService`)**: Coordinates Redis Pub/Sub (`prc:switch:face_charge:sync`) with a local `AtomicBoolean`, locking currency precision `scale` prior to deduction and recalculating converted FX totals consistently.
3. **Zero-Drift Interline Proration & Self-Healing Abnormal Queue**: `IncomePreallocationKeeper` prorates multi-leg interline freight and assigns all rounding remainders strictly to the final leg. Missing FX (`NO_FX_RATE`) or unpriced requests land in `prc_rate_abnormal` and transition to `RESOLVED` via one-click re-rating once missing config is added.

### 4.2 Booking Core Strong Consistency & Audit Boundaries (`omni-booking`)
1. **Active AWB Uniqueness Guard**: `bkg_reservation.active_awb_key` blocks concurrent duplicate reservations on the same 112 AWB number at the database layer, paired with IATA Mod-7 verification and live `omni-pricing` stock ownership checks.
2. **Independent Failure Trail via `Propagation.REQUIRES_NEW`**: When a change approval or execution throws a business exception and rolls back the primary transaction, a separate `REQUIRES_NEW` transaction persists the failure cause and context to `bkg_history` for 100% audit traceability.
3. **Six Tenant-Level Feature Flags (`bkg_config_flag`, all `0` by default)**: Dynamically toggle departed-flight confirmation (`SPC_BOOKING_FLIGHT_DEP_SS`), external sales-policy checks, agent AWB stock bypass / internal range substitution, and optional external `omni-workflow` routing for bookings and change requests — preserving flexibility with zero Flowable intrusion in `omni-booking`.

---

## Further Reading

- [5. Three-Service Split, 87-Table Boundaries & Schedule-to-Space Sync](./cargo-architecture-three-services.en.md)
- [6. 12-Step Serial Validation Engine & Live Tiered Rating](./cargo-validation-and-pricing-engine.en.md)
- [7. 5-Panel Approval, 120% No-AWB Split & 4-Strategy Changes](./cargo-approval-allocation-and-change.en.md)
- [8. CBA Pre-Loading Publish, FBL/4 Messages & Pull-Goods Next-Day Revenue](./cargo-cba-fbl-and-pull-goods.en.md)
- [9. Agent Portal, OpenAPI & Six Tenant Feature Flags](./cargo-portal-openapi-and-flags.en.md)
- [Air Cargo Booking Domain Engineering Truth](../cargo-booking.en.md)
