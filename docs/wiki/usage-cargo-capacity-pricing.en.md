# 2. [Pricing] Master Data, Agreements, TACT Surcharges, Rating & Quotas

Once flight capacity is ready from [1. Capacity — Airports, Season SCR-SSIM, Gantt Planning & 14-Day Schedules](usage-cargo-flight-capacity.en.md), this chapter focuses exclusively on **all 8 pages of Products & Pricing (`pricing`)** in real pricing setup order: master data & 3-hop FX, templates & agreement approvals, tiered tariffs, TACT/special cargo/surcharges/guides, Rating Engine v2 diagnostics & self-healing, 5-tab quota panorama, and 112 AWB stock & variable costs.

## Target Roles & Entry Points

- Target Roles: Pricing Admin, Revenue Management Specialist, Space Controller (`CARGO_CONTROLLER`), Super Admin.
- Workspace Entry: My Workspace → App Catalog → Air Cargo → Products & Pricing.

```mermaid
flowchart LR
    MD["1. Pricing Master Data<br/>Polymorphic Groups / ULD Base Wt / 3-Hop FX"] --> AGM["2. Templates & Agreement Approval<br/>WEIGHTLEVEL / MDBL / DBSY + Diff"]
    AGM --> TARIFF["3. Products, Policies & Tariffs<br/>STD_112 / CONTRACT / Rate Sandbox"]
    TARIFF --> TACT["4. TACT Special Cargo & Surcharges<br/>Period Published / Fuel & Security / Guide"]
    TACT --> CALC["5. Rate Workbench v2<br/>6-Tab Diagnostics / Face Switch / Self-Heal"]
    CALC --> QUOTA["6. Quota Panorama & 112 Stock<br/>3-View Metrics / 3 Pools / Penalty / Mod-7"]
```

---

## 1. Products & Pricing (`pricing` 8-View Flow)

### 2.1 Pricing Overview

- Where to enter: App Catalog → Air Cargo → Products & Pricing → Pricing Overview.
- What you see: Aggregates quick links for product policies, tiered tariffs, agreement quotas, and 112 AWB stock ranges so pricing specialists can inspect active baselines at a glance.

![Products & Pricing Overview aggregating shortcuts for tariff policies, agreement quotas, and AWB stock ranges](../images/en-US/pricing-overview.png)

### 2.2 Products, Sales Policies & Tiered Tariffs (with Rate Sandbox)

- Where to enter: Left menu Products & Tiered Tariffs.
- What the three tabs manage:
  1. Tiered Tariffs: Displays 8 active tariffs (currency CNY, valid 2026-01-01 ~ 2030-12-31). Taking PVG → LAX under STD_112 as an example, chargeable weight breaks into four tiers: 0~44.999 kg at 45.0000 CNY/kg (minimum charge 380.0000), 45~299.999 kg at 36.0000, 300~999.999 kg at 28.5000, and `>=1000 kg` at 24.0000; agent AGT001's CONTRACT block-space tariff goes as low as 22.5000 CNY/kg;
  2. Sales Policies: Maintains 5 policies—STD_112 (112 General AWB), CONTRACT (112 Contract Block Space), PM (Mail), SPA_STD (SPA Interline), and ULD_XFER (ULD Transfer);
  3. Cargo Products: Maintains GEN (General Cargo), EXPRESS (MU Express), and FRESH (Cold Chain) together with their allowed special handling codes and commodity restrictions.
- Live Rate Sandbox: Click Rate Sandbox in the top right, enter origin, destination, sales policy (such as STD_112), flight date, gross weight, and volume to immediately preview matched chargeable weight, unit rate, and total freight—preventing quoting disputes before formal submission.

![Products, Sales Policies & Tiered Tariffs with three management tabs and a top-right live Rate Sandbox](../images/en-US/pricing-tariff.png)

![Rate Sandbox drawer calculating tiered freight live after entering origin, destination, STD_112 policy, and shipment dimensions](../images/en-US/cargo-tariff-calculate-detail.png)

### 2.3 Pricing Master Data (6-Tab Master Data & 30-Day 3-Hop FX)

- Where to enter: Left menu Pricing Master Data.
- Why this page exists: In a real international airline, entering dozens of agents and hundreds of airports by hand on every contract turns a single price update into editing dozens of tables, and settlement currencies frequently lack direct FX pairs (such as quoting in USD and settling in EUR).
- What the six tabs manage:
  1. **Polymorphic Groups**: Bundle core agents, EU/US hub airports, or temperature-controlled special cargo into Include Groups or Exclude Groups (such as a remote restricted-airport exclude group). Agreements reference group codes directly, and member updates refresh network-wide caches immediately;
  2. **Weight Levels & Density Ratios**: Pre-seeded with international standard weight breaks (45 / 100 / 300 / 500 / 1000 kg) and volumetric density tiers for bulky cargo (1:167 / 1:300 / 1:500);
  3. **ULD Base Weights & Change History**: Maintains baseline chargeable pivot weights for ULDs such as `PMC`, `AKE`, and `PAG`, automatically logging an audit record on every revision;
  4. **Route Minimum Weight & Agent Minimum Charge**: Enforces floor charge thresholds for small shipments and remote routes;
  5. **Regional Billing Precision**: Defines decimal places and rounding rules by region and currency (e.g., 2 decimal places for CNY in China, whole integers for JPY);
  6. **3-Hop FX & Serial Config**: Supports **30-day latest effective-date lookback** and **Direct → Inverse → CNY-Bridge** 3-hop conversion (verified: `1000 USD` automatically bridges through CNY to `923.5700 EUR`), and centralizes serial-number prefixes for agreements and adjustment orders.

![Pricing Master Data 6-tab workbench governing polymorphic groups, weight/density tiers, ULD base weights, regional precision, and 3-hop FX](../images/en-US/pricing-master-data.png)

### 2.4 Templates & Agreement Tariffs (3-Step Wizard, Exact Green/Red Diff, Approval Publish & Excel Import)

- Where to enter: Left menu Templates & Agreements.
- How complex agreements are governed cleanly:
  1. **Level-2 Template-Driven**: Choose a level-2 pricing template first (weight tiers `WEIGHTLEVEL`, volumetric density matrix `MDBL`, ULD pivot/charter `DBSY`, full-ULD accumulation `ZBLJ`, etc.) and the UI expands the matching strategy table automatically. Checking `ALL-IN` (flat all-inclusive rate) locks surcharge options so only the AWB issuance fee `AW` can be charged, preventing accidental fuel and security surcharge add-ons;
  2. **Overlap Detection & Exact Green/Red Diff**: Clone a published agreement into a new draft version (verified: cloning `AGM202612260011` v1 to generate `AGM202612260002` v2 reduces the `+100` tier unit rate from `24.50` to `23.80 CNY/kg`). Click Version Diff on the row to inspect zero-precision-loss green-addition / red-reduction deltas (`-0.70 / -2.86%`) in the right drawer. Before submission, the system checks same-dimension date-window overlaps and suggests truncation dates for legacy agreements;
  3. **Approval Publish & Dual-Track Delete**: Submitted drafts enter workflow approval and atomically publish into the rating read model with status `PUBLISHED` once approved. Unsubmitted drafts can be deleted directly, while published agreements must go through an audited Approval Delete workflow;
  4. **Two-Phase Excel Pre-Check Import**: Click Excel Batch Import in the top right, download the standard `.xlsx` template, upload for row-by-row validation (downloadable red-highlighted error reports pinpoint rows to fix), and commit idempotently via the pre-check token once clean.

![Templates & Agreement Tariffs ledger managing published WEIGHTLEVEL, v2 repricing draft, MDBL volumetric density matrix, and DBSY ALL-IN ULD agreements on one screen](../images/en-US/pricing-agreement-list.png)

![Exact agreement version Diff drawer comparing v1 vs v2 tier by tier at regional precision (+100 tier 24.50 → 23.80, delta -0.70 / -2.86%)](../images/en-US/pricing-agreement-diff.png)

### 2.5 TACT Published Rates, Special Cargo Multipliers, Surcharges, Single-AWB Adjustments & Guide Rates

- Where to enter: Left menu TACT Special Cargo & Surcharges.
- What the six tabs manage:
  1. **TACT Published Rates**: Maintains international published tariff tables organized by effective period (such as `202612` / `202701`) with two-phase `.xlsx` batch import; automatically serves as the weight-break-optimized fallback whenever no contract agreement applies;
  2. **Special Cargo N/M Multipliers**: Maintains special-cargo rate multipliers and minimum charge floors for codes like `PER` (perishables 1.5x), `AVI` (live animals), and `VAL` (valuables);
  3. **Surcharges & Service Fees**: Maintains fuel surcharge `MY` (3.20 CNY/kg), security surcharge `MS` (0.80 CNY/kg), AWB fee `AW` (50.00 CNY/AWB), `CG`, `SC`, and others, supporting calculation by chargeable weight, gross weight, AWB, or piece with min/max bounds;
  4. **Pre-/Post-Billing AWB Adjustments & Additional Fees**: Records pre-billing special rate approvals `ZQ` for large or exceptional AWBs (e.g., `112-77000000` approved at `18.50 CNY/kg`) and per-AWB additional fees (e.g., cold-chain temperature control fee `XH 180.00 CNY`), short-circuiting ahead of standard agreements during rating;
  5. **Guide Rates & Rolling Generation**: Generates next-period market guide rates in one click from historical tariff percentiles while automatically closing the previous period's end date;
  6. **4 Rating Rule Categories**: Visually configures matching priorities across agreements/TACT/guide rates, fallback rules, TACT surcharge exclusions (e.g., excluding `SC`), and linkage rules.

![TACT Special Cargo & Surcharges 6-tab workbench managing period TACT rates, special cargo multipliers, surcharge standards, single-AWB adjustments, guide rates, and rating rules](../images/en-US/pricing-special-tariff.png)

### 2.6 Rate Workbench v2, Domestic Face-Charge Switch & 6-Tab Diagnostics Drawer

- Where to enter: Left menu Rate Workbench & Traces.
- Three high-frequency daily capabilities:
  1. **Enhanced Rate Sandbox v2 & Dynamic Domestic Face-Charge Switch**: Enter an AWB number, origin/destination, 6-character agent code, weight, volume, special handling codes, and settlement currency (e.g., `USD`) to run a full-pipeline simulation. A real-time "Domestic Face-Charge Comparison & Deduction" toggle in the top right broadcasts immediately to every pricing node with no service restart needed;
  2. **Rating Traces & 6-Tab Diagnostics Drawer**: Every simulation or live booking calculation persists a unique trace ID (such as `TRC-72BF51DA464840D1`). Click 6-Tab Diagnostics on a row to inspect step by step: **1. AWB Parameters → 2. Charges & FX → 3. Surcharge Breakdown → 4. Zero-Drift Leg Proration → 5. Matched Agreement Drill-Down → 6. Monospace Filter Trace Tree**, pinpointing why an agreement matched and why other candidates were filtered out in 10 seconds;
  3. **Rating Exception Monitor & One-Click Self-Healing**: Whenever rating fails due to a missing currency exchange rate (e.g., `CHF` triggering `NO_FX_RATE`) or no matching tariff, the failure enters the exception monitor queue automatically. After a pricing analyst adds the missing FX rate, clicking One-Click Recalculate immediately re-runs rating and closes the exception as `RESOLVED`.

![Rate Workbench v2 trace log displaying live AGREEMENT / TACT_N / ADJUST_ZQ calculation results and the top-right domestic face-charge toggle](../images/en-US/pricing-calc-monitor.png)

![6-tab AWB rating diagnostics drawer inspecting parameters, FX conversion, surcharge items, leg proration, agreement drill-down, and filter trace tree](../images/en-US/pricing-calc-diag-drawer.png)

### 2.7 Agreement Quota Panorama Workbench (5 Tabs: Multi-Period 3-View Metrics, 3 Adjustment Pools, Deadfreight Penalty & EQ Export)

- Where to enter: Left menu Agreement Quotas.
- Compared with the legacy single-table ledger, the enhanced quota panorama workbench is organized into 5 tabs:
  1. **Agreement Quota Ledger**: Search active agreements by 6-character agent code (such as `AGM-PVG-LAX-2026` granting `AGT001` a monthly `CONTRACT` commitment of 50000.000 kg and a daily target of 5000.000 kg);
  2. **Multi-Period 3-View Metrics & AWBs**: Simultaneously tracks fulfilled weight and attainment rates across monthly/quarterly evaluation periods under **Marketing View, Finance View, and Booking View**, and drills down into each confirmed `SS` AWB's actual uplift contribution;
  3. **Deferral / Relief / Misbooking 3 Adjustment Pools**: Submit and batch-approve adjustments when severe weather cancellations, commercial fee relief, or agent misbookings occur; approved records automatically adjust quota attainment metrics;
  4. **Deadfreight Penalty & Rules**: Configure grace attainment rates and penalty unit-rate rules, and generate shortfall deadfreight penalty bills across periods up to 31 days in one click;
  5. **EQ Consolidated List & Export**: Automatically merges closed-block (`BLBK`) and open-block (`BLKK`) allotment execution on the same flight, filters out ordinary loose-cargo noise, and supports one-click CSV report export with standardized filenames.

![Agreement Quota 5-tab panorama workbench tracking multi-period Marketing/Finance/Booking attainment, adjustment pools, and deadfreight penalty bills](../images/en-US/pricing-agreement-quota-enhanced.png)

### 2.8 112 AWB Stock Ranges & Flight Variable Costs

- Where to enter: Left menu 112 AWB Stock & Costs.
- What you see:
  - 112 AWB Stock Ranges tab: Maintains valid AWB serial ranges assigned to each agent, such as 112-1000000 ~ 1099999 (AGT001 International), 112-2000000 ~ 2099999 (AGT001 Domestic), and 112-3000000 ~ 3099999 (AGT002 International). An embedded live stock validator at the top lets you enter an 8-digit AWB number and agent code to check the IATA Mod-7 check digit and ownership immediately;
  - Flight Variable Costs tab: Maintains per-flight SLM variable cost baselines used by the downstream Approve Workbench to calculate live flight margin contribution.
- How to recover from failures: If booking creation fails with "AWB stock does not belong to agent" or "Mod-7 check failed", test the AWB number in the top validator bar here to verify that the remainder of the first 7 digits divided by 7 equals the 8th check digit and that the number falls inside the agent's domestic/international stock range.

![112 AWB Stock Ranges & Costs featuring a live Mod-7 and ownership validator above allocated 112 serial intervals](../images/en-US/pricing-awb-stock.png)

## Under the Hood

- Want to understand Rating Engine v2's 6-step short-circuit and 9-step filter pipeline? Read [6. 12-Step Serial Validation Engine & Live Tiered Rating](cargo-validation-and-pricing-engine.en.md).
- Previous step (Capacity domain): [1. Capacity — Airports, Season SCR-SSIM, Gantt Planning & 14-Day Schedules](usage-cargo-flight-capacity.en.md).
- Next step (Space Control domain): continue to [3. Space · Approval — Space Pools, Realtime Availability, Booking & 120% Split](usage-cargo-booking-approve.en.md).
