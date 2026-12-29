# 3. 5-Panel Approval, 120% Elastic Allocation & 4-Strategy Change Engine

Once reservations enter the pending queue, flight controllers spend most of their day executing three high-frequency workflows: making space and yield decisions on the Approve Workbench, splitting no-AWB parent blocks into formal 112 child bookings under a 120% elastic cap, and handling complex post-booking change requests. This chapter dissects the state machines and transaction boundaries behind all three engines.

## 1. 5-Panel Approval Aggregation Model & blnUld Hard Guard

Legacy space-control systems force controllers to jump back and forth across five disconnected menus—aircraft payload, remaining quota, revenue contribution, reservation list, and offload records. omni-booking exposes an aggregated endpoint GET /api/booking/approve/board (alongside quota and segment endpoints) keyed by (carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode) to return five decision panels in one round trip:

1. Remaining Approvable Weight / Volume: Live capacity from bkg_flight_quota after deducting all confirmed SS segments (e.g., CK221 / 2026-12-27 showing 100650.000 kg / 604.000 m³ remaining);
2. SLM Flight Variable Cost: Live variable cost baseline for the flight;
3. Recovery Revenue (pullGoodsFee): Dynamically aggregated freight from prior-flight offloads rebooked onto this flight;
4. Margin Contribution: confirmedFreight + pullGoodsFee - slmVariableCost (e.g., 40725.0000);
5. Segment List & Batch Actions: Fault-tolerant batch SS approval / UU rejection, RFS attachment pre-check, and bidirectional flight transfer.

![Live 5-Panel Approve Workbench aggregating remaining space, SLM cost, recovery revenue, margin contribution, and segment details](../images/en-US/booking-approve-board.png)

### Two Critical State-Machine Guards

- Mandatory blnUld hard block for no-AWB parent blocks: When approving a segment belonging to a no-AWB parent (awb_type = A, e.g., RES-2451E988-2) to SS, the engine requires settlement ULD blnUld to be non-empty. Leaving it empty blocks the transition and returns an explicit skip reason per item; once 2(PMC) is provided, SS succeeds.
- Atomic bidirectional transfer & parent-child cascade: POST /api/booking/approve/transfer-flight locks and releases space on the source flight, then verifies and deducts space on the target flight within a single local transaction. For no-AWB parents and their split children, it supports cascaded transfer (CASCADE_TRANSFER) and child unbinding/re-migration, logging full before/after diffs to bkg_history and segment remarks.

![Live Bidirectional Flight Transfer dialog executing atomic target deduction and source space release](../images/en-US/booking-approve-transfer.png)

## 2. 120% Elastic No-AWB Split Allocation Algorithm

Block-space forwarders routinely reserve a no-AWB parent block first (e.g., RES-2451E988-2 approved for 500.000 kg) and later split it into multiple formal 112 AWB child bookings before tender. Actual tendered weight often creeps slightly upward: rejecting everything for 1 kg overage cripples operations, while unbounded auto-confirmation invites flight overselling.

The system balances throughput and risk control with a 120% elastic auto-confirm cap:

```mermaid
flowchart LR
    P["Approved SS No-AWB Parent<br/>Approved Weight W_parent (e.g. 500kg)"] --> LIMIT["Compute Auto-Confirm Cap<br/>Limit = W_parent × 1.20 (600kg)"]
    LIMIT --> CHECK{"Cumulative Allocated + Current Child<br/><= Limit ?"}
    CHECK -- "Yes (e.g. Child 1: 550kg <= 600kg)" --> SS["Child Auto-Inherits SS<br/>Occupies 112 AWB & Rates Independently"]
    CHECK -- "No (e.g. Child 2 Cumulative 750kg > 600kg)" --> NN["Child Retained & Downgraded to NN<br/>Routes Back to Workbench for Secondary Review"]
```

- Read-only pre-check isolation (POST /api/booking/allocate/pre-check): Before executing a batch split, controllers can run a dry-run check validating Mod-7, stock ownership, and weight thresholds per row, committing only once every line reports READY.

![Live No-AWB Allocation & 120% Pre-Check screen displaying READY batch validation results for two child AWBs](../images/en-US/booking-allocate-120.png)

## 3. Four-Strategy Change Engine, Mixed Auto-Split & REQUIRES_NEW Audit Trail

The change engine handles 4 strategies uniformly—FLIGHT_EDIT (edit on current flight), FLIGHT_UU (cancel full booking/segment), FLIGHT_TRANSFER (re-accommodate to another flight), and SALES_POLICY (switch policy and re-rate)—with two decisive engineering designs:

### 1. Mixed-Change Auto-Split

When a single FLIGHT_EDIT request combines piece/density tweaks with fields requiring manual review (such as remarks, commodity, or routing), the engine neither stalls the entire edit in manual approval nor bypasses review blindly. Instead, it splits the request into two independent bkg_change_request rows:
- No-review fast track (e.g., CHG-8CB882C6-5): Contains only piece/density changes, executes immediately inside the submission transaction, and transitions to AGREED;
- Manual-review track (e.g., CHG-7C1D393D-0): Carries remark or protected field edits, enters APPLYING for controller approval (and optionally triggers Flowable based on tenant feature flags).

![Live Change Review ledger showing one mixed request split into an AGREED fast-track record and an APPLYING review record](../images/en-US/booking-change-list.png)

### 2. Independent-Transaction Failure Persistence (Propagation.REQUIRES_NEW)

If change execution throws a business exception (such as insufficient target space, flight cutoff passed, or tariff conflict) and triggers a main-transaction rollback, writing audit logs inside the same transaction would erase the failure evidence. The engine therefore persists the failure reason and snapshot summary to bkg_history and the change request execution remark inside a dedicated Spring transaction (Propagation.REQUIRES_NEW), ensuring clean business rollback with zero lost audit evidence.

## Further Reading

- Previous chapter: [2. 12-Step Serial Validation Engine & Live Tiered Rating](cargo-validation-and-pricing-engine.en.md)
- Next chapter: [4. CBA Preload Snapshots, FBL/4 Messages & Pull-Goods Revenue Rollover](cargo-cba-fbl-and-pull-goods.en.md)
- Hands-on guides: [Air Cargo Tutorial (2)](usage-cargo-booking-approve.en.md) · [Air Cargo Tutorial (3)](usage-cargo-change-cba-pull.en.md)
