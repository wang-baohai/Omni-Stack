# 1. [Capacity] Airports, Season SCR-SSIM, Gantt Planning & 14-Day Schedules

Before tariffs go live or agents submit bookings, the airline capacity planning team must build the physical network foundation: configure airports, cut-offs, and transit rules → define aircraft cargo-door physical limits → generate IATA seasons and coordinate SCR-SSIM slots → monitor 80% slot execution rates → build closed-loop routes and seasonal/daily pools → schedule and publish flights in the 5-mode Gantt planner → operate rolling 14-day dynamic schedules and payloads. This guide walks through all **8 pages of Flight Capacity (`flight`)** in exact operational order.

## Roles and Entry Point

- Target roles: Capacity Planner, Route Administrator, Slot Coordinator, Space Controller (`CARGO_CONTROLLER`), Super Admin.
- Entry point: My Workspace → App Catalog → Air Cargo → Flight Capacity.

```mermaid
flowchart LR
    BASE["1. Airports & Aircraft Doors<br/>9 Airports / RFS / MCT / Door Limits"] --> SCR["2. Seasons & SCR-SSIM<br/>Summer/Winter · SAL/SRD/HDB/SHL<br/>3-Scope 80% Execution Rate"]
    SCR --> POOL["3. Loop Routes & Pools<br/>2-6 Leg Loops · Season Pool Split<br/>Expand Daily Pool"]
    POOL --> GANTT["4. 5-Mode Gantt & Publish<br/>3h Turnaround · Maint Windows<br/>Publish ID >=200000000 · 3-File ZIP"]
    GANTT --> DYN["5. 14-Day Dynamic Schedules<br/>2-Table SSOT Logical Legs<br/>8-State Merge · Async Space Init"]
```

---

## 1. Flight Overview (`/flight/overview`)

- Where to open: App Catalog → Air Cargo → Flight Capacity → Flight Overview.
- What you see: A single cockpit summarizing airport network coverage, aircraft door baselines, season slot posture, capacity planning snapshots, and rolling 14-day dynamic legs with direct navigation cards.

![Flight Capacity Overview showing airport network and dynamic schedule entry points](../images/en-US/flight-overview.png)

---

## 2. Airports, RFS Truck Routes & Transit MCT (`/flight/airport-route`)

- Where to open: Sidebar → Airports & Route Config.
- Three tabs:
  1. **Airports**: Pre-seeded with 9 core stations (`PVG`, `SHA`, `PEK`, `CAN`, `HGH`, `NKG`, `LAX`, `FRA`, `NRT`), managing domestic/international flags (`D/I`), station timezones, origin/transit/international cut-off hours (e.g., `PVG` 120h / 168h / 336h), and station curfew/operating windows;
  2. **RFS Truck Routes**: Pre-seeded with `PVG → HGH` (3h) and `PVG → NKG` (4h), both requiring mandatory booking-letter attachments downstream;
  3. **Transit Connect Rules**: Pre-seeded with 4 `PVG` minimum connection time (MCT) rules (`D→I` 180 min, `I→D` 180 min, `D→D` 120 min, `I→I` 150 min).
- How to operate: Users with `flight:airport:write` can click New to add stations; the backend enforces tenant-wide uniqueness of 3-letter IATA airport codes.

![Airports & Route Config managing airports, RFS truck routes, and transit MCT rules across three tabs](../images/en-US/flight-airport-route.png)

---

## 3. Aircraft Types & Cargo Door Limits (`/flight/actype`)

- Where to open: Sidebar → Aircraft Types & Cabin Doors.
- Why it matters first: Freighters and passenger bellies have strict cargo-door width/height and floor-load limits in addition to total weight/volume caps.
- How to operate:
  1. Maintain aircraft type master records (`B77F`, `A359`, `B789`), pax/freighter flags, max payload weight/volume, and range parameters;
  2. Open the child Cabins & Doors panel to configure at least one door per cargo compartment (max width cm, max height cm, floor load kg/m²)—the system blocks zero-door compartments;
  3. **Cross-service guardrail**: Downstream Oversize Cargo booking automatically fetches the target aircraft's max cabin door dimensions and flags any out-of-gauge dimension immediately.

---

## 4. IATA Seasons & SCR-SSIM Dual-Track (`/flight/season-scr`)

- Where to open: Sidebar → Seasons & SCR-SSIM.
- What it solves: Coordinates Summer (`S`, last Sunday of March to last Saturday of October) and Winter (`W`) IATA schedules with airport slot coordinators while separating live edits from frozen snapshots.
- Step-by-step workflow:
  1. **Generate or switch season**: Seasons roll forward automatically via scheduled job or can be created manually at the top bar;
  2. **Parse & import SCR/SSIM**: Paste coordinator `SAL` or `SHL` messages to parse 7-digit frequency masks, `overDay` flags, and `C+R` change pairs automatically;
  3. **Working vs. frozen dual-track**: Edit safely in working rows (`is_version = N`), then freeze immutable version snapshots (`is_version = Y`);
  4. **Red-highlight diff & 4-stage flow**: Run `SAL vs SHL` comparison to highlight schedule/aircraft mismatches and progress through `SAL → SRD → HDB (>=80%) → SHL / KPL`.

---

## 5. 80% Slot Execution Rate & HDB Generation (`/flight/execution-rate`)

- Where to open: Sidebar → 80% Execution Rate.
- Core rule (IATA 80/20): Falling below 80% utilization forfeits historic slot rights for the next equivalent season.
- How to operate:
  1. Select season and scope—tracks **Domestic (`DOMESTIC`)**, **International (`INTERNATIONAL`)**, and **Traffic-Right (`TRAFFIC_RIGHT`)** rates by day of week;
  2. Any slot below 80% is highlighted as `WARN` or `FAIL`;
  3. Click Auto-Generate HDB to compile qualifying historic baseline lists for end-of-season filing.

---

## 6. Closed-Loop Routes & Seasonal/Daily Capacity Pools (`/flight/pool-plan`)

- Where to open: Sidebar → Loop Routes & Capacity Pools.
- Why closed loops are required: Every freighter rotation must return to its origin base without breaking tail continuity.
- Three-step flow:
  1. **Loop Route Library**: Define 2–6 leg rotations (e.g., `PVG → LAX → PVG` or `PVG → ANC → LAX → PVG`); non-closed chains are rejected on save;
  2. **Seasonal Pool Plans**: Bind loop routes to date ranges, weekly frequencies, and revenue estimates, with date-range splitting support;
  3. **Expand Daily Pools**: Click Expand Daily Pool to materialize day-by-day flight pools feeding the Gantt engine.

---

## 7. 5-Mode Gantt Capacity Planning, Publish & 3-File ZIP Export (`/flight/capacity-plan`)

- Where to open: Sidebar → Capacity Planning Gantt.
- Five planning modes:
  - **`BASIC_GREEDY`**: Fast greedy fleet fill;
  - **`YEAR_TARGET`**: Prioritizes routes toward annual revenue targets;
  - **`ROUTE_PRIORITY`**: Strictly respects route priority tiers;
  - **`WEEKLY_PREDICT`**: Supports 5-minute sliding windows and virtual-aircraft gap filling to expose fleet shortages;
  - **`MONTHLY_ROLLING`**: Medium-term monthly rolling capacity balance.
- Guardrails and publishing:
  1. Configure fleet tails and **maintenance blackouts**, select a mode, and run planning; the engine enforces **3-hour minimum turnaround, station continuity, maintenance windows, and airport curfews**;
  2. **Virtual-aircraft draft guard**: Any virtual aircraft inserted under `WEEKLY_PREDICT` must be replaced with a real tail number before formal draft saving is allowed;
  3. **Publish & 3-file ZIP export**: Publishing assigns persistent publish IDs (`>= 200000000`), computes `TIME / RECOVER / CANCEL` diffs against the previous version, notifies downstream booking, and lets you export a **3-file ZIP schedule package** (BJ timetable, UTC timetable, and tail-routing sheet).

---

## 8. 14-Day Dynamic Schedules & Payloads (`/flight/schedule`)

- Where to open: Sidebar → Dynamic Schedules & Payloads.
- What you see: Backed by the two-table SSOT model (master flight + combinatorial logical legs for multi-stop flights) displaying BJ, UTC, and DST-aware local station times alongside rolling 14-day legs and payloads (e.g., `B77F` 102000.000 kg / 612.000 m³; passenger belly `A359` deducting 280 passengers and baggage).
- Common actions:
  - **Generate 14-day schedule**: Idempotently populates upcoming legs and asynchronously initializes downstream booking flight space pools and policy switches;
  - **Swap aircraft, toggle status & manual lock**: Adjust payloads on ad-hoc swaps, switch Normal/Delayed/Cancelled states, and lock manually curated fields against lower-priority upstream messages;
  - **Failure recovery**: If booking reports "target flight leg not found", search by carrier, flight number, and date here and verify the leg is in `NORMAL` status.

![Dynamic Schedules & Payloads view supporting 14-day 126-leg filtering, one-click generation, and aircraft swaps](../images/en-US/flight-schedule.png)

## Architecture & Next Step

- Architecture deep dives: [5. Three-Service Split, 144-Table Boundaries & Schedule-to-Space Sync](cargo-architecture-three-services.en.md) · [9. Capacity SSOT, Season SCR-SSIM, 5-Mode Gantt & 4-Tier Realtime Availability Views](cargo-capacity-season-scr-and-gantt.en.md).
- Next step (Pricing domain): Continue to [2. Pricing — Master Data, Agreements, TACT Surcharges, Rating & Quotas](usage-cargo-capacity-pricing.en.md).
