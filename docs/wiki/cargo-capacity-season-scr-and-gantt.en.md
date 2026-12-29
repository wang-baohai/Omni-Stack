# 9. Capacity SSOT, Season SCR-SSIM, 5-Mode Gantt Planning & 4-Layer Realtime Availability Views

> Continuing from [5. Three-Service Split, Table Boundaries & Schedule-to-Space Sync](cargo-architecture-three-services.en.md), this chapter breaks down the engineering implementation of `omni-flight` (41 `flt_*` business tables) and `omni-booking` (51 `bkg_*` business tables + 5 MySQL 8 realtime availability views) across full-lifecycle capacity planning, international slot coordination, and fine-grained space control.

## 1. omni-flight Capacity Foundation (SSOT Two-Table Model & 8-State Merge)

Storing flight headers and logical segments in a single flat table breaks down on multi-stop flights (e.g., `PVG → ANC → LAX`): it cannot independently manage $C_n^2$ sellable legs (`PVG→ANC`, `ANC→LAX`, `PVG→LAX`), nor prevent lower-priority feeds from overwriting higher-priority operational states when SSIM, MVT, manual edits, and Gantt publications arrive concurrently.

In `flight/0003`, Omni-Stack adopts a **two-table SSOT (Single Source of Truth) model**:

- **`flt_dynamic_flight`** (master flight): stores carrier, flight number, flight date, aircraft type/tail, physical station chain, and master status;
- **`flt_dynamic_leg`** (logical sellable legs): expands physical stops into $C_n^2$ logical legs and maintains unified Beijing Time (BJ), UTC, and Local Time (LC, including DST conversion via `FlightTimeZoneService`);
- **8-State Priority Merge & Manual Lock**: `FlightIngestService` merges multi-source updates strictly by operational priority (`ACTUAL > CANCEL > DELAYED > ... > SCHEDULED`), protecting manually locked fields (`manual_lock = 1`) from lower-priority overwrites. Structural changes publish `flight.dynamic.changed.v1` with explicit `changeCodes` via the `sys_mq_message` transactional outbox;
- **Data-Driven Schedule Generation**: `FlightScheduleService` replaces hardcoded templates by idempotently materializing dynamic legs and initial payloads from `flt_schedule`, alongside code-share management (`flt_code_share`) and O&D single-route graphs (`flt_single_route`, refreshed daily by `flightSingleRouteRefreshHandler`).

## 2. Aircraft Cabin Door Constraints, Dual-Track SCR-SSIM & 80% Slot Rule

### 2.1 Aircraft Cabin Door Physical Constraints & Cross-Service Enforcement

Migration `flight/0004` introduces `flt_actype`, `flt_actype_cabin`, `flt_actype_cabin_door`, and `flt_airport_work_config`:

- Every cargo cabin requires at least one door definition (width/height in cm, floor load limit in kg/m²);
- The internal contract `GET /api/internal/flight/actypes/{actypeCode}/constraints` feeds `omni-booking`'s Oversize Cargo module (`ExceedGoodsService`), automatically verifying cargo dimensions against target aircraft cabin doors and flagging `doorCheckPassed = false` with explicit limit warnings when exceeded.

### 2.2 IATA Seasons & Dual-Track SCR-SSIM Coordination

- **Automated Season Calendar**: `flightSeasonGenerateHandler` computes IATA Summer (`S`, last Sunday of March to last Saturday of October) and Winter (`W`) seasons automatically;
- **Dual-Track SCR-SSIM Processing**: `SsimScrParser` and `SsimScrGenerator` support 7-digit days-of-operation masks, `overDay` offsets, and `C+R` change pairs. Table `flt_season_airport_scr` separates editable working rows (`is_version = 'N'`) from immutable version snapshots (`is_version = 'Y'`), supports `SAL vs SHL` red-highlight diffing, and tracks the 4-stage lifecycle (`SAL → SRD → HDB (>=80%) → SHL / KPL`);
- **Three-Mode 80% Slot Execution Rate**: `FlightExecutionRateService` evaluates weekday compliance across `DOMESTIC`, `INTERNATIONAL`, and `TRAFFIC_RIGHT` modes, raising `WARN/FAIL` alerts below 80% while `flightSeasonHbdAutoGenerateHandler` prepares HDB submissions.

## 3. Loop Routes, Seasonal Pools & 5-Mode Weekly/Monthly Gantt Engine

```mermaid
flowchart LR
    LOOP["Loop Routes<br/>flt_loop_route (2-6 leg closed loop)"] --> POOL["Seasonal Capacity Pool<br/>flt_season_pool_plan"]
    POOL --> DAILY["Daily Pool Expansion<br/>flt_season_pool"]
    AC["Fleet & Maintenance Windows<br/>flt_capacity_aircraft / maintenance"] --> ENGINE["5-Mode Gantt Engine<br/>CapacityPlanningEngine"]
    DAILY --> ENGINE
    ENGINE --> DRAFT["Draft Guard<br/>No Virtual Aircraft + 3h Turn + Station Continuity"]
    DRAFT --> PUB["Publish to Dynamics & 3-File ZIP<br/>AUTO_INCREMENT>=200000000 + Outbox"]
```

Migrations `flight/0005` and `flight/0006` establish the end-to-end capacity planning pipeline:

1. **Closed-Loop Routes & Daily Pool Expansion**: `FlightPoolPlanService` validates 2–6 leg closed loops, supports date/weekday splitting of seasonal pool plans, and expands daily flight pools;
2. **5-Mode Auto-Scheduling Engine**: `CapacityPlanningEngine` enforces 3-hour minimum turnaround, station continuity, maintenance blackouts, and airport curfews via `AircraftSlotConstraintChecker`, supporting five modes:
   - `BASIC_GREEDY` (baseline greedy assignment)
   - `YEAR_TARGET` (annual revenue target driven)
   - `ROUTE_PRIORITY` (route priority driven)
   - `WEEKLY_PREDICT` (rolling weekly forecast with 5-minute sliding windows and automatic virtual aircraft allocation; `savePlanDraft` strictly blocks persisting virtual aircraft as an official plan before real tail assignment)
   - `MONTHLY_ROLLING` (monthly rolling capacity plan)
3. **Publishing & 3-File ZIP Export**: `publishPlan` allocates persistent external IDs starting at `200000000`, diffs `TIME/RECOVER/CANCEL` deltas against the prior release, emits `flight.capacity.published.v1` via Outbox, and exports a **3-file ZIP package** (BJ timetable, UTC timetable, and aircraft rotation sheet).

## 4. omni-booking 4-Layer Realtime Availability Views & Space Control Enhancements

### 4.1 MySQL 8 Four-Layer Realtime Availability Views (No Double-Count + Zero-Division Guard)

Migrations `booking/0007` and `booking/0010` create five layered MySQL 8 views (all exposing `tenant_id` for explicit tenant filtering in `RoutingAvailabilityViewMapper`):

| View | Aggregation Scope & Core Formula |
|---|---|
| `v_child_ss_booked` | Aggregates confirmed child `SS` segments (`SUM(cfm_weight)`, `SUM(cfm_volume)`) by `(tenant_id, parent_segment_id)` |
| `v_flight_booked` | Selects top-level active segments (`parent_res_id IS NULL AND parent_segment_id IS NULL`), left-joins `v_child_ss_booked`, and applies `GREATEST(parentCfm, SUM(childSS))` so 120% split allocations are never double-counted or under-counted |
| `v_sp_booked` | Applies the identical `GREATEST(parentCfm, SUM(childSS))` deduplication per flight and `sales_policy_code` |
| `v_sp_quota` | Joins `bkg_flight_quota` with `bkg_flight_sp_sale`, computing `GREATEST(booking_effective, sale_start_time)` as effective sale start |
| `v_routing_availability` | Outputs max payload, booked load, remaining space, and utilization via `ROUND(req_weight / NULLIF(flight_total_weight, 0), 4)` (`NULLIF` guards against zero-payload division errors) |

### 4.2 15 Rule/Marketing Tables, 15 Validation Refinements & Downstream Execution

- **Marketing Scope & Master Rules (15 tables)**: `bkg_marketing_dept`, `bkg_marketing_office`, `bkg_data_permission`, `bkg_user_setting`, `bkg_air_route_control`, `bkg_charter_company`, `bkg_spl_group`, `bkg_embargo_airport`, `bkg_license_agreement`, and `bkg_participant_vip` power real marketing-domain route authorization, SPL group expansion, two-layer embargoes (airport → rule), BUP license checks, and agent VIP authorization;
- **15 Validation Refinements & Standalone Rating/Pricing**: `CapacitySumHandler` validates `SUM <= reservation` grouped by `(dep, arr)`; `FlightDepartureGuard` enforces fail-closed departure checks and calendar-day edit windows; `BookingMarketRatingService` caches ratings per departure station within a request and explicitly clears stale ratings on updates when unmatched;
- **5-Panel Approval & Live-SQL 120% Allocation**: `GET /api/booking/approve/five-panel` returns 4-dimension volume/weight ratios (payload/SS/NN/remaining) and 4-metric 10k-CNY revenue/variable-cost/pull-fee/margin contribution figures plus ULD diff CSV export; `BookingAllocateTxService` computes 120% caps via live SQL and inherits estimated pull weight/fee;
- **Four-Strategy Change Guard**: `FlightEditChangeStrategy` updates only `req*` quantities and flips `autoConfirm` to `M`—never overwriting confirmed `cfm*` quantities—while atomically updating header remarks/SPL codes inside the same transaction so failures roll back cleanly;
- **Full-Modal CBA, Cross-Board Pull-Goods, Oversize Cargo & Charter Trucks**: CBA allows no-AWB placeholders into the load pool only when carrying `PER/XPS/MLS` while `FblMessageSimulator` skips no-AWB items in FBL/4 messages, recording `bkg_cba_flight_operation` (`PUB/PRT/SAV/SOR`), dual-level `bkg_cba_flight_remark_log`, and PDF/CSV exports; Pull-Goods enforces cross-board non-`BULK` target-flight consistency and `BULK`-last ULD grouping; Oversize Cargo integrates live `omni-flight` door specs + PDF sheets, alongside multi-vehicle Charter Truck dispatch.

## Further Reading

- Previous: [8. Agent Portal, OpenAPI & Feature Flags](cargo-portal-openapi-and-flags.en.md)
- Overview: [5. Three-Service Split, Table Boundaries & Schedule-to-Space Sync](cargo-architecture-three-services.en.md)
- Authoritative Contract: [Air Cargo Booking Engineering Facts](../cargo-booking.en.md)
