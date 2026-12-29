# Air Cargo Booking Domain (omni-flight / omni-pricing / omni-booking) Engineering Facts

## 1. Module Boundaries and Runtime Properties

The Air Cargo Booking domain uses a three-service + incremental CRM rating microservice architecture that decouples flight capacity, pricing/quota governance, and the core booking lifecycle, while reusing Omni-Stack's tenant isolation, Transactional Outbox, XXL-JOB scheduling, and RBAC security baseline.

| Service ID | HTTP / Mgmt / XXL-JOB Ports | Java Package / API Prefix | Database / Tenant Table Prefix | Core Responsibility |
|---|---|---|---|---|
| omni-flight | 8115 / 19915 / 9915 | com.omni.flight / /api/flight | omni_flight / flt_ (41 business tables) | Two-table SSOT dynamic model ($C_n^2$ logical legs + 8-state merge), airports & shared cut-offs, RFS/transit MCT, aircraft cabin doors, IATA seasons & SCR-SSIM dual-track, 80% execution rate, loop routes & daily capacity pools, 5-mode weekly/monthly Gantt planning & 3-file ZIP export |
| omni-pricing | 8116 / 19916 / 9916 | com.omni.pricing / /api/pricing | omni_pricing / prc_ (52 business tables) | Pricing master data (polymorphic groups / ULD base weights / regional precision / 30-day 3-hop FX), level-2 templates & agreement approval publish (3-table read model), TACT / special cargo / surcharges / single-AWB adjustments / guide rates, Rating Engine v2 (6-step short-circuit / 9-step filter / 6-tab diagnostics / face-charge switch / exception self-healing), 5-tab quota panorama & deadfreight penalties, two-phase .xlsx pre-check import, 112 AWB stock ranges & flight variable costs |
| omni-booking | 8117 / 19917 / 9917 | com.omni.booking / /api/booking | omni_booking / bkg_ (51 business tables + 5 realtime views) | 4-tier realtime availability views (`GREATEST` deduplication + `NULLIF` zero guard), 15 marketing-scope & rule tables, 12-step validation engine (15 refinements), 5-panel approve (4-dim ratios / 10k-CNY margin / ULD diff CSV), live-SQL 120% no-AWB allocation, 4-strategy changes, full-modal CBA & FBL/4 (PDF/CSV), cross-board pull-goods & `BULK`-last grouping, oversize cargo door check (PDF), charter truck dispatch, Agent Portal & OpenAPI |
| omni-crm (incremental) | 8104 / 19904 / 9904 | com.omni.crm / /api/internal/crm/customer-rating | omni_crm / crm_customer_rating (+1 table) | Cargo agent credit rating and blacklist lookup (called synchronously by omni-booking) |

### Key Architectural Constraints

- Tenant isolation boundary: All three services enable TenantLine strictly for their own table prefixes (`flt_*`, `prc_*`, `bkg_*`); sys_mq_message and sys_tenant_provision_receipt remain excluded from tenant interception so Outbox relay and provisioning receipts stay globally readable.
- Gateway routing and internal API isolation: omni-gateway (8102) declares 3 public routes (`/api/flight/**`, `/api/pricing/**`, `/api/booking/**`) paired with block-internal-flight, block-internal-pricing, and block-internal-booking (no://op returning 404). All `/api/internal/**` endpoints require service-to-service X-Internal-Token.
- Self-contained runtime without Flowable coupling: omni-booking owns its state machine and approval runtime directly and supports optional workflow integration through tenant flags (SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL, SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW), without adding Flowable dependencies to omni-booking.
- Security and auditing: All external write endpoints declare @PreAuthorize (114 fine-grained permissions total, including pricing v2 `auth/0054` and capacity & space control `auth/0055`) and @OperLog, and implement XssConfigProvider SPI for three-layer XSS defense.

---

## 2. Data Model and Actual Seed Baseline

Every record below is taken directly from the Liquibase seeds and live Docker omni-stack databases (omni_flight, omni_pricing, omni_booking, omni_crm).

### 2.1 omni-flight (41 `flt_*` Business Tables)

Evolved through Liquibase migrations `flight/0001` ~ `flight/0006` into a full air-cargo capacity platform (all 41 `flt_*` business tables are governed by `FlightTenantTablePolicy` tenant interception, while `sys_mq_message` and `sys_tenant_provision_receipt` remain excluded):

- **Core stations, interline rules & two-table SSOT dynamic model (`0001`–`0003`)**: `flt_airport`, `flt_airport_share_config`, `flt_rfs_route`, `flt_transit_connect_rule`, `flt_aircraft_payload_template`, `flt_dynamic_flight` (master flight), `flt_dynamic_leg` ($C_n^2$ logical legs with BJ/UTC/LC timezone + DST), `flt_payload`, `flt_schedule`, `flt_code_share`, `flt_single_route`, etc., supporting 8-state priority merging and manual lock protection;
- **Aircraft cabin doors, IATA seasons & SCR-SSIM dual-track (`0004`)**: `flt_actype`, `flt_actype_cabin`, `flt_actype_cabin_door` (exposed internally to oversize-cargo door validation), `flt_airport_work_config`, `flt_season`, `flt_season_airport_scr` (`is_version = N/Y` dual-track isolation + `SAL/SRD/HDB/SHL/KPL`), `flt_season_scr_diff`, `flt_season_hbd_plan`, `flt_execution_rate_stat` (Domestic/International/Traffic-Right 80% slot execution rate);
- **Loop routes, seasonal pools & 5-mode Gantt planning (`0005`–`0006`)**: `flt_loop_route`, `flt_loop_route_leg`, `flt_season_pool_plan`, `flt_season_pool`, `flt_season_pool_statis`, `flt_capacity_aircraft`, `flt_capacity_plan`, `flt_capacity_plan_flight`, `flt_capacity_plan_maintenance`, `flt_capacity_publish_flight_id` (`AUTO_INCREMENT >= 200000000`), `flt_capacity_publish_flight`, `flt_capacity_income_version`, etc., powering 5-mode Gantt scheduling and 3-file ZIP schedule package export.

- 9 seeded airports (flt_airport):
  - Domestic hubs/stations: PVG (Shanghai Pudong International Airport, D/CM, origin cut-off 120h / transit 168h / international 336h), SHA (Shanghai Hongqiao), PEK (Beijing Capital), CAN (Guangzhou Baiyun), HGH (Hangzhou Xiaoshan), NKG (Nanjing Lukou).
  - International stations: LAX (Los Angeles International, I/IN), FRA (Frankfurt, I/CM), NRT (Tokyo Narita, I/CM).
- 2 RFS truck routes (flt_rfs_route): PVG → HGH (trans_hours = 3, require_attachment = 1 mandatory booking letter attachment), PVG → NKG (trans_hours = 4, require_attachment = 1).
- 4 PVG transit connection rules (flt_transit_connect_rule): D → I minimum 180 min, I → D 180 min, D → D 120 min, I → I 150 min.
- 7 aircraft payload templates (flt_aircraft_payload_template):

| Aircraft | Leg | Pax/Freighter Flag | Max Payload Weight (kg) | Max Payload Volume (m³) | Pax / Baggage Deduction Baseline |
|---|---|---|---|---|---|
| B77F | PVG → LAX | C (Freighter) | 102000.000 | 612.000 | No passenger deduction |
| B77F | PVG → FRA | C (Freighter) | 100000.000 | 600.000 | No passenger deduction |
| A359 | PVG → LAX | P (Passenger belly) | 18500.000 | 111.000 | 280 pax, baggage 4200.000 kg / 25.200 m³ |
| B789 | PVG → NRT | P (Passenger belly) | 15000.000 | 90.000 | 240 pax |
| A333 | PEK → PVG | P (Passenger belly) | 16000.000 | 96.000 | 260 pax |
| RFS | PVG → HGH | C (Road Feeder) | 15000.000 | 75.000 | No passenger deduction |
| RFS | PVG → NKG | C (Road Feeder) | 15000.000 | 75.000 | No passenger deduction |

- 14-day simulated dynamic schedules (flt_dynamic_leg): Generated on a rolling basis by XXL-JOB flightScheduleGenerateHandler (default `0 30 0 * * ?`), producing 126 live legs across 9 daily flights: CK221 (PVG→LAX), CK223 (PVG→FRA), MU583 (PVG→LAX), MU523 (PVG→NRT), MU5101 (PEK→PVG), MU5102 (SHA→PEK), FM9301 (CAN→PVG), CK9001 (PVG→HGH RFS), CK9002 (PVG→NKG RFS).

### 2.2 omni-pricing (52 `prc_*` Business Tables)

Evolved through Liquibase migrations `pricing/0001` ~ `pricing/0007` into a full enterprise air cargo pricing domain (all 52 `prc_*` business tables are governed by `PricingTenantTablePolicy` tenant interception, while `sys_mq_message` and `sys_tenant_provision_receipt` remain excluded):

- **Core products, policies, tariffs & AWB stock (7 tables)**: `prc_product`, `prc_sales_policy`, `prc_rate_tariff`, `prc_agreement_quota`, `prc_awb_stock_range`, `prc_flight_cost`, `prc_event_inbox`
- **Polymorphic groups & global master data (12 tables, `0003`)**: `prc_group`, `prc_group_member`, `prc_weight_level`, `prc_weight_level_item`, `prc_density_level`, `prc_density_level_item`, `prc_uld_base_weight`, `prc_uld_base_weight_log`, `prc_line_min_weight`, `prc_agent_min_charge`, `prc_area_precision`, `prc_fx_rate`, `prc_serial_config` (including 30-day 3-hop FX and CAS serial numbers)
- **Level-2 templates, agreement lifecycle & 3-table published read model (11 tables, `0004`)**: `prc_rate_template_l1`, `prc_rate_template_l2`, `prc_agreement`, `prc_agreement_item`, `prc_agreement_price`, `prc_agreement_date_range`, `prc_agreement_base_price`, `prc_agreement_delete`, `prc_rate_published_group`, `prc_rate_published`, `prc_rate_published_price`
- **TACT, special cargo, surcharges, single-AWB adjustments, guide rates & 4 rule families (13 tables, `0005`)**: `prc_tact_rate`, `prc_special_cargo_rate`, `prc_extra_charge_rate`, `prc_awb_adjust_rate`, `prc_awb_additional_fee`, `prc_adjust_threshold`, `prc_guide_rate`, `prc_guide_gen_config`, `prc_rule_match_priority`, `prc_rule_bottom_match`, `prc_rule_tact_extra`, `prc_rule_linkage`, `prc_tact_period_lock`
- **Rating Engine v2 traces, exception queue & add-up pool (3 tables, `0006`)**: `prc_freight_calc_log`, `prc_rate_abnormal`, `prc_addup_pool`
- **Quota enhancements, 3 adjustment pools & deadfreight penalties (6 tables, `0007`)**: `prc_quota_period_item`, `prc_quota_awb_detail`, `prc_quota_adjust`, `prc_quota_relief`, `prc_penalty_rule`, `prc_penalty_record`

- 3 cargo products (prc_product):
  - GEN (Standard General Cargo): allowed special handling codes GEN,HEA,BIG
  - EXPRESS (MU Express): allowed GEN,XPS,VAL
  - FRESH (MU Cold Chain): allowed PER,COL,ICE,AVI,GEN, commodities 0008,0010
- 5 sales policies (prc_sales_policy): STD_112 (112 standard AWB, require_limit_flag = 0), CONTRACT (112 block-space agreement, require_limit_flag = 1), PM (112 mail), SPA_STD (SPA interline), ULD_XFER (112 ULD transfer).
- 8 active tiered rate tariffs (prc_rate_tariff, currency CNY, valid 2026-01-01 ~ 2030-12-31):

| Tariff Code | Policy | Leg | Agent Scope | Chargeable Weight Band (kg) | Unit Rate (CNY/kg) | Minimum Charge (CNY) |
|---|---|---|---|---|---|---|
| TF-PVG-LAX-N | STD_112 | PVG → LAX | General | 0 ~ 44.999 | 45.0000 | 380.0000 |
| TF-PVG-LAX-Q45 | STD_112 | PVG → LAX | General | 45 ~ 299.999 | 36.0000 | — |
| TF-PVG-LAX-Q300 | STD_112 | PVG → LAX | General | 300 ~ 999.999 | 28.5000 | — |
| TF-PVG-LAX-Q1000 | STD_112 | PVG → LAX | General | `>= 1000` | 24.0000 | — |
| TF-PVG-LAX-BSA | CONTRACT | PVG → LAX | AGT001 | `>= 100` | 22.5000 | 500.0000 |
| TF-PVG-LAX-PM | PM | PVG → LAX | General | All weights | 26.0000 | 300.0000 |
| TF-PEK-PVG-DOM | STD_112 | PEK → PVG (D) | General | All weights | 6.5000 | 80.0000 |
| TF-PVG-HGH-RFS | STD_112 | PVG → HGH (D) | General | All weights | 2.0000 | 50.0000 |

- Agreement quota (prc_agreement_quota): AGM-PVG-LAX-2026 (agent AGT001, policy CONTRACT, leg PVG → LAX, WHOLEMON monthly commitment, check_type = 03, monthly agreed weight 50000.000 kg, daily planned weight 5000.000 kg).
- 3 112 AWB stock ranges (prc_awb_stock_range):
  - 112-1000000 ~ 1099999: AGT001 (IATA 0831234, international I)
  - 112-2000000 ~ 2099999: AGT001 (domestic D)
  - 112-3000000 ~ 3099999: AGT002 (IATA 0835678, international I)

### 2.3 omni-booking (51 `bkg_*` Business Tables + 5 MySQL 8 Realtime Availability Views)

Evolved through Liquibase migrations `booking/0001` ~ `booking/0010` into a full-modal space control execution core (all 51 `bkg_*` business tables and 5 realtime views enforce tenant isolation while `sys_mq_message` and `sys_tenant_provision_receipt` remain excluded), grouped by subdomain:
- Rules & feature flags (7 tables): bkg_config_flag, bkg_embargo_rule, bkg_charter_cabin, bkg_approve_rule, bkg_auto_confirm_rule, bkg_preset_sp_switch, bkg_preset_sp_switch_detail
- Marketing-scope authorization, SPL groups & master rules (15 tables, `0008`): `bkg_marketing_dept`, `bkg_marketing_office`, `bkg_data_permission`, `bkg_user_setting`, `bkg_air_route_control`, `bkg_charter_company`, `bkg_spl_group`, `bkg_embargo_airport`, `bkg_license_agreement`, `bkg_participant_vip`, etc.
- Flight space control & 4-tier realtime availability views (3 tables + 5 views, `0007` & `0010`): bkg_flight_quota, bkg_flight_sp_sale, bkg_flight_init_log + `v_child_ss_booked`, `v_flight_booked`, `v_sp_booked`, `v_sp_quota`, `v_routing_availability` (top-level dual-null parent guard + `GREATEST(parentCfm, SUM(childSS))` anti-double-counting + `NULLIF` zero-payload guard)
- Reservations & changes (6 tables): bkg_reservation, bkg_segment, bkg_attachment, bkg_history, bkg_change_request, bkg_change_detail
- CBA preloading, operation ledger & dual-level remark logs (7 tables, incl. `0009`): bkg_cba_publish, bkg_cba_publish_leg, bkg_cba_publish_content, bkg_cba_flight_remark, bkg_cba_msg_log, `bkg_cba_flight_operation`, `bkg_cba_flight_remark_log`
- ULD/AWB stock, pull-goods, oversize cargo & charter trucks (10 tables, incl. `0009`): bkg_cargo_stock_uld, bkg_cargo_stock_awb, bkg_pull_goods_uld, bkg_pull_goods_item, `bkg_exceed_goods`, `bkg_exceed_goods_item`, `bkg_truck_order`, `bkg_truck_order_vehicle`, `bkg_truck_order_awb`, etc.
- Agent Portal & inbox (3 tables): bkg_agent_portal_user, bkg_portal_notification, bkg_event_inbox

- 6 tenant feature flags (bkg_config_flag, all default 0/false):
  - SPC_BOOKING_FLIGHT_DEP_SS: allow SS confirmation after departure
  - SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION: enable external sales policy extension check
  - SPC_AGENT_TICKET_SKIP_VALIDATION: bypass agent AWB stock validation
  - SPC_AGENT_TICKET_USE_INTERNAL: switch to internal AWB stock lookup
  - SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW: trigger external workflow on booking changes
  - SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL: trigger external workflow on booking approval

The screenshot below corresponds to the official seed declarations of the six tenant-level bkg_config_flag feature flags in scripts/sql/seed/booking.sql:

![Seed evidence of six bkg_config_flag feature flags in booking.sql](images/en-US/evidence-cargo-booking-flags-sql.png)

- Seeded rules & live initialized footprint:
  - Embargo rule: network-wide explosives embargo example (special handling code REX)
  - Charter cabin rule: CK221 PVG → FRA assigned to CEAIR_CHARTER_CO
  - Auto-confirm airport rule: PEK → PVG MU5101 STD_112 GEN (priority 1)
  - Live initialized capacity: 95 bkg_flight_quota flight space rows and 400 bkg_flight_sp_sale policy switch rows.

---

## 3. Seven-Stage End-to-End Business Flow and Live Verified Trace

```mermaid
flowchart LR
    S1["1. Schedule & Space Init\nflightScheduleGenerateHandler\n126 legs -> 95 space pools"] --> S2["2. Booking & 12-Step Validation\nRES-873AA5FA-1 / 112-10254462\n150kg x 36 = 5400 CNY"]
    S2 --> S3["3. 5-Panel Approve & Transfer\nRES-2451E988-2 No-AWB block\nblnUld=2(PMC) -> SS"]
    S3 --> S4["4. 120% No-AWB Allocation\nSUB-4CFA4851-C 550kg -> SS\nSUB-A3EC2492-D 200kg -> NN"]
    S4 --> S5["5. 4-Strategy Change & Split\nCHG-8CB882C6-5 pcs -> AGREED\nCHG-7C1D393D-0 remark -> APPLYING"]
    S5 --> S6["6. CBA Publish & FBL/4\nCK221 / 2026-12-27 v1\n112 pcs / 1350kg / 1.32% load"]
    S6 --> S7["7. Pull-Goods & Next-Day Revenue\nPULL-D153572F -> 2026-12-28\n5400 CNY rolled into pullGoodsFee"]
```

### Stage 1: Schedule Generation and Flight Space Initialization

1. omni-flight XXL-JOB flightScheduleGenerateHandler rolls forward 14 days of dynamic flight legs (126 live legs) and payload snapshots from the 7 aircraft templates, publishing flight.dynamic.changed.v1 via Transactional Outbox.
2. omni-booking consumes flight.dynamic.changed.v1 (deduplicated via bkg_event_inbox), applies bkg_preset_sp_switch templates, and initializes bkg_flight_quota (95 rows) and bkg_flight_sp_sale (400 rows), logging each initialization in bkg_flight_init_log.
3. Space controllers can also manually adjust sellable weight, volume, ULD limits, and policy switches in the Space Preset & Init page.

### Stage 2: Booking Creation and the 12-Step Validation Engine

POST /api/booking/reservations executes BookingValidationEngine sequentially:
1. Core field and piece/weight/volume sanity checks;
2. AWB-type validation: for AWB bookings (awb_type = B), verifies IATA mod-7 check digit and calls omni-pricing to validate 112 stock ownership and uniqueness (e.g. 112-10254462 matches AGT001's 112-1000000~1099999 international range);
3. Embargo rule enforcement (blocks special handling code REX);
4. Airport open status and shared cut-off hours (flt_airport & flt_airport_share_config);
5. Multi-leg transit minimum connection time (flt_transit_connect_rule, e.g. PVG D→I requires `>= 180 min`);
6. Agent credit rating and blacklist check via synchronous omni-crm /api/internal/crm/customer-rating/query;
7. Product / special-handling / commodity compatibility via omni-pricing;
8. Charter cabin protection (CK221 PVG→FRA reserved for CEAIR_CHARTER_CO);
9. Sales policy switch and approval rule checks (bkg_flight_sp_sale, bkg_approve_rule);
10. RFS truck leg auto-padding and mandatory attachment enforcement (for PVG→HGH/PVG→NKG where require_attachment = 1, missing attachments trigger rollback);
11. Agreement quota verification (CONTRACT checks AGM-PVG-LAX-2026 monthly/daily balance);
12. Live tariff calculation (/api/internal/pricing/calculate-rate) and auto-confirmation (bkg_auto_confirm_rule such as PEK→PVG MU5101 STD_112 GEN promotes directly to SS when capacity allows; otherwise queues as NN).

- Live E2E verified record: RES-873AA5FA-1 (112-10254462, awb_type = B, PVG → LAX, CK221, 150.000 kg, STD_112) matched TF-PVG-LAX-Q45 (36.0000 CNY/kg), computing freight 5400.0000 CNY.

### Stage 3: 5-Panel Approve Workbench and Bidirectional Flight Transfer

- 5-panel board (GET /api/booking/approve/board): Aggregates (1) capacity & payload summary, (2) pending/confirmed reservations, (3) revenue totals including rolled-in pullGoodsFee, (4) policy sale switches, and (5) flight remarks & CBA publish state for a flight date.
- No-AWB blnUld hard block: Approving a no-AWB parent reservation (awb_type = A) to SS is strictly rejected when blnUld (ULD/bulk build-up structure) is empty.
  - Live E2E verified record: Parent RES-2451E988-2 (awb_type = A, PVG → LAX, 50 pcs / 500.000 kg, TF-PVG-LAX-Q300 28.5000 CNY/kg, 14250.0000 CNY) was blocked on empty blnUld, then approved SS with 2(PMC).
- Bidirectional flight transfer (POST /api/booking/approve/transfer-flight): Atomically deducts space on the target flight, restores space on the source flight, and writes full before/after audit records to bkg_history.

The screenshot below shows the live 5-panel booking approval workbench where space controllers simultaneously review flight payload capacity, pending approvals, revenue summaries, and policy switches:

![Air cargo 5-panel booking approval workbench interface](images/en-US/booking-approve-board.png)

### Stage 4: 120% No-AWB Space Allocation

Approved SS no-AWB parent blocks (awb_type = A) split into concrete 112-AWB child reservations via POST /api/booking/allocate:
- 120% auto-confirm threshold: While cumulative allocated weight stays within 120% of the parent's approved weight, child reservations auto-confirm to SS; children exceeding 120% are preserved as NN for controller review.
- Live E2E verified records (from RES-2451E988-2, 500.000 kg parent → 600.000 kg 120% cap):
  1. SUB-4CFA4851-C (112-10254484, `40 pcs / 550.000 kg <= 600.000 kg`) → auto SS, 28.5000 CNY/kg, 15675.0000 CNY;
  2. SUB-A3EC2492-D (112-10254495, 20 pcs / 200.000 kg, cumulative `750.000 > 600.000 kg`) → NN, 36.0000 CNY/kg, 7200.0000 CNY.

### Stage 5: 4-Strategy Change Engine and Isolated Failure Audit

POST /api/booking/changes implements four strategies: FLIGHT_EDIT, CANCEL_ALL, SPLIT_EDIT, and REBOOK.
- Mixed FLIGHT_EDIT automatic split: When a request combines piece/density tweaks with review-required fields (such as remarks or routing), the engine splits it into two change requests—quantity/density changes apply immediately (AGREED), while review-required edits enter APPLYING.
  - Live E2E verified records: Submitting pieces 10 → 12 plus a remark change produced CHG-8CB882C6-5 (AGREED, auto-applied and audited) and CHG-7C1D393D-0 (APPLYING, approved by the controller).
- REQUIRES_NEW failure persistence: When change approval or execution throws a business error, failure details are written to bkg_history inside an independent Propagation.REQUIRES_NEW transaction so audit traces survive main-transaction rollback.

### Stage 6: CBA Preloading Publish and FBL/4 Messaging

- In the CBA Preloading page, controllers aggregate confirmed SS shipments for a flight date, attach flight remarks, and publish (POST /api/booking/cba/publish). The service creates versioned bkg_cba_publish / bkg_cba_publish_leg / bkg_cba_publish_content snapshots, calculates load factor, and persists an IATA FBL/4 message in bkg_cba_msg_log.
- Live E2E verified record: CK221 / 2026-12-27 publish v1 aggregated 112 pcs / 1350.000 kg, computing 1.32% load rate against B77F's 102000.000 kg max payload and generating a complete FBL/4 log entry.

### Stage 7: Terminal Pull-Goods, Replenishment, and Next-Day Revenue Rollup

- When confirmed cargo is offloaded at the terminal and re-protected onto a later flight (POST /api/booking/pull-goods), bkg_pull_goods_item records the offload and target flight date, rolling the offloaded freight fee automatically into the target date's approve-board pullGoodsFee.
- Live E2E verified record: PULL-D153572F offloaded 112-10254462 (12 pcs / 150.000 kg) from CK221 / 2026-12-27 and replenished it onto CK221 / 2026-12-28, rolling 5400.0000 CNY into the 2026-12-28 approve board pullGoodsFee.

### External Access Channels

- Agent Portal (/agent-portal + `/api/booking/portal/**`): Dedicated standalone route binding user accounts via bkg_agent_portal_user (e.g. AGT001 / SH0001) for self-service booking, reservation tracking, change requests, and bkg_portal_notification alerts.
- OpenAPI (`/api/booking/open/**`): External booking creation and status query channel sharing the exact BookingValidationEngine core.

---

## 4. Cross-Service Communication, Outbox Events, and Scheduled Jobs

| Direction | Mechanism | Topic / Endpoint | Idempotency & Reliability |
|---|---|---|---|
| omni-flight → omni-booking | Async Outbox (RocketMQ) | `flight.dynamic.changed.v1` / `flight.capacity.published.v1` | Sender sys_mq_message outbox (with precise `changeCodes`); receiver bkg_event_inbox unique event-ID deduplication |
| omni-booking → omni-pricing | Async Outbox (RocketMQ) | booking.quota.usage.v1 (consumer bookingQuotaUsageFunction) | Receiver prc_event_inbox deduplication updating agreement used weight |
| omni-booking → omni-flight | Sync OpenFeign | `/api/internal/flight/**` (airports, RFS, transit, legs, payloads, aircraft cabin door specs) | X-Internal-Token authentication |
| omni-booking → omni-pricing | Sync OpenFeign | `/api/internal/pricing/**` (products, policies, live rating, quotas, AWB stock) | Strong consistency during validation and re-rating |
| omni-booking → omni-crm | Sync OpenFeign | /api/internal/crm/customer-rating/query | Real-time credit rating & blacklist check |
| omni-flight XXL-JOB | Scheduled Job | `flightScheduleGenerateHandler` (`0 30 0 * * ?`), `flightSingleRouteRefreshHandler`, `flightSeasonGenerateHandler`, `flightSeasonHbdAutoGenerateHandler` + `mqRelayHandler` | Dual @XxlJob + @SystemJobMeta registration |
| omni-workflow → omni-pricing | Async Outbox (RocketMQ) | workflow-domain-event (consumer pricingWorkflowCompletionFunction) | Dual idempotency via `prc_event_inbox` + `publishTime != null`; atomically publishes the 3-table read model or applies published-agreement deletion upon approval |
| omni-pricing → omni-workflow | Sync OpenFeign | `/api/internal/workflow/model-version/current` & `/process-instance/start` | Zero Flowable dependency; drives `PRICING_AGREEMENT` and `PRICING_AGREEMENT_DELETE` approval workflows |
| omni-pricing XXL-JOB | Scheduled Job | `guideGenerateJobHandler`, `quotaFlightAdjustJobHandler`, `quotaCheckCalcJobHandler` + `mqRelayHandler` | All declare dual `@XxlJob` + `@SystemJobMeta` auto-registration annotations |
| omni-booking XXL-JOB | Scheduled Job | mqRelayHandler | Automatically relays pending `omni_booking.sys_mq_message` outbox rows |

---

## 5. Permissions and Frontend Entry Points

- Total permissions: 114 (66 original + 4 menus and 21 pricing v2 action permissions in `auth/0054` + 9 menus and 14 capacity/space action permissions in `auth/0055`, covering `flight:actype:*`, `flight:season:*`, `flight:pool:*`, `flight:plan:*`, `flight:execution:*`, `booking:availability:*`, `booking:exceed:*`, `booking:truck:*`, and `booking:marketing:*`), granted in full to `SUPER_ADMIN` and `CARGO_CONTROLLER`, with zero grants to `CARGO_AGENT`.
- Built-in roles: CARGO_CONTROLLER (full controller operations across flight, capacity planning, pricing, space, approve, change, CBA, pull-goods, oversize cargo, and charter trucks) and CARGO_AGENT (Agent Portal and self-service booking only; any request to backend admin endpoints returns 403).
- Workspace domain: cargo-ops (Air Cargo Operations), grouping ['booking', 'flight', 'pricing'] across 30 admin views plus the standalone /agent-portal:
  - Flight Capacity (8 views): Flight Overview, Airports & Transit Rules, Dynamic Schedules & Payloads, Aircraft Types & Cabin Doors (`/flight/actype`), Season & SCR-SSIM (`/flight/season-scr`), Loop Routes & Pool Plans (`/flight/pool-plan`), Capacity Planning Gantt (`/flight/capacity-plan`), Execution Rate 80% (`/flight/execution-rate`)
  - Pricing & Quotas (8 views): Pricing Overview, Tariffs & Policies, Agreement Quotas (5-tab panorama workbench), AWB Stock Ranges, Pricing Master Data (6 tabs), Templates & Agreements, TACT Special Cargo & Surcharges (6 tabs), Rate Workbench & Traces (with 6-tab diagnostics & face-charge switch)
  - Booking Core (14 views): Booking Overview, Space Preset & Init, Reservations, Approve Workbench (5-panel 4-dim ratios & 10k-CNY margin), No-AWB Allocation, Change Review, Approval & Feature Rules, CBA Preloading (with PDF/CSV export), Terminal Pull-Goods (with `BULK`-last ULD grouping), ULD Transfer & Stock, Realtime Routing Availability (`/booking/availability`), Oversize Cargo (`/booking/exceed-goods`), Charter Truck Dispatch (`/booking/truck`), Marketing & Route Authorization (`/booking/marketing-auth`)

---

## 6. Related Documentation

- Daily UI walkthroughs and chapter-by-chapter guides: [Air Cargo Booking Overview & 7-Stage Map](wiki/usage-cargo.en.md), [Flight Capacity & Tariff Quota Preparation](wiki/usage-cargo-capacity-pricing.en.md), [Reservation Creation, 5-Panel Approval & 120% Allocation](wiki/usage-cargo-booking-approve.en.md), [Change Review, CBA Preloading & Pull-Goods Recovery](wiki/usage-cargo-change-cba-pull.en.md), and [Agent Portal & Approval Feature Rules](wiki/usage-cargo-portal-rules.en.md).
- Architecture deep dives and core engines: [Three-Service Split & Space Sync](wiki/cargo-architecture-three-services.en.md), [12-Step Validation Engine & Live Rating](wiki/cargo-validation-and-pricing-engine.en.md), [5-Panel Approval, 120% Allocation & Change Engine](wiki/cargo-approval-allocation-and-change.en.md), [CBA Preloading, FBL/4 & Pull-Goods Revenue Rollover](wiki/cargo-cba-fbl-and-pull-goods.en.md), [Agent Portal, OpenAPI & Feature Flags](wiki/cargo-portal-openapi-and-flags.en.md), and [Capacity SSOT, Season SCR-SSIM, 5-Mode Gantt & 4-Tier Realtime Availability Views](wiki/cargo-capacity-season-scr-and-gantt.en.md).
- Platform microservice topology, database catalog, and Outbox inventory: [System Architecture](architecture.en.md).
- Gateway 32-route table and internal isolation contract: [API Contract](api-contract.en.md).
- Transactional Outbox delivery and dead-letter retry strategy: [MQ Reliability](mq-reliability.en.md).
- Upstream customer rating service: [CRM Domain Guide](crm.en.md).
