# Air Cargo from Scratch: How a Shipment Flies Abroad and Industry Terminology

If your logistics experience mostly comes from same-city couriers or online shopping parcels, opening air cargo booking documentation for the first time can feel like reading an alien language: 112 AWB Mod-7 check digit, volumetric weight, passenger bellyhold, RFS trucking flights, `NN`/`SS`/`UU`, no-AWB bulk space, 120% split allocation, `blnUld` `2(PMC)`, CBA preloading, IATA `FBL/4` messages, pull-goods recovery...

Air cargo does carry a steeper learning curve than everyday parcel shipping, yet its underlying physical realities and commercial logic are remarkably intuitive. Starting from scratch, this guide follows a single cross-border shipment through its complete relay journey, explains the stakeholder tensions across the value chain, and decodes the universal language of global air freight.

## 1. Why Is Air Cargo Completely Different from Express Parcels?

To understand air cargo, anchor on three fundamental physical and commercial traits:

1. **Aircraft space is the ultimate perishable asset—it expires at takeoff**: Unsold warehouse merchandise can still sell tomorrow, but the moment today's freighter to Los Angeles rolls down the runway, 10 tons of empty capacity turn into zero revenue forever. Space cannot be stockpiled, and a flight cannot wait for late cargo.
2. **Dual weight-and-volume red lines with zero safety margin**: An overloaded truck risks a fine; an overweight aircraft, an off-balance center of gravity, or a single undeclared lithium battery or explosive jeopardizes the entire aircraft and hundreds of lives. Every kilogram, every cubic meter, and every special handling code must pass strict, layered verification.
3. **Highly standardized cross-border global coordination**: Flying one shipment from Shanghai Pudong (`PVG`) to Los Angeles (`LAX`) passes through a shipper, freight forwarder, airline, origin ground handling agent (GHA), security screening, customs, and destination terminal across multiple countries. Without unified codes and messaging standards set by the International Air Transport Association (IATA), none of these parties could interoperate.

In Omni-Stack, the Air Cargo business domain (`cargo-ops`) groups three applications—**Flight & Capacity**, **Products & Pricing**, and **Space & Booking**—inside the Cloud Console Workspace, paired with a standalone Agent Portal for external freight forwarders:

![Air Cargo business domain in the Workspace App Catalog: unifying Flight & Capacity, Products & Pricing, and Space & Booking](../images/en-US/cargo-workspace-catalog.png)

## 2. How Does One Shipment Fly to Los Angeles? The Complete Physical & Commercial Relay

> Below is a fictional teaching example: a cross-border electronics seller in Shanghai urgently ships 500 kg of high-value electronics to Los Angeles. This scenario illustrates the end-to-end flow; refer to the tutorials for live verified record IDs.

```mermaid
flowchart LR
    A["1. Factory / Shipper<br/>Prepares 500kg Urgent Shipment to LAX"] --> B["2. Cargo Agent / Forwarder<br/>Consolidates Freight & Books with Airline"]
    B --> C["3. Airline (Pricing & Space Control)<br/>Validates Rules, Rates Freight & Approves SS"]
    C --> D["4. Publish Preload Plan (CBA / FBL/4)<br/>Freezes All Confirmed Cargo for the Flight"]
    D --> E["5. Ground Handling Agent (GHA)<br/>Accepts, Weighs, Screens & Builds ULD Pallets"]
    E --> F["6. Load, Depart / Pull-Goods Recovery<br/>Flies Safely to Destination for Clearance"]
```

1. **Shippers go to freight forwarders, not directly to airlines**: Airlines typically operate like wholesalers, selling bulk capacity to contracted, accredited **Cargo Agents (freight forwarders)**. Small and mid-sized sellers hand freight to a forwarder, who handles customs clearance, consolidation, and airline booking.
2. **Booking**: The forwarder signs into the airline's Agent Portal or transmits a booking message requesting space on a specific China Cargo / Eastern Air freighter (e.g., `CK221`) from Shanghai Pudong (`PVG`) to Los Angeles (`LAX`), entering piece count, gross weight, volume, commodity description, and Air Waybill (AWB) number.
3. **Rule screening and space-control approval**: The airline system runs automated checks first: Is the AWB number valid? Are any banned explosives declared? Has the airport cutoff passed? Is the agent in good standing? What is the exact freight charge? Once cleared, high-value or bulk requests go to the airline's **Flight / Space Controller**, who evaluates remaining payload and flight profitability to confirm (`SS`), reject (`UU`), or transfer the shipment to another flight.
4. **Pre-tender split allocation and booking changes**: Major forwarders often reserve a block of "no-AWB bulk space" first, then split individual seller shipments with concrete AWB numbers into it—or tweak piece counts and weight—right before tender. The airline must prevent split totals from blowing past the originally approved allowance without oversight.
5. **Preload publication (CBA) and aircraft loading**: A few hours before departure, Space Control aggregates every confirmed `SS` shipment on the flight into a formal Cargo Booking Allocation (CBA) load plan and transmits a standard **IATA `FBL/4`** message to the ground terminal. Terminal crews stack loose cartons onto standard aircraft pallets (ULDs such as `PMC`), weigh, X-ray screen, net, and load them into the hold.
6. **Pull-goods recovery when sudden payload drops hit**: If strong headwinds require extra fuel or airport weather forces an abrupt payload reduction, some already-confirmed shipments must be offloaded ("pulled") into a terminal recovery stock pool, rebooked onto the next day's flight as quickly as possible, and have their already-collected freight revenue rolled accurately into next-day flight profitability.

## 3. Core Stakeholders and Commercial Tensions Across the Value Chain

Air cargo booking systems are packed with validations, quotas, hard blocks, approvals, and audit trails for one core reason: **freight forwarders, airline space controllers, and ground handling terminals have built-in conflicting incentives**:

| Stakeholder | Core Priorities & Daily Incentives | Points of Friction | Key System Mechanism Born from Tension |
|---|---|---|---|
| Cargo Agent / Forwarder | Grab prime-flight capacity early, push unit rates down, and freely adjust cargo volume or flights right before tender | Temptation to hoard bulk space and no-show (wasted empty space), or tender far more weight than approved | Blocked Space Agreements (BSA) quotas, mandatory pallet/container structure on no-AWB bulk space, 120% elastic ceiling with overflow re-approval |
| Airline Pricing & Sales | Design tiered products and rate brackets to win monthly volume agreements while defending yield floors | Peak/off-peak rates shift rapidly; mismatches across agreement vs. general tariffs or SHC vs. commodity cause major revenue leakage | Live tiered rating engine, strict product–SHC–commodity compatibility checks, monthly/daily agreement quota drawdowns |
| Airline Flight / Space Controller | Sell every available kilogram to the highest marginal-contribution freight without exceeding weight or volume limits | Must respond quickly to agents without letting overselling trigger mass offloads and SLA breaches | 5-panel comprehensive approval workbench (remaining capacity, variable cost, pull-goods revenue, marginal contribution on one screen) and 4-strategy change approvals |
| Ground Handling Agent (GHA) & Load Control | Rely solely on a frozen preload list to build ULD pallets safely within weight and center-of-gravity envelopes | Last-minute verbal cargo swaps from Space Control cause misbuilt pallets, missing freight, or overload disputes | Immutable incremental-version CBA preload snapshots + standard IATA `FBL/4` message persistence and resend |

## 4. Speaking the Universal Language of Air Cargo (IATA Standards)

Almost every alphanumeric code you see across the UI and tutorials comes from IATA standards used worldwide for decades:

- **Three-letter airport codes**: Globally unique identifiers for commercial airports, such as `PVG` (Shanghai Pudong), `SHA` (Shanghai Hongqiao), `PEK` (Beijing Capital), `CAN` (Guangzhou Baiyun), `LAX` (Los Angeles), `FRA` (Frankfurt), and `NRT` (Tokyo Narita).
- **Air Waybill (AWB) & the `112` prefix**: An AWB consists of a **3-digit airline prefix + 8-digit serial number**, such as `112-10254462` (`112` is the standard cargo prefix for China Cargo Airlines / China Eastern cargo). The 8th digit is a **Mod-7 check digit** (the remainder of dividing the first 7 digits by 7), catching manual typing mistakes immediately.
- **Special Handling Codes (SHC)**: Three uppercase letters declaring cargo properties and handling mandates, such as `GEN` (general cargo), `PER` (perishables), `COL` (cool/refrigerated), `AVI` (live animals), `VAL` (valuable cargo), `HEA` (heavy cargo), and `REX` (explosives, strictly embargoed system-wide).
- **Unit Load Devices (ULD)**: Aircraft cargo holds do not pile loose cardboard boxes on the floor; boxes are built onto standardized aluminum pallets (like main-deck `PMC` pallets) or containers and locked into the floor tracks. `2(PMC)` on an approval screen literally means "2 PMC aircraft pallets."
- **Legacy Cargo-IMP standard messages**: For decades, international air freight exchanged commands across airlines and terminals using fixed-format teletype messages—such as booking request `FFR`, booking confirmation `FFA`, and the confirmed flight preload manifest **`FBL/4`** (Freight Booked List Version 4).

## 5. Seven Pairs of Commonly Confused Air Cargo Concepts

| Commonly Confused Pair | True Meaning & Key Difference |
|---|---|
| Gross Weight vs. Volumetric Weight vs. Chargeable Weight | Gross weight is the actual kilogram reading on a scale. Volumetric weight converts occupied cabin volume into weight (international standard `1 m³ ≈ 167 kg`, i.e., volume in cm³ ÷ 6000). Chargeable weight is whichever is greater. A bulky box of cotton weighs little on a scale yet eats half a pallet; charging by volumetric weight prevents flying full volume for tiny revenue. |
| All-Cargo Freighter vs. Passenger Bellyhold vs. RFS Trucking Flight | All-cargo freighters (e.g., B77F) dedicate the entire aircraft to cargo, carrying over 100 tons per flight. Passenger bellyholds (e.g., A359) carry freight under the passenger cabin, so passenger and baggage weight must be deducted first to find remaining sellable payload. RFS (Road Feeder Service) runs bonded trucks under flight numbers (e.g., `CK9001`) to shuttle cargo from surrounding cities like Hangzhou or Nanjing into the Pudong hub for international mainline connections. |
| Master Air Waybill (MAWB) vs. House Air Waybill (HAWB) | Airlines only recognize the Master AWB (e.g., `112-xxxxxxxx`), which is the contract of carriage between airline and forwarder. When a forwarder consolidates 10 small sellers under one MAWB, the individual receipts issued by the forwarder to each seller are House AWBs. Airline booking systems govern MAWBs. |
| AWB Booking (`B`) vs. No-AWB Bulk Space (`A`) | An AWB booking carries an official `112` AWB number right at creation (one shipment, one AWB). No-AWB bulk space lets a major forwarder reserve a block of weight and pallets first without an AWB number (e.g., 500 kg / 2 `PMC` pallets), then split concrete incoming freight into multiple official `112` child AWBs after approval ("no-AWB to AWB allocation"). |
| Status Codes `NN` vs. `SS` vs. `UU` | Universal IATA booking status codes: `NN` (Need) means requested and awaiting space-control approval; `SS` (Sold / Confirmed) means space is confirmed and locked; `UU` (Unable) means unable to accept, rejected, or cancelled. |
| Booking vs. Preload Plan (CBA) vs. Loadsheet | Booking sells space and makes commercial commitments. CBA (Cargo Booking Allocation / preload plan) aggregates all `SS` shipments prior to departure into a frozen build-up list for the terminal. The Loadsheet is the final weight-and-balance takeoff document calculated after the terminal weighs finished ULDs and computes aircraft center of gravity. |
| Overbooking vs. Pull Goods (Offload) | Anticipating that some agents will no-show, airlines sometimes strategically overbook slightly. When actual tendered freight exceeds physical aircraft limits—or weather forces a payload cut—leaving confirmed cargo behind at the terminal is called Pull Goods (offload), requiring prompt recovery rebooking and revenue tracking. |

## 6. Where to Go Next

Now that you understand the air cargo value chain and global terminology, continue along these three steps:

1. **Master the risk-control and pricing math**: Move on to [2. Why Air Cargo Booking, Approval, and Fulfillment Are So Complex: Pain Points, Accounting Intuition, and Risk Engines](cargo-fundamentals-mechanics.en.md) to walk through 4 simple calculations and failure analyses covering 12-step validation, 120% elastic split allocation, 5-panel yield decisions, and pull-goods revenue rollover.
2. **Understand industry evolution and system boundaries**: Read [3. Air Cargo Digital Evolution and Future Direction](cargo-fundamentals-evolution.en.md) to trace the shift from legacy teletype messages to microservice engines and IATA ONE Record.
3. **Enter the system panorama and hands-on guides**: Jump into [Air Cargo Booking Overview & 7-Stage Navigation](usage-cargo.en.md) and the 4 role-based illustrated tutorials, or dive into [Air Cargo Architecture & Engine Deep Dives](cargo-architecture-three-services.en.md).
