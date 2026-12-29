# 0. Air Cargo Overview: Capacity, Pricing & Space Control End-to-End Map

If you are new to air cargo, opening the console for the first time can feel like reading a foreign language: SSOT logical legs, SCR-SSIM, 80% slot execution rate, 112 AWBs, Mod-7 checks, volumetric weight, passenger belly capacity, RFS trucking flights, no-AWB blocks, 120% split thresholds, CBA FBL/4 messages, and pull-goods rollover. Yet the core business logic is straightforward: **first schedule the physical aircraft network (Capacity), then publish rates and quotas (Pricing), and finally sell, approve, load, and recover perishable cargo hold space profitably and compliantly (Space Control).**

This page first builds your essential air cargo vocabulary in plain language, then lays out the end-to-end navigation map across all three specialized domains: **Flight Capacity (`flight`, 8 views) → Products & Pricing (`pricing`, 8 views) → Space Control (`booking`, 14 admin views + standalone `/agent-portal`)**.

## 0. Before You Start: Air Cargo Basics, Industry Reality & Key Terms

### 1. Why Air Cargo Works Nothing Like Parcel Express
- **Perishable capacity**: Once today's flight to Los Angeles leaves the runway, 10 empty tons in the hold are lost forever—capacity cannot be warehoused or held for late cargo.
- **Dual weight/volume ceilings with zero safety margin**: Aircraft face strict maximum payload, cabin volume, and center-of-gravity limits; one undeclared explosive (`REX`) or overloaded pallet endangers the entire aircraft.
- **Global multi-party relay via IATA standards**: Moving one shipment from Shanghai Pudong (`PVG`) to Los Angeles (`LAX`) connects **shipper → freight forwarder / agent booking → airline pricing & space control → ground handling agent (GHA) acceptance & ULD build-up → departure loadsheet (or offload & next-day recovery) → destination customs clearance**, all coordinated through IATA 3-letter airport codes, AWB Mod-7 checks, special handling codes, and `FBL/4` messages.

### 2. Legacy Operational Pain Points & Why Omni-Stack Is Built This Way
In legacy cargo departments, teams plan aircraft rotations and belly space in spreadsheets (missing SCR slot diffs and 80% utilization warnings), wrestle with tangled pricing rules (agreements, density matrices, ULD charter rates, TACT, special cargo, surcharges, and 3-hop FX), bounce across five separate screens to approve space, struggle to cap no-AWB block overages, and lose offloaded freight revenue on next-day flights. Omni-Stack separates air cargo cleanly into three dedicated domains—**Flight Capacity (`flight`, 8 views) → Products & Pricing (`pricing`, 8 views) → Space Control (`booking`, 14 admin views + standalone `/agent-portal`)**—totaling 30 admin views plus 1 external agent portal ordered strictly along the real production lifecycle.

### 3. Plain-Language Glossary for This Section

| Industry Term | Plain-Language Meaning | Why It Matters Here |
|---|---|---|
| Gross / Volumetric / Chargeable Weight | Gross weight is scale weight; volumetric weight converts space at `1 m³ ≈ 167 kg`; chargeable weight takes the higher of the two | Light, bulky cargo fills the hold quickly; charging by volumetric weight prevents airlines from flying full holds at a loss |
| Freighter / Belly / RFS | Freighters (e.g., B77F, ~102 t) carry only cargo; passenger bellies (e.g., A359) deduct passenger & baggage weight first; RFS are bonded feeder trucks with flight numbers | Each capacity type calculates payload differently, and RFS routes (PVG→HGH/NKG) enforce mandatory consignment attachments |
| 112 AWB & Mod-7 Check | 3-digit airline prefix (`112`) + 8-digit serial where the first 7 digits modulo 7 must equal the 8th digit | Blocks typos before wrong AWB numbers reach terminals and billing, alongside agent stock-range ownership checks |
| With-AWB (B) vs No-AWB Block (A) & 120% Split | With-AWB books one shipment per AWB; No-AWB lets major agents reserve bulk space (requiring ULD count such as `2(PMC)` on approval) and split into 112 child AWBs later | Cumulative splits within 120% of approved parent weight auto-confirm `SS`; anything over 120% downgrades to `NN` for controller review—balancing speed with anti-overbooking control |
| Status Codes `NN` / `SS` / `UU` | `NN` = requested / pending approval; `SS` = confirmed space; `UU` = rejected or cancelled | Standard IATA booking status codes used across approvals, splits, and load planning |
| CBA Preloading & IATA `FBL/4` | Frozen pre-departure load plan summarizing all confirmed `SS` cargo plus the standard IATA Freight Booked List message | Stops last-minute version disputes between space controllers and terminal handlers, with idempotent message resend |
| Pull-Goods & `pullGoodsFee` | Offloading confirmed cargo during weight restrictions onto the next flight while rolling its collected revenue into the next-day workbench | Ensures next-day margin contribution includes recovered cargo revenue accurately |
| TACT Published Rates / Special-Cargo Multipliers / Surcharges & `ALL-IN` | TACT is IATA's public international tariff table; special cargo (such as `PER` perishables) applies multipliers to general rates; surcharges include fuel `MY`, security `MS`, and AWB fee `AW`; `ALL-IN` (flat all-inclusive rate) waives fuel/security and charges only the AWB fee | TACT provides an automatic fallback when no contract exists, while `ALL-IN` prevents double-charging fuel surcharges on flat-rate deals |
| Volumetric Density Matrix (`MDBL`) & ULD Pivot/Charter (`DBSY`) | `MDBL` assigns unit rates by shipment density tiers (e.g., 1:167 / 1:300); `DBSY` sets a base pivot charge per `PMC` pallet (e.g., 1600 kg) with a separate over-pivot unit rate | Enables accurate pricing for both light bulky cargo and full-pallet blocks instead of one-size-fits-all rates that lose customers or margin |
| Calculation Trace ID & 6-Tab Diagnostics Drawer | Every rating calculation generates a unique trace ID recording which agreement matched, why other candidates were rejected, how surcharges and 3-hop FX were computed, and how freight was prorated across legs | When an agent asks why a shipment cost 5180 CNY, a pricing analyst can open the diagnostics drawer and explain every line item within 10 seconds |

> Want the full door-to-door shipment story, four quick arithmetic walkthroughs, the four-generation industry evolution (from Cargo-IMP telexes to IATA ONE Record), and Omni-Stack's honest scope boundaries? Read the 3-part foundation series at the top of Air Cargo Booking Architecture: [1. Air Cargo Basics & IATA Language](cargo-fundamentals-basics.en.md) · [2. Why Booking & Approval Are Complex](cargo-fundamentals-mechanics.en.md) · [3. Air Cargo Evolution & Future Trends](cargo-fundamentals-evolution.en.md).

## 1. Entering Air Cargo from the Workspace (3 Domains · 30 Admin Views + 1 Portal)

After signing in, click My Workspace in the top bar and switch to App Catalog. Under **Air Cargo (`cargo-ops`)**, you can enter all three specialized domains:
- **[Capacity] Flight & Capacity (`flight`, 8 views)**: Capacity Overview, Airports & Routes, Aircraft Types & Cabin Doors, Seasons & SCR-SSIM, 80% Execution Rate, Loop Routes & Capacity Pools, Capacity Planning Gantt, Dynamic Schedules & Operations;
- **[Pricing] Products & Pricing (`pricing`, 8 views)**: Pricing Overview, Pricing Master Data, Templates & Agreements, Products & Tiered Tariffs, TACT Special Cargo & Surcharges, Rate Workbench & Traces, Agreement Quotas, 112 AWB Stock & Costs;
- **[Space Control] Space & Booking (`booking`, 14 admin views + `/agent-portal`)**:
  - Pre-Sales & Approval (6 views): Booking Overview, Space Preset & Rebuild, Realtime Routing Availability, Reservations, Approve Workbench, No-AWB Allocation;
  - Changes & Fulfillment (6 views): Change Review, CBA Load Plans, Pull-Goods Stock & Recovery, Oversize Cargo, Charter Truck Dispatch, ULD Transfer Booking;
  - Governance & Portal (2 views + 1 portal): Marketing & Route Authorization, Rules & Feature Flags, Standalone Agent Portal (`/agent-portal`).

![Air Cargo business domain in the Workspace App Catalog unifying Flight & Capacity, Products & Pricing, and Space & Booking](../images/en-US/cargo-workspace-catalog.png)

## 2. Role & Responsibility Matrix

| Role | Domain | Core Daily Responsibilities | Recommended Guide |
|---|---|---|---|
| Capacity Planner / Slot Coordinator | Capacity (`flight`) | Maintain airports/RFS/MCT, aircraft cargo doors, IATA seasons & SCR-SSIM, 80% slot rate, loop routes & daily pools, 5-mode Gantt publish & 14-day schedules | [1. Capacity — Airports, Season SCR-SSIM, Gantt Planning & 14-Day Schedules](usage-cargo-flight-capacity.en.md) |
| Pricing Admin | Pricing (`pricing`) | Maintain 6-tab master data & 3-hop FX, templates & agreement approvals, TACT/special cargo/surcharges/guides, rating v2 diagnostics, 5-tab quotas & 112 stock | [2. Pricing — Master Data, Agreements, TACT Surcharges, Rating & Quotas](usage-cargo-capacity-pricing.en.md) |
| Space Controller (`CARGO_CONTROLLER`) | Space (`booking`) | Maintain space pools, monitor 4-tier realtime availability, process bookings, approve `SS/UU` & transfers on the 5-panel board, control 120% split allocations | [3. Space · Approval — Space Pools, Realtime Availability, Booking & 120% Split](usage-cargo-booking-approve.en.md) |
| Load Planning & Terminal Operator | Space (`booking`) | Review 4-strategy changes, publish full-modal CBA & `FBL/4`, manage cross-board pull-goods, oversize cargo door checks, charter trucks & ULD transfers | [4. Space · Fulfillment — Changes, CBA Preloading, Pull-Goods, Oversize & Trucks](usage-cargo-change-cba-pull.en.md) |
| Space Control Lead / Cargo Agent (`CARGO_AGENT`) | Space (`booking`) | Configure marketing route authorization, embargo/auto-confirm rules & 6 feature flags; agents self-serve via `/agent-portal` | [5. Space · Governance — Marketing Route Auth, Rules, Flags & Agent Portal](usage-cargo-portal-rules.en.md) |

## 3. End-to-End Closed Loop: Capacity → Pricing → Space Control

```mermaid
flowchart LR
    F["Phase A [Capacity] omni-flight<br/>Airports/Doors -> Season SCR & 80% Rate<br/>-> Loop Pools -> 5-Mode Gantt Publish -> 14-Day Legs"] --> P["Phase B [Pricing] omni-pricing<br/>Master Data/3-Hop FX -> Templates & Agreements<br/>-> TACT/Surcharges -> Rating v2 & 112 Stock"]
    P --> B1["Phase C1 [Space · Approval] omni-booking<br/>Pools + Realtime Views -> 12-Step Booking<br/>-> 5-Panel Approve & Live-SQL 120% Split"]
    B1 --> B2["Phase C2 [Space · Fulfillment] omni-booking<br/>4-Strategy Changes -> Full-Modal CBA & FBL/4<br/>-> Pull-Goods Rollover / Oversize / Charter Trucks"]
    B2 --> B3["Phase C3 [Space · Governance]<br/>Marketing Route Auth & 6 Flags<br/>Standalone Agent Portal /agent-portal"]
```

## 4. Map of the 5 End-to-End Domain Visual Guides (In Operational Order)

To make Capacity, Pricing, and Space Control boundaries unmistakable, all 30 admin views plus `/agent-portal` are organized into **5 sequential hands-on guides**:

| Step | Domain | Guide Title | Covered Views (30 Admin + 1 Portal) |
|---|---|---|---|
| **1** | **Capacity** | [1. Capacity — Airports, Season SCR-SSIM, Gantt Planning & 14-Day Schedules](usage-cargo-flight-capacity.en.md) | All **8 `flight` views**: Overview, Airports/RFS/MCT, Aircraft Doors, Seasons & SCR-SSIM, 80% Execution Rate, Loop Routes & Pools, 5-Mode Gantt & ZIP, 14-Day Schedules |
| **2** | **Pricing** | [2. Pricing — Master Data, Agreements, TACT Surcharges, Rating & Quotas](usage-cargo-capacity-pricing.en.md) | All **8 `pricing` views**: Overview, 6-Tab Master Data, Templates & Agreement Diff/Excel, Products & Tiered Tariffs, TACT/Special/Surcharges/Guides, Rating v2 & 6-Tab Diagnostics, 5-Tab Quotas, 112 Stock & Costs |
| **3** | **Space · Approval** | [3. Space · Approval — Space Pools, Realtime Availability, Booking & 120% Split](usage-cargo-booking-approve.en.md) | **6 `booking` views**: Overview, Space Preset, Realtime Routing Availability, Reservations & 12-Step Validation, 5-Panel Approve (4-Dim Ratios / 10k-CNY Margin / CSV), 120% No-AWB Split |
| **4** | **Space · Fulfillment** | [4. Space · Fulfillment — Changes, CBA Preloading, Pull-Goods, Oversize & Trucks](usage-cargo-change-cba-pull.en.md) | **6 `booking` views**: 4-Strategy Changes, Full-Modal CBA & FBL/4 (PDF/CSV), Cross-Board Pull-Goods & `BULK`-Last, Oversize Cargo Door Checks (PDF), Charter Trucks, ULD Transfer |
| **5** | **Space · Governance** | [5. Space · Governance — Marketing Route Auth, Rules, Flags & Agent Portal](usage-cargo-portal-rules.en.md) | **2 `booking` views + Portal**: Marketing & Route Authorization, Rules & 6 Compatibility Flags, Standalone Agent Portal `/agent-portal` |

## 5. Quick Reference: Verified End-to-End Business Records

The 4 chapter guides follow one consistent set of live records verified in the local Docker omni-stack environment so you can trace every order across screens:

- AWB Reservation: RES-873AA5FA-1 (AWB 112-10254462, PVG → LAX, CK221, 150.000 kg, matched TF-PVG-LAX-Q45 at 36.0000 CNY/kg, total freight 5400.0000 CNY);
- No-AWB Parent & 120% Split Allocation: Parent RES-2451E988-2 (50 pcs / 500.000 kg, approved SS with 2(PMC), 14250.0000 CNY) split into child SUB-4CFA4851-C (`550.000 kg <= 600.000 kg`, auto SS) and overflow child SUB-A3EC2492-D (cumulative `750.000 kg > 600.000 kg`, downgraded to NN);
- Mixed-Change Auto-Split: CHG-8CB882C6-5 (piece adjustment auto-approved to AGREED) and CHG-7C1D393D-0 (remark edit routed to APPLYING);
- CBA Preloading & Pull-Goods Recovery: CK221 / 2026-12-27 published v1 (112 pcs / 1350.000 kg, load factor 1.32%, generated FBL/4); pull-goods record PULL-D153572F rebooked 112-10254462 onto CK221 / 2026-12-28, accurately rolling 5400.0000 CNY into next-day board pullGoodsFee.

## Under the Hood

- Want to dive into the three-service split, Capacity SSOT & 5-mode Gantt planning, 4-tier realtime availability views, 12-step validation & rating v2, 120% split & 4-strategy changes? Read [Air Cargo Architecture & Engine Series (WIKI-17)](cargo-architecture-three-services.en.md) and [9. Capacity SSOT, Season SCR-SSIM, 5-Mode Gantt & 4-Tier Realtime Availability Views](cargo-capacity-season-scr-and-gantt.en.md).
- Need a quick reference for all 144 business tables + 5 realtime views, 114 permission codes, Gateway routes, and Outbox topics? See [Air Cargo Booking Domain Engineering Facts](../cargo-booking.en.md).
- First hands-on step (Capacity domain): continue to [1. Capacity — Airports, Season SCR-SSIM, Gantt Planning & 14-Day Schedules](usage-cargo-flight-capacity.en.md).

<details>
<summary>Verification Environment & Screenshot Provenance</summary>

- All 28 scenarios in this tutorial series (112 light-theme 1440×900 screenshots across 4 locales) were captured against the live local Docker omni-stack environment. The sanitized provenance receipt is stored at docs/reference/evidence/cargo-wiki-2026.json.

</details>
