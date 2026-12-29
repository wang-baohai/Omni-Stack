# 3. [Space · Approval] Space Pools, Realtime Availability, Booking & 120% Split

Once [1. Capacity](usage-cargo-flight-capacity.en.md) and [2. Pricing](usage-cargo-capacity-pricing.en.md) are configured, daily operations enter the core **Space Control (`booking`)** workflow: space pool initialization → **4-tier realtime routing availability lookup** → reservation creation & 12-step validation (15 refinements) → 5-panel approve workbench (4-dim volume/weight ratios, 10k-CNY margin, ULD diff CSV, `blnUld` guardrail & bidirectional transfer) → live-SQL 120% elastic no-AWB split allocation. This chapter covers **6 pre-sales and approval views**.

## Target Roles & Entry Points

- Target Roles: Flight / Space Controller (CARGO_CONTROLLER), Reservation Specialist, Super Admin.
- Workspace Entry: My Workspace → App Catalog → Air Cargo → Space & Booking.

```mermaid
flowchart LR
    PRESET["1. Space Preset & Rebuild<br/>95 Space Pools / 400 Policy Switches"] --> AVL["2. Realtime Routing Availability<br/>4-Tier Views · GREATEST Anti-Double-Count<br/>Remaining Space & Load Factor"]
    AVL --> RES["3. Reservations<br/>AWB(B) / No-AWB(A)<br/>12-Step Validation (15 Refinements)"]
    RES --> BOARD["4. Approve Workbench (5 Panels)<br/>4-Dim Ratios / 10k-CNY Margin<br/>blnUld / Transfer / ULD Diff CSV"]
    BOARD -- "No-AWB Parent SS" --> ALLOC["5. No-AWB Allocation<br/>112 Pre-Check + Live-SQL 120% Split<br/>Overflow Downgrades to NN"]
```

---

## 1. Booking Overview & Space Preset Rebuild

### 1.1 Booking Overview

- Where to enter: App Catalog → Air Cargo → Space & Booking → Booking Overview.
- What you see: Aggregates quick-launch shortcuts to all 14 space control admin views and displays the live operational summary.

![Space & Booking Overview consolidating entry cards for Reservations, Approve Workbench, No-AWB Allocation, CBA Preloading, and Pull-Goods Recovery](../images/en-US/booking-overview.png)

### 1.2 Space Preset & Manual Rebuild

- Where to enter: Left menu Space Preset & Rebuild.
- How it works: After dynamic flight legs are generated, the system automatically combines preset policy templates to initialize daily flight space pools (baseline 95 flights) and sellable sales policy switches (baseline 400 records).
- Common actions:
  - Under the Daily Space Quotas tab, inspect maximum sellable weight, maximum sellable volume, and open sales policies (such as STD_112, CONTRACT) per flight;
  - Under the Preset Sales Switches tab, maintain default sales policy switches for newly generated flights;
  - If an aircraft changes last minute or a pool needs a forced refresh, enter carrier, flight number, flight date, and origin/destination airports in the top form and click Rebuild by Flight or Rebuild by Airport.

![Space Preset & Rebuild allowing manual rebuild by flight or airport, with dual tabs for Daily Space Quotas and Preset Switches](../images/en-US/booking-space-preset.png)

### 1.3 Realtime Routing Availability (`/booking/availability`)

- Where to enter: Left menu Realtime Routing Availability.
- Why this page matters: Before accepting bookings or approving space, controllers and sales staff need live visibility into max payload, confirmed `SS` booked weight, pending `NN` demand, remaining space, and load factor by route, date, and sales policy—without ever double-counting no-AWB parents alongside their 120% split children.
- Key capabilities:
  1. Powered directly by the 4-tier MySQL 8 realtime availability views applying `GREATEST(parentCfm, SUM(childSS))` anti-double-counting and `NULLIF` zero-payload division protection;
  2. Filter by origin, destination, carrier, flight date, and sales policy to verify effective sale start times and live remaining capacity;
  3. Jump directly to Space Preset & Rebuild or Approve Workbench when utilization nears capacity or a policy switch needs opening.

---

## 2. Reservations & 12-Step Hard Validation

### 2.1 Viewing the Reservation Ledger

- Where to enter: Left menu Reservations.
- What you see: Each row displays the booking number, AWB number (112-xxxxxxxx for AWB reservations or A for no-AWB parent blocks), origin/destination, agent code, pieces/weight/volume, sales policy, live-calculated total freight, and per-segment confirmation badges (green SS Confirmed, yellow NN Pending, red UU Rejected). The screenshot captures the complete verified mainline records: RES-873AA5FA-1 (5400.0000), no-AWB parent RES-2451E988-2 (14250.0000), 120% child SUB-4CFA4851-C (15675.0000), and overflow child SUB-A3EC2492-D (7200.0000).

![Reservations ledger showing AWB and no-AWB bookings, live freight totals, and segment status badges](../images/en-US/booking-reservation-list.png)

### 2.2 Creating a Reservation with Live Checks

- What to click & fill: Click New Reservation in the top right to open the drawer:
  - AWB Reservation: Enter prefix 112 and an 8-digit compliant AWB serial (e.g., 10254506). Leave the AWB serial blank to create a no-AWB parent block (awb_type = A);
  - Enter agent code (AGT001), origin (PVG), destination (LAX), carrier (CK), flight number (221), flight date (2026-12-27), pieces/weight/chargeable weight/volume, sales policy (STD_112), requested ULD (1(AKE)), and commodity description;
  - If the routing hits an RFS trucking leg (PVG → HGH or PVG → NKG), upload the RFS truck confirmation letter at the bottom; otherwise the backend rolls back the transaction.

![New Reservation drawer capturing 112 AWB number, flight leg and date, cargo dimensions, sales policy, and RFS attachment](../images/en-US/booking-reservation-create.png)

### 2.3 Validation Blocking & Failure Recovery

On submission, frontend and backend sequentially enforce 12 checkpoints: Mod-7 check → AWB stock ownership & deduplication → embargo rules (e.g., REX explosives) → airport cutoff / transit MCT → CRM agent credit & blacklist → product/SHC compatibility → charter cabin protection → sellable policy switch → RFS attachment → agreement quota → live rating → auto-confirm routing.

For example, entering an invalid check-digit serial 10254509 triggers an immediate top warning banner upon submit, blocking invalid AWBs from entering downstream workflows:

![Reservation creation Mod-7 validation block immediately displaying a top warning banner for an invalid check digit](../images/en-US/booking-validation-blocked.png)

- How to recover from failures:
  - Invalid Mod-7 check digit: divide the first 7 digits by 7 and correct the 8th digit to match the remainder;
  - Stock ownership mismatch: verify the serial range's agent assignment and domestic/international flag under 112 AWB Stock & Costs;
  - Embargo or missing RFS attachment: replace non-compliant special handling codes or upload the truck confirmation letter and resubmit.

---

## 3. 5-Panel Approve Workbench & Bidirectional Flight Transfer

### 3.1 Loading the 5-Panel Flight Board

- Where to enter: Left menu Approve Workbench.
- How to operate: Enter carrier CK, flight number 221, flight date 2026-12-27, origin PVG, and destination LAX in the top filter bar, then click Load Flight Board.
- What you see on one screen (upgraded 5-panel board):
  1. **4-Dimension Volume/Weight Ratios & Remaining Capacity**: Shows payload, confirmed `SS`, pending `NN`, and remaining weight/volume alongside density ratios (e.g., B77F showing 100650.000 kg / 604.000 m³ remaining);
  2. **4-Metric 10k-CNY Revenue & Cost Panel**: Summarizes confirmed freight revenue, SLM variable cost (10k), pull-goods recovery revenue (`pullGoodsFee`), and live margin contribution (10k);
  3. **Policy Switches & Flight Remarks**: Review or toggle policy availability and flight remarks in context;
  4. **Segment List & ULD Diff CSV Export**: Lists all `SS / NN` segments for batch actions and transfer audit trails, plus one-click **ULD diff (`blnUld`) CSV export** for load planners.

![5-Panel Approve Workbench consolidating remaining space, SLM cost, pull-goods recovery revenue, margin contribution, and segment details](../images/en-US/booking-approve-board.png)

### 3.2 Key Guardrail: Mandatory blnUld for No-AWB Parent Approval

- Business rule: When clicking Batch Approve SS on a no-AWB parent block (awb_type = A, such as RES-2451E988-2 with 50 pcs / 500.000 kg), you must enter the settlement ULD structure in the top Settlement ULD (blnUld) field (e.g., 2(PMC)). Submitting SS with an empty blnUld is hard-blocked by the backend, which returns the skip reason in the bottom result table so large blocks never slip through without a ULD settlement basis.
- Steps: Select the pending segment → type 2(PMC) in blnUld → click green Batch Approve SS (if RFS legs are involved, click Pre-Check RFS Attachments first to verify completeness).

![Approve Workbench blnUld input workflow selecting the target segment and filling settlement ULD 2(PMC) before approving SS](../images/en-US/booking-approve-blnuld-block.png)

### 3.3 Bidirectional Flight Transfer

- When to use: When a flight reaches capacity, an aircraft downgrade reduces payload, or a shipper requests rebooking onto the next day's flight.
- How to operate: Select the target booking(s) in the segment list, click orange Transfer Flight, fill in target carrier (CK), flight number (221), target flight date (2026-12-28), and transfer remark, then confirm. Within a single transaction, the system releases space on the original flight, deducts remaining space on the target flight, and records full audit trails in segment remarks and booking history.

![Bidirectional Flight Transfer dialog specifying target carrier, flight number, date, and remark for atomic re-accommodation](../images/en-US/booking-approve-transfer.png)

---

## 4. 120% No-AWB Split Allocation

- Where to enter: Left menu No-AWB Allocation.
- Business rule: When splitting an approved SS no-AWB parent into multiple formal 112 AWB child bookings:
  - Cumulative allocated weight within 120% of parent approved weight (e.g., 500.000 kg parent → 600.000 kg cap): child bookings automatically inherit SS confirmed status;
  - Cumulative weight exceeding 120%: overflow child bookings are never dropped—they automatically downgrade to NN and route back to the Approve Workbench for secondary controller approval.
- Recommended 2-step workflow (Pre-Check first, Execute second):
  1. Enter the approved parent booking ID (e.g., RES-2451E988-2) and click Add Child Row to enter multiple 112 AWBs and cargo dimensions (e.g., row 1 112-10254506 40 pcs / 550.000 kg, row 2 112-10254510 20 pcs / 200.000 kg);
  2. Click 112 Stock Pre-Check first: without writing to the database, the system checks Mod-7, stock ownership, and duplicate usage row by row and displays READY or exact error reasons below;
  3. Once all rows report READY, click blue Execute Batch Allocation to create the formal child bookings (corresponding to verified records SUB-4CFA4851-C auto SS and SUB-A3EC2492-D overflow NN).

![No-AWB Allocation & 120% Elastic Split screen supporting multi-child entry, batch 112 stock pre-check, and status echo](../images/en-US/booking-allocate-120.png)

## Under the Hood

- Want to trace the 12-step validation engine's 15 refinements and live tiered rating? Read [6. 12-Step Serial Validation Engine & Live Tiered Rating](cargo-validation-and-pricing-engine.en.md).
- Want to inspect the 4-tier realtime views, 5-panel board, and live-SQL 120% split design? Read [7. 5-Panel Approval, 120% Elastic Allocation & 4-Strategy Change Engine](cargo-approval-allocation-and-change.en.md) · [9. Capacity SSOT, Season SCR-SSIM, 5-Mode Gantt & 4-Tier Realtime Availability Views](cargo-capacity-season-scr-and-gantt.en.md).
- Previous step (Pricing domain): [2. Pricing — Master Data, Agreements, TACT Surcharges, Rating & Quotas](usage-cargo-capacity-pricing.en.md).
- Next step (Space · Fulfillment): continue to [4. Space · Fulfillment — Changes, CBA Preloading, Pull-Goods, Oversize & Trucks](usage-cargo-change-cba-pull.en.md).
