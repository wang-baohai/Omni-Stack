# Why Air Cargo Booking, Approval, and Fulfillment Are So Complex: Pain Points, Accounting Intuition, and Risk Engines

Even after learning air cargo terminology, many engineers still ask the core question: **"Isn't cargo booking just like booking a flight ticket and deducting inventory? Why does Omni-Stack split it into three microservices and 42 tables—complete with 12-step sequential validation, a 5-panel approval board, `blnUld` hard blocking, 120% elastic split allocation, 4-strategy mixed-change auto-splitting, and next-day pull-goods revenue rollover?"**

This guide steps inside the daily reality of a traditional airline cargo department, builds intuition with four elementary calculations, and reverse-engineers every core Omni-Stack design decision from real-world failure scenarios.

## 1. How Do Traditional Airline Cargo Teams Run? Where Do Pain Points Hide?

In cargo departments that have not yet modernized, space controllers, pricing teams, and ground terminals battle recurring operational chaos every day:

- **Capacity tracked in manual spreadsheets**: Tomorrow's `PVG`→`LAX` passenger flight swaps aircraft type at the last minute, or passenger bookings surge and extra luggage eats 2 more tons of bellyhold—yet the booking desk keeps selling off yesterday's numbers until the flight blows up before departure.
- **Orders arrive via email/chat and rely on eyeball checks**: An agent emails a booking request, and a controller manually checks whether the AWB belongs to that agent, whether the Mod-7 check digit is right, whether explosives hide in the commodity description, whether an RFS truck leg includes a shipping instruction attachment, and whether the agent is on a delinquency blacklist. During peak season with hundreds of bookings a day, missing one check causes a safety incident or bad debt.
- **Approving space feels like flying blind**: To decide on one booking, a space controller bounces across five windows—payload system, tariff sheets, revenue reports, offload logs, and policy switches—easily handing prime space to low-yield freight or losing track of revenue carried over from offloaded cargo.
- **Uncontrolled edits and split allocations**: An agent locks 500 kg of no-AWB bulk space and tries to stuff 800 kg of child AWBs into it at tender; or submits one edit that slightly adjusts piece count while quietly altering commodity remarks. Without split governance, either every minor tweak gets gridlocked or high-risk changes slip through unchecked.

## 2. Four Elementary Calculations to Build Air Cargo Intuition

The four most critical formulas in air cargo become crystal clear with a few lines of arithmetic:

### 1. How Are Volumetric Weight and Chargeable Weight Calculated?
> Suppose a bulky shipment weighs **150 kg** gross on the scale and measures **1.2 m³** in volume.
> Using the international volume conversion baseline (`1 m³ ≈ 167 kg`, i.e., 1 kg per 6000 cm³):
> Volumetric weight = `1.2 × 167 = 200.4 kg` → compare gross weight 150 kg against volumetric weight 200.4 kg and take the greater value: **chargeable weight = 200.4 kg**.
> Billing only on the 150 kg scale weight would hand away over 50 kg of sellable cabin capacity for free.

### 2. How Do Tiered Tariffs and Minimum Charge Work?
> Take Omni-Stack's seeded general tariff for `PVG` → `LAX`:
> - `0 ~ 44.999 kg`: 45 CNY/kg (minimum charge 380 CNY);
> - `45 ~ 299.999 kg`: 36 CNY/kg;
> - `300 ~ 999.999 kg`: 28.5 CNY/kg;
> - `>= 1000 kg`: 24 CNY/kg.
>
> Examples: A **5 kg** parcel calculates to only `5 × 45 = 225 CNY`, but because every shipment carries fixed documentation and security screening costs, the system floors it at the **380 CNY minimum charge**. A **150 kg** shipment hits the Q45 bracket for `150 × 36 = 5400 CNY`. A **500 kg** bulk shipment hits the Q300 bracket for `500 × 28.5 = 14250 CNY`.

### 3. How Does `112` AWB Mod-7 Validation Stop Typing Errors?
> Take the verified test AWB `112-10254462`:
> Strip prefix `112-` to inspect the 8-digit serial `10254462` → first 7 digits are `1025446`, 8th digit is `2`.
> Compute `1025446 ÷ 7 = 146492 remainder 2` → remainder `2` matches the 8th check digit: **validation passes**!
> If a forwarder mistypes `112-10254463`, both frontend and backend block it immediately so bad numbers never reach the terminal or financial billing.

### 4. How Is Single-Flight Marginal Contribution Calculated (Space Control's Profit Ledger)?
> Before a freighter departs, Space Control does not just ask "how many tons did we load?"—they ask whether the flight is making money:
> **Marginal Contribution = Confirmed commercial freight on this flight + Freight recovered from prior-flight offloads rebooked onto this flight (`pullGoodsFee`) − Flight SLM variable cost**.
> Even when two shipments weigh the exact same amount—one low-yield general cargo and one high-yield express or pre-paid recovery shipment—the workbench immediately shows which shipment deserves priority.

## 3. Reverse-Engineering Omni-Stack's Six Core Designs from Real Failure Scenarios

### 1. 14-Day Dynamic Schedules & Freighter-vs.-Bellyhold Payload Math (`omni-flight`)
- **Failure scenario**: Selling freighters and passenger bellyholds off the same static tonnage table causes disaster when a full passenger flight's luggage eats over four tons of bellyhold—leaving terminals unable to load confirmed cargo.
- **How the system solves it**: `omni-flight` (8115) runs a daily scheduled job against 7 aircraft payload templates to roll out 126 dynamic flight legs over the next 14 days: freighters (such as B77F) calculate full 102000 kg / 612 m³ payload, while passenger bellyholds (such as A359) automatically deduct a baseline of 280 passengers and 4200 kg of baggage. Capacity then syncs asynchronously via Transactional Outbox to `omni-booking`, auto-initializing 95 space pools and 400 policy switches—so bulk schedule refreshes never lock daytime booking traffic.

![Flight schedule and simulated operations view: rolling out 14-day dynamic legs from aircraft payload templates with ad-hoc aircraft swap support](../images/en-US/flight-schedule.png)

### 2. 12-Step Sequential Validation Engine + Live Rating (`BookingValidationEngine` + `omni-pricing` + `omni-crm`)
- **Failure scenario**: Validation rules scattered across separate endpoints leave holes—edits skip embargo checks, the agent portal forgets CRM blacklists, or RFS truck legs omit mandatory shipping instruction attachments and send trucks out empty.
- **How the system solves it**: Whether requests arrive from the admin console, Agent Portal, or OpenAPI, `omni-booking` (8117) routes every single one through the same deterministic **12-step sequential validation pipeline**: verifying pieces/weight/volume → Mod-7 check, `112` stock ownership, and active-AWB database uniqueness → embargo rules (e.g., `REX` explosives) → shared airport cutoff windows → multi-leg Minimum Connecting Time (MCT, e.g., at least 180 minutes for `PVG` domestic-to-international transit) → live synchronous `omni-crm` (8104) agent credit and blacklist check → product/SHC/commodity compatibility → blocked-space protection → policy sellability switches → automatic RFS truck leg completion and mandatory shipping-instruction attachment check → monthly/daily agreement quotas → synchronous call to `omni-pricing` (8116) for live tiered rating and determining whether auto-confirm routes straight to `SS` or queues as `NN` for review.

![Tiered tariffs, sales policies, and cargo product governance view: powering real-time freight rating during booking creation and edits](../images/en-US/pricing-tariff.png)

### 3. 5-Panel Approval Workbench & No-AWB `blnUld` Hard Blocking
- **Failure scenario**: A controller approves 500 kg of no-AWB bulk space without requiring a pallet count (ULD structure). At build-up time, bulky cartons consume 3 full pallets and blow out main-deck positions across the entire flight.
- **How the system solves it**: The approval workbench aggregates 5 decision panels into one screen—remaining approvable weight/volume, SLM variable cost, pull-goods recovery revenue, marginal contribution, and leg details with batch actions. At the same time, approving a no-AWB parent booking (`awb_type = A`) to `SS` enforces a strict backend hard block whenever billing ULD structure (such as `2(PMC)`) is missing. Bidirectional flight transfers release space on the source flight and deduct remaining capacity on the target flight atomically within a single transaction, eliminating vanished or double-deducted space.

![Air cargo 5-panel booking approval workbench: monitoring remaining space, variable cost, pull-goods revenue, and marginal contribution on one screen](../images/en-US/booking-approve-board.png)

### 4. No-AWB 120% Elastic Split Allocation: Why Not 100%, and Why Not Unlimited?
- **Business intuition**: A forwarder locks 500 kg of no-AWB bulk space, but actual scale weights at tender routinely run a few dozen kilograms heavier than early estimates. Enforcing a rigid 100% cap (rejecting 501 kg) forces constant re-approvals and collapses throughput; removing the ceiling (auto-approving 1200 kg split out of 500 kg) guarantees overbooked aircraft.
- **How the system solves it**: Omni-Stack enforces a **120% elastic auto-confirm threshold**—on a 500 kg approved parent booking, the auto-confirm ceiling is `500 × 120% = 600 kg`:
  - Cumulative split weight within 600 kg (for example, a first child AWB of 550 kg) automatically inherits `SS` confirmation and calculates its own freight rate, maximizing speed.
  - Once a subsequent child AWB pushes cumulative weight above 600 kg (for example, adding another 200 kg for a cumulative 750 kg), the system **does not crudely discard the order**—it automatically downgrades that child to `NN` and routes it back to the approval workbench so Space Control can rule based on live remaining capacity. Read-only pre-validation is also supported before submission to catch stock or Mod-7 errors upfront.

### 5. Four-Strategy Changes, Mixed-Change Auto-Split & `REQUIRES_NEW` Independent Failure Audit
- **Failure scenario**: In a single edit, an agent tweaks piece count from 10 to 12 while also changing commodity remarks. Auto-approving the entire request lets risky remark edits slip through; holding the entire request stalls routine piece updates. Worse, if an approval execution fails due to insufficient space and rolls back the transaction, the log explaining *why* it failed rolls back too—leaving zero forensic trail.
- **How the system solves it**: The change engine covers four strategies—same-flight edit, full cancellation, flight transfer, and change policy rules. Requests mixing auto-approvable fields and review-required fields are automatically split into two change records: piece/density tweaks take the fast track straight to `AGREED`, while remark/leg changes route to `APPLYING` for review. Whenever execution fails and rolls back, a separate `Propagation.REQUIRES_NEW` transaction permanently writes the failure reason into audit history—keeping primary business state cleanly rolled back while preserving every piece of failure evidence.

### 6. Immutable CBA Version Snapshots, `FBL/4` Messages & Next-Day Pull-Goods Revenue Rollover
- **Failure scenario**: Overwriting a preload list in place before departure sparks finger-pointing between terminal and Space Control over which version to build. Meanwhile, if a shipment that already paid 5400 CNY gets offloaded to tomorrow's flight, tomorrow's controller sees artificially low revenue on their board and mistakenly cancels or discounts prime space.
- **How the system solves it**: Each CBA load-plan publication seals an immutable snapshot with an incrementing version (`v1`, `v2`...), calculates live load factor and overload alerts, assembles and persists a complete IATA-standard `FBL/4` message, and supports idempotent resend at any time. Terminal pull-goods management uses a two-layer "pallet + AWB" inventory pool supporting both intact-pallet and broken-pallet rebooking; once recovery onto the next flight is registered, the original collected freight automatically rolls into `pullGoodsFee` on the next day's approval board and adds into marginal contribution—so cross-day revenue is neither double-counted nor lost.

![Next-day approval workbench pull-goods revenue rollover: recovered freight accurately rolls into next-day pullGoodsFee and marginal contribution](../images/en-US/booking-pull-goods-revenue.png)

## 4. Why Split Into Three Microservices Instead of One Monolithic Service?

Partitioning Air Cargo into `omni-flight` (8115) + `omni-pricing` (8116) + `omni-booking` (8117) alongside external `omni-crm` (8104) follows clear workload-isolation principles:

```mermaid
flowchart LR
    FLT["omni-flight (8115)<br/>Low-Frequency Batch Scheduling · Read-Heavy<br/>7 flt_* Tables"] -- "Async Outbox Capacity Push" --> BKG["omni-booking (8117)<br/>High-Concurrency State Machine · 28 bkg_* Tables<br/>Validate / Approve / Split / Change / CBA / Pull-Goods"]
    PRC["omni-pricing (8116)<br/>High-Frequency Live Rating & Stock Checks<br/>7 prc_* Tables"] <-- "Sync Feign Consistent Rating<br/>Async Outbox Quota Drawdown" --> BKG
    CRM["omni-crm (8104)<br/>Agent Credit Ratings & Blacklist"] <-- "Sync Feign Real-Time Credit Check" --> BKG
```

- Overnight batch refreshes of 14-day schedules and payloads (`omni-flight`) never contend for database locks with daytime high-frequency booking and approvals (`omni-booking`).
- Pricing teams adjusting tiered tariffs or stock-range rules (`omni-pricing`) can release independently without taking down core booking and preloading channels.
- Schedule sync and agreement quota tracking decouple asynchronously via Outbox for high throughput, while booking-time checks for embargoes, AWB stock, live rating, and CRM blacklists run synchronously over OpenFeign to guard real-time invariants.

## 5. Further Reading

- Previous: [1. Air Cargo from Scratch: How a Shipment Flies Abroad and Industry Terminology](cargo-fundamentals-basics.en.md)
- Next: [3. Air Cargo Digital Evolution and Future Direction: From Legacy Teletype to ONE Record and Intelligent Space Control](cargo-fundamentals-evolution.en.md)
- Architecture source and engine deep dives: [1. Three-Service Split & Capacity Sync](cargo-architecture-three-services.en.md) · [2. 12-Step Validation & Live Rating](cargo-validation-and-pricing-engine.en.md) · [3. 5-Panel Approval & 120% Split Allocation](cargo-approval-allocation-and-change.en.md) · [4. CBA Snapshots & Pull-Goods Revenue](cargo-cba-fbl-and-pull-goods.en.md)
