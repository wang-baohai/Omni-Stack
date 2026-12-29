# 2. 12-Step Serial Validation Engine & Live Tiered Rating

The most fragile failure mode in air cargo reservation creation is scattering validation rules across controllers—"fix one rule, accidentally bypass three": letting restricted explosives slip through, forgetting RFS truck confirmation letters, accepting 112 AWBs belonging to another agent, or forgetting volumetric-weight comparisons and undercharging freight. Inside the omni-booking core, Omni-Stack encapsulates a deterministic 12-step serial BookingValidationEngine, orchestrating omni-flight, omni-pricing, and omni-crm in a single request to enforce guardrails, execute live tiered rating, and route auto-confirmation atomically.

## 1. The 12-Step Serial Validation Pipeline

```mermaid
flowchart TD
    S1["1. Basic Fields & Pieces/Weight/Volume Sanity"] --> S2["2. AWB Type Branch<br/>AWB(B): IATA Mod-7 + 112 Stock Ownership & Dedup<br/>No-AWB(A): Skip Stock Range Occupancy Check"]
    S2 --> S3["3. Embargo Rule Blocking<br/>e.g. Network-Wide REX Explosives Ban"]
    S3 --> S4["4. Airport Open & Shared Cutoff Window Check<br/>Read flt_airport / flt_airport_share_config"]
    S4 --> S5["5. Multi-Leg Transit MCT Check<br/>Read flt_transit_connect_rule"]
    S5 --> S6["6. Agent CRM Credit Rating & Blacklist<br/>Sync Call to omni-crm customer-rating"]
    S6 --> S7["7. Product–SHC–Commodity Compatibility<br/>Sync Call to omni-pricing"]
    S7 --> S8["8. Charter Cabin Protection<br/>e.g. CK221 PVG→FRA Reserved for CEAIR_CHARTER_CO"]
    S8 --> S9["9. Approval Policy & Sellable Policy Switch<br/>Check bkg_flight_sp_sale / bkg_approve_rule"]
    S9 --> S10["10. RFS Auto-Leg & Mandatory Attachment<br/>PVG→HGH/NKG Missing Attachment Triggers Rollback"]
    S10 --> S11["11. Agreement Quota Check<br/>CONTRACT Verifies Monthly/Daily Remaining Tonnage"]
    S11 --> S12["12. Live Tiered Rating + Auto-Confirm Routing<br/>Match bkg_auto_confirm_rule & Space → SS, Else → NN"]
```

### Deep Dive into Key Guardrails

1. IATA Mod-7 Algorithm & active_awb_key Uniqueness (Step 2):
   - For AWB reservations (awb_type = B), both frontend and backend verify IATA Mod-7 (the remainder of the first 7 digits divided by 7 must equal the 8th check digit), then invoke omni-pricing to verify the serial falls inside the agent's active domestic/international range (e.g., AGT001 international 112-1000000~1099999);
   - At the database layer, bkg_reservation.active_awb_key (e.g., 112-10254462) enforces active AWB uniqueness, making concurrent duplicate submissions impossible.

![Live Mod-7 validation blocking showing dual frontend and backend interception of an invalid check-digit AWB](../images/en-US/booking-validation-blocked.png)

2. Transit MCT & RFS Trucking Attachment Consistency (Steps 5 & 10):
   - Multi-leg connecting reservations enforce minimum intervals between inbound arrival and outbound departure via flt_transit_connect_rule (e.g., PVG hub: D→I `>= 180 min`, I→D `>= 180 min`, D→D `>= 120 min`, I→I `>= 150 min`);
   - Whenever an itinerary matches PVG → HGH (3h) or PVG → NKG (4h) with require_attachment = 1, the engine automatically supplements the RFS trucking leg and asserts attachmentUploadIds is non-empty, throwing a business exception and rolling back the entire reservation transaction if missing.

3. Cross-Service CRM Credit Guardrail (Step 6):
   - Calls omni-crm /api/internal/crm/customer-rating/query synchronously; blacklisted agents or ratings below route policy requirements are rejected immediately without duplicating credit tables inside omni_booking.

## 2. Live Tiered Tariff Matching & Agreement Quota Deduction

### 2.1 Tiered Rating Priority Order

omni-pricing's /api/internal/pricing/calculate-rate strictly evaluates four steps in sequence: chargeable weight (max(grossWeight, volumetricWeight)) → effective date window → agent-specific contract tariff preferred over general tiered tariff → minimum charge (Min Charge) floor:

- Verified Example 1 (AWB RES-873AA5FA-1): PVG → LAX, STD_112, 150.000 kg matches TF-PVG-LAX-Q45 (45 ~ 299.999 kg tier at 36.0000 CNY/kg), calculating total freight 5400.0000 CNY;
- Verified Example 2 (No-AWB parent RES-2451E988-2): PVG → LAX, STD_112, 500.000 kg matches TF-PVG-LAX-Q300 (300 ~ 999.999 kg tier at 28.5000 CNY/kg), calculating total freight 14250.0000 CNY;
- Contract Block Space Rate: When agent AGT001 books CONTRACT at `>= 100 kg`, it matches TF-PVG-LAX-BSA (22.5000 CNY/kg, min charge 500.0000 CNY) and validates remaining tonnage against AGM-PVG-LAX-2026 (50000 kg monthly / 5000 kg daily target).

![Live governance screen for tiered tariffs, sales policies, and cargo products](../images/en-US/pricing-tariff.png)

### 2.2 Rating Engine v2: 6-Step Short-Circuit, 9-Step Filter, 12 Formulas & 6-Tab Observability

To support complex real-world airline commercial pricing, omni-pricing evolved **RateCalculationEngine v2**, keeping `/api/internal/pricing/rates/calc` 100% backward-compatible (retaining all 10 legacy core fields while incrementally returning matched source, main freight, surcharge breakdown, TACT commission, FX conversion, and trace ID):

```mermaid
flowchart TD
    S1["1. Post-/Pre-Billing Single-AWB Short-Circuit<br/>ZH → ZQ (Skips Standard Agreements on Hit)"] --> S2["2. Interline Leg Split & Add-Up Pool<br/>FlightSegmentSplitter + AddUpUtil"]
    S2 --> S3["3. 9-Step Precision Filter Pipeline<br/>Group Include/Exclude N[...] → Effective Window → Route → Agent → Commodity/SHC ZDTH Highest → OptimalFlag Cutoff"]
    S3 --> S4["4. 12 Pricing Formula Evaluators<br/>WEIGHTLEVEL / MDBL / DBSY / ZBLJ / TACT Weight-Break Optimization"]
    S4 --> S5["5. Surcharges + Commission + Domestic Face Switch + 3-Hop FX<br/>ALL-IN AW-Only · 3-Condition TACT Commission · 30-Day Direct/Inverse/CNY Bridge"]
    S5 --> S6["6. Zero-Drift Leg Proration + 6-Tab Trace Persistence<br/>IncomePreallocationKeeper + prc_freight_calc_log / prc_rate_abnormal"]
```

- **High-Availability Two-Level Cache (`PricingTwoLevelCache`)**: The agreement read model uses a Caffeine L1 + Redis L2 (with jittered TTL) architecture backed by `CompletableFuture` single-flight anti-stampede protection, null sentinels, and a **5-consecutive-Redis-failure circuit breaker (30 s cooldown)** so transient Redis jitter degrades smoothly to local computation without blocking bookings. Master-data and group updates broadcast cluster-wide invalidations via Redis Pub/Sub (`prc:cache:evict`) in `afterCommit`.
- **Dynamic Domestic Face-Charge Switch (`FaceChargeSwitchService`)**: Maintained via Redis + Pub/Sub (`prc:switch:face_charge:sync`) paired with a node-local `AtomicBoolean`, taking effect immediately across all instances on toggle. Before deducting, it locks the original monetary `scale`, updates main freight, and recalculates converted FX amounts in sync to prevent currency drift.
- **Zero-Drift Leg Proration & Exception Self-Healing Loop**: Multi-leg interline freight is prorated proportionally by `IncomePreallocationKeeper`, converging any rounding residual cleanly onto the final leg so leg sums match total freight to the last digit. Any failure caused by missing FX (`NO_FX_RATE`) or missing tariffs is persisted to `prc_rate_abnormal`; once master data is supplemented, pricing admins can trigger one-click recalculation to close the exception as `RESOLVED`.

![Live Rating Engine v2 monitor and domestic face-charge toggle showing AGREEMENT / TACT_N / ADJUST_ZQ calculation trace logs](../images/en-US/pricing-calc-monitor.png)

![Live 6-tab AWB diagnostics drawer reconstructing rating across parameters, FX, surcharges, zero-drift proration, agreement drill-down, and filter trace tree](../images/en-US/pricing-calc-diag-drawer.png)

### 2.3 Persistence & Confirmation Routing (SS vs NN)

After passing all 12 checks, the engine inspects bkg_auto_confirm_rule (e.g., seeded PEK → PVG MU5101 + STD_112 + GEN) and remaining space in bkg_flight_quota:
- Matched auto-confirm with sufficient space: The segment immediately transitions to SS and atomically deducts flight capacity;
- Unmatched (or requiring controller judgment): The segment enters the NN pending pool for centralized handling on the 5-panel Approve Workbench, while recording an entry in bkg_history and pushing a CREATE notification to the Agent Portal.

![Live Reservations ledger displaying calculated freight totals and segment SS/NN status badges](../images/en-US/booking-reservation-list.png)

## Further Reading

- Previous chapter: [1. Three-Service Split, 42-Table Boundaries & Schedule-to-Space Sync](cargo-architecture-three-services.en.md)
- Next chapter: [3. 5-Panel Approval, 120% Elastic Allocation & 4-Strategy Change Engine](cargo-approval-allocation-and-change.en.md)
- Hands-on guide: [Air Cargo Tutorial (2): Reservation Creation, 5-Panel Approval & 120% Allocation](usage-cargo-booking-approve.en.md)
