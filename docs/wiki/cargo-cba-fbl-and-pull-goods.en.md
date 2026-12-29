# 4. CBA Preload Snapshots, FBL/4 Messages & Pull-Goods Revenue Rollover

The final two gates before departure directly determine whether an aircraft departs safely on time and whether airline revenue accounting stays accurate: first, CBA Load Planning (preload publishing & IATA FBL/4 messaging); second, Terminal Pull-Goods Recovery & next-day revenue rollover. This chapter examines the data models and calculation semantics behind both closing engines.

## 1. Immutable Versioned Snapshot Model for CBA Preloading

Near flight cutoff, cargo manifests shift repeatedly due to last-minute bookings, edits, or offloads. Overwriting the same preload row on every publish causes constant friction between terminal staff and flight controllers ("I was looking at the version from an hour ago"). omni-booking models CBA preloading across 5 tables as a strictly incremental immutable snapshot ledger:

| Table | Responsibility | Key Invariants |
|---|---|---|
| bkg_cba_publish | Primary publish snapshot (publish_count incrementing v1/v2/...) | Freezes point-in-time total_pcs, total_weight, total_vol, load_rate_pct, volume_rate_pct, and overload_warning |
| bkg_cba_publish_leg | Covered flight-leg snapshot for this publish | Locks aircraft type actype, scheduled departure time, and stopover routing |
| bkg_cba_publish_content | Per-AWB cargo manifest snapshot | Distinguishes commercial bookings (BOOKING) from recovery cargo (PULL_GOODS), capturing AWB number, commodity, and confirmed pieces/weight/volume |
| bkg_cba_flight_remark | Flight-level preload remarks (mapped to FBL OSI lines) | Maintained continuously per flight date and frozen into each published version |
| bkg_cba_msg_log | Standard IATA FBL/4 send and resend audit log | Retains full message text, send timestamps, and resend trace history |

### Load Factor Accounting & Overload Warnings

Both preview (GET /api/booking/cba/preview) and publish (POST /api/booking/cba/publish) query omni-flight in real time for the aircraft's maximum payload (e.g., B77F at 102000.000 kg / 612.000 m³):
- loadRatePct = plannedWeight / maxPayloadWeight × 100% (verified 1350.000 / 102000.000 = 1.32%);
- volumeRatePct = plannedVolume / maxPayloadVolume × 100% (verified 8.000 / 612.000 = 1.31%);
- Whenever either metric exceeds 100%, overloadWarning = true is raised immediately alongside ULD load-balance guidance.

![Live CBA Load Plan preview and immutable version history view](../images/en-US/booking-cba-publish.png)

## 2. Standard IATA FBL/4 Message Assembly & Resend Mechanism

On CBA publish, the message builder generates the complete IATA Cargo-IMP FBL/4 (Freight Booked List Version 4) message synchronously and persists it to bkg_cba_msg_log:

```text
FBL/4
1/CK221/27DEC/PVG/B77F
LAX
112-10253843PVGLAX/T10K150.0MC0.90/WP10 E2E ELECTR
112-10254462PVGLAX/T12K150.0MC0.90/WP10 E2E ELECTR
112-NOAWB000PVGLAX/T50K500.0MC3.00/WP10 PARENT BLO
112-10254484PVGLAX/T40K550.0MC3.20/CHILD 1 WITHIN
OSI/WP10 E2E CBA
LAST
```

- No-AWB parent blocks are automatically encoded using the standard placeholder prefix 112-NOAWB000;
- Any historical version supports idempotent resend and full-text preview via POST /api/booking/cba/{pubId}/resend-fbl, ensuring downstream departure control systems can recover messages seamlessly after network outages.

![Live IATA FBL/4 message preview modal](../images/en-US/booking-cba-fbl4.png)

## 3. Terminal Pull-Goods Stock Pool & Next-Day pullGoodsFee Revenue Rollover

When weather payload restrictions, overweight ULDs, or late tender force cargo off a flight, the system executes a three-step closed loop—"Stock Into Pool → Schedule Recovery → Roll Into Next-Day Board Revenue":

```mermaid
flowchart LR
    ORIG["Confirmed Cargo on Original Flight<br/>CK221 / 2026-12-27<br/>112-10254462 (150kg / 5400 CNY)"] --> STOCK["1. Terminal Pull-Goods Stock Pool<br/>bkg_cargo_stock_uld + bkg_cargo_stock_awb<br/>Board PULL-D153572F (PMC / IN_STOCK)"]
    STOCK --> ITEM["2. Log Recovery Detail<br/>bkg_pull_goods_item<br/>Target Flight CK221 / 2026-12-28"]
    ITEM --> NEXT["3. Next-Day Approve Board Live Aggregation<br/>pullGoodsFee = +5400.0000 CNY<br/>Included in marginContribution"]
```

- Two-tier stock model: bkg_cargo_stock_uld tracks board/ULD-level terminal inventory while bkg_cargo_stock_awb tracks per-AWB cargo inside each ULD, supporting both whole-board recovery (wholeBoardMode = true) and split-AWB partial recovery;
- Accurate revenue rollover without double counting: Each bkg_pull_goods_item row retains the original calculated fee (5400.0000 CNY). When controllers open the next-day CK221 / 2026-12-28 Approve Workbench, the board aggregator sums all scheduled recovery freight into pullGoodsFee and includes it in marginContribution. Meanwhile, empty ULD repositioning (booking:uld-transfer) runs on a dedicated no-AWB channel that counts toward aircraft payload without inflating commercial freight revenue.

![Live next-day Approve Workbench showing 5400.0000 automatically rolled into pullGoodsFee and marginContribution](../images/en-US/booking-pull-goods-revenue.png)

## Further Reading

- Previous chapter: [3. 5-Panel Approval, 120% Elastic Allocation & 4-Strategy Change Engine](cargo-approval-allocation-and-change.en.md)
- Next chapter: [5. Agent Portal, OpenAPI & 6 Tenant Feature Flags](cargo-portal-openapi-and-flags.en.md)
- Hands-on guide: [Air Cargo Tutorial (3): Change Review, CBA Preloading & Pull-Goods Recovery](usage-cargo-change-cba-pull.en.md)
