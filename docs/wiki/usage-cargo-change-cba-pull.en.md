# 4. [Space · Fulfillment] Changes, CBA Preloading, Pull-Goods, Oversize & Trucks

Booking approval is not the finish line: before departure, agents submit 4-strategy booking changes; before cutoff, controllers aggregate `SS` cargo to publish full-modal CBA Load Plans (with operation ledgers, dual-level remark logs, PDF/CSV exports) and standard IATA `FBL/4` messages; during terminal overloads, operators manage cross-board pull-goods recovery rolling revenue into next-day flights; and for out-of-gauge cargo or ad-hoc road legs, teams coordinate Oversize Cargo door checks, Charter Truck dispatch, and empty ULD transfers. This chapter walks through all **6 fulfillment & closing views**.

## Target Roles & Entry Points

- Target Roles: Flight / Space Controller (CARGO_CONTROLLER), Load Planner, Terminal Operator, Super Admin.
- Workspace Entry: My Workspace → App Catalog → Air Cargo → Space & Booking.

```mermaid
flowchart LR
    CHG["1. Change Review<br/>4-Strategy Changes / Auto-Split<br/>Never Overwrites Confirmed cfm*"] --> CBA["2. Full-Modal CBA Load Plans<br/>PER/XPS/MLS Pool · FBL/4 Skips No-AWB<br/>Op Ledger · Remark Log · PDF/CSV"]
    CBA --> PULL["3. Pull-Goods Stock & Recovery<br/>Cross-Board Non-BULK Check · BULK-Last<br/>Auto-Roll Into Next-Day pullGoodsFee"]
    EXCEED["4. Oversize Cargo<br/>Live Aircraft Door Check + PDF"] --> CBA
    TRUCK["5. Charter Truck Dispatch<br/>Multi-Vehicle + Bound AWBs"] -. "Road-Air Link" .-> CBA
    ULD["6. ULD Transfer Booking<br/>Dedicated No-AWB Empty ULD Channel"] -. "Independent Channel" .-> CBA
```

---

## 1. Four-Strategy Change Review & Mixed-Change Auto-Split

### 1.1 Reviewing the Change Request Ledger

- Where to enter: Left menu Change Review.
- What you see: Displays every change request with change number, booking ID, change strategy, status, workflow start status, and execution remarks.
- Mixed-change auto-split in action: When a single request modifies both pieces (10 → 12) and booking remarks on the same reservation, the engine automatically splits it into two records:
  - CHG-8CB882C6-5: Contains only piece/density adjustments and takes effect immediately within the submission transaction as AGREED;
  - CHG-7C1D393D-0: Contains remark changes requiring manual review and enters APPLYING.
- Failure recovery: If a pending change request remains in workflow start status PENDING or FAILED, a row-level Retry Start button appears (requires booking:change:retry permission), allowing idempotent retry without re-submitting a duplicate change.

![Change Review ledger clearly showing a single mixed request split into an AGREED fast-track record and an APPLYING review record](../images/en-US/booking-change-list.png)

### 1.2 Submitting a Four-Strategy Booking Change

- How to operate: Click Submit Change in the top right, select a booking ID, and choose one of the 4 strategies:
  - FLIGHT_EDIT (edit pieces/weight/volume/remarks on the current flight);
  - FLIGHT_UU (cancel full booking or segment);
  - FLIGHT_TRANSFER (re-accommodate segment onto another flight);
  - SALES_POLICY (switch sales policy and re-rate freight).
- **Confirmed-quantity guardrail**: Under fast-track `FLIGHT_EDIT`, the engine updates only requested quantities (`req*`) and sets `autoConfirm = M`—never overwriting confirmed `cfm*` values—while atomically updating header remarks and special-handling codes in the same transaction; even if downstream execution rolls back due to insufficient space or rule conflict, the failure reason is persisted in an independent transaction for audit review.

![Four-Strategy Change Request dialog supporting FLIGHT_EDIT, FLIGHT_UU, FLIGHT_TRANSFER, and SALES_POLICY](../images/en-US/booking-change-review.png)

---

## 2. CBA Load Plan Publishing & IATA FBL/4 Messages

### 2.1 Preload Simulation & Version Publishing

- Where to enter: Left menu CBA Load Plans.
- Steps:
  1. Enter carrier CK, flight number 221, flight date 2026-12-27, and origin PVG in the top bar, then click Preview Load Plan;
  2. The system aggregates all confirmed SS bookings and recovery cargo on the flight, displaying weight load factor (verified 1.32%), volume utilization (1.31%), and ULD balance guidance in the top banner (automatically turning red if overloaded);
  3. After verifying the cargo manifest below, click green Publish CBA & FBL to lock an immutable incremental version v1 (112 pcs / 1350.000 kg) into the bottom publish history table.

![CBA Load Plans showing load factor and balance banner at top, confirmed cargo list in center, and immutable version history at bottom](../images/en-US/booking-cba-publish.png)

### 2.2 Previewing & Resending Standard IATA FBL/4 Messages

In the publish history table at the bottom, click Resend FBL on any version (requires `booking:cba:send-fbl` permission) to open the full standard IATA `FBL/4` message preview modal—including flight header `1/CK221/27DEC/PVG/B77F`, destination `LAX`, per-AWB piece/weight/volume/commodity lines, OSI flight remarks, and `LAST` terminator.
- **Full-modal rules & exports**: No-AWB reservations enter the CBA load pool only when carrying `PER / XPS / MLS`, while `FBL/4` message generation automatically skips no-AWB placeholders. Every action writes to the operation ledger (`PUB / PRT / SAV / SOR`) and dual-level remark audit log, with one-click **CBA PDF and CSV export**.

![IATA FBL/4 message preview modal displaying the complete standard air cargo booked list message](../images/en-US/booking-cba-fbl4.png)

---

## 3. Terminal Pull-Goods Recovery & Next-Day Revenue Rollover

### 3.1 Pull-Goods Stock Pool & Recovery Scheduling

- Where to enter: Left menu Pull-Goods Stock & Recovery.
- How the two tabs work together:
  - Pull-Goods Stock Pool tab: Lists ULDs and loose cargo currently held at the terminal awaiting recovery (showing board ID such as PULL-D153572F, ULD type PMC, weight, and IN_STOCK status). Click Simulate Booking Pull-Goods in the top right to log an offload directly from a confirmed reservation, or click Schedule Recovery on a row to specify the recovery carrier, flight number, flight date, and recovery pieces/weight;

![Simulate Pull-Goods from SS Booking dialog logging offloaded ULD board ID and ULD type into the stock pool by booking and segment](../images/en-US/booking-pull-goods-dialog.png)

![Schedule Recovery dialog assigning a recovery carrier, flight number, date, and pieces/weight for held offloaded cargo](../images/en-US/booking-reservation-detail-drawer.png)

  - **Recovery Details & `BULK`-Last ULD View**: Displays scheduled recovery items—as shown below, board `PULL-D153572F` rebooks AWB `112-10254462` (12 pcs / 150.000 kg) onto `CK221 / 2026-12-28`. The backend strictly enforces consistent recovery flights across multiple non-`BULK` boards belonging to the same AWB and provides a ULD-grouped tab that automatically places `BULK` loose cargo last.

![Terminal Pull-Goods Recovery Details displaying board PULL-D153572F, AWB 112-10254462, and recovery flight date](../images/en-US/booking-pull-goods.png)

### 3.2 Verifying Next-Day Approve Board Revenue Rollover

After logging pull-goods recovery, switch back to Approve Workbench and query the next day's flight CK221 / 2026-12-28:
- The top KPI card for Recovery Revenue (pullGoodsFee) automatically reflects 5400.0000, and Margin Contribution simultaneously includes 5400.0000—eliminating the classic manual-offload gap where next-day controllers lose sight of already-collected freight revenue.

![Next-day Approve Workbench verifying automatic rollover of 5400.0000 into pullGoodsFee and Margin Contribution on CK221 / 2026-12-28](../images/en-US/booking-pull-goods-revenue.png)

---

## 4. Oversize Cargo Management (`/booking/exceed-goods`)

- Where to enter: Left menu Oversize Cargo.
- What problem it solves: Out-of-gauge shipments (industrial molds, aircraft engines, heavy machinery) must be checked piece-by-piece against the operating aircraft's cargo-door dimensions and floor-load limits before reaching the ramp.
- How to operate:
  1. Create an oversize request with linked AWB, target flight, aircraft type, and per-piece L/W/H (cm) and weight (kg);
  2. On save, the service queries `omni-flight` aircraft cabin door limits live—marking `doorCheckPassed = false` with exact violation details whenever a piece exceeds door dimensions;
  3. Once approved, click Export PDF Confirmation to generate a printable loading clearance sheet for ground handlers.

---

## 5. Charter Truck Dispatch (`/booking/truck`)

- Where to enter: Left menu Charter Truck Dispatch.
- What problem it solves: When urgent whole-pallet moves, oversize road-air transfers, or station re-balancing exceed scheduled RFS trucks, teams dispatch dedicated multi-vehicle charter trucks linked to specific AWBs.
- How to operate:
  1. Create a charter truck order specifying origin/destination stations, planned departure/arrival times, carrier fleet, and charter cost;
  2. Attach **vehicle rows (plate, vehicle class, capacity)** and **carried AWB rows**, tracking full lifecycle transitions (Created → Dispatched → In Transit → Delivered).

---

## 6. Empty ULD Transfer Booking (`/booking/uld-transfer`)

- Where to enter: Left menu ULD Transfer Booking.
- What problem it solves: When empty ULDs become imbalanced across stations, airlines need a dedicated no-AWB 112 empty-ULD repositioning channel that accounts for aircraft payload without distorting commercial cargo freight revenue.
- How to operate: Click New in the top right to open the transfer modal, enter origin, destination, carrier, flight number, flight date, empty ULD count, and tare weight, and save to include the units in flight capacity and CBA load planning.

![ULD Transfer Booking page and creation modal managing empty ULD repositioning through a dedicated no-AWB channel](../images/en-US/booking-uld-transfer.png)

## Under the Hood

- Want to inspect immutable CBA snapshots, FBL/4 building, cross-board pull-goods, and oversize/truck models? Read [8. CBA Preload Snapshots, FBL/4 Messages & Pull-Goods Revenue Rollover](cargo-cba-fbl-and-pull-goods.en.md) · [9. Capacity SSOT, Season SCR-SSIM, 5-Mode Gantt & 4-Tier Realtime Availability Views](cargo-capacity-season-scr-and-gantt.en.md).
- Previous step (Space · Approval): [3. Space · Approval — Space Pools, Realtime Availability, Booking & 120% Split](usage-cargo-booking-approve.en.md).
- Next step (Space · Governance & Portal): continue to [5. Space · Governance — Marketing Route Auth, Rules, Flags & Agent Portal](usage-cargo-portal-rules.en.md).
