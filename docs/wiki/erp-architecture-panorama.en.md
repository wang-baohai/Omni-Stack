# How One Order Moves Seven Microservices: The Cross-Module ERP Business-Finance Panorama

This article breaks down how Omni-Stack's microservice ERP coordinates 7 independent database services under the constraint of **no cross-database XA distributed transactions**, using a "synchronous front-line guards + asynchronous event convergence" architecture to eliminate overselling, lost orders, reconciliation drift, and untraceable changes from sales order placement through month-end financial closing.

## 1. Core Context and Cross-Module End-to-End View

The moment a salesperson clicks "Confirm Order" on screen, the system does far more than insert one row into `sal_order`. In a real enterprise ERP, that single click is the first domino in a chain that triggers **master data validation, inventory reservation and deduction, manufacturing MRP shortage calculation, procurement replenishment and goods receipt, automatic AR/revenue/COGS voucher posting in finance, bank statement reconciliation, and all the way to month-end closing and the three major financial statements**.

In a monolithic database, you could wrap all of this inside one giant `@Transactional`; in a microservices architecture, the 7 ERP services each own an independent database (`omni_master`, `omni_inventory`, `omni_finance`, `omni_sales`, `omni_manufacturing`, `omni_project`, `omni_hr`) with **no cross-database XA distributed locks**. Omni-Stack cleanly splits calls into two tracks—"synchronous strong validation" and "asynchronous reliable events"—as shown below:

```mermaid
sequenceDiagram
    participant CRM as CRM/Sales (sales)
    participant MDM as Master (master)
    participant INV as Inventory (inv)
    participant MFG as Mfg (mfg)
    participant FIN as Finance (finance)

    CRM->>MDM: Sync resolve Customer/SKU (409 if missing)
    CRM->>INV: Ship order (unique sourceActionId)
    INV-->>INV: Row-lock check (no negative + avg cost)
    INV->>FIN: Outbox event → Post COGS voucher
    CRM->>FIN: Outbox event → Post AR & Revenue voucher
    CRM->>MFG: MRP net demand + in-transit → Release WO
```

## 2. Intuitive Traps vs. Engineering Solutions: Four Iron Laws of Microservice ERP

| Intuitive Approach (Pitfall Trap) | Real Production Incident | Omni-Stack's Engineering Solution |
|---|---|---|
| Storing amounts in `double`, sending Snowflake IDs as JS `number` | `0.1 + 0.2 = 0.30000000000000004` causes a 1-cent trial balance discrepancy at month-end; 19-digit Snowflake IDs lose precision in the frontend and turn into wrong order IDs | All database columns use `DECIMAL`, **all monetary amounts, quantities, and Snowflake IDs are transmitted as decimal strings in JSON APIs**, and the backend uses `BigDecimal` end-to-end |
| Chaining synchronous RPCs across 5 service databases | A 2-second downstream finance hiccup causes sales order timeout; retrying deducts inventory twice | Synchronous calls are reserved strictly for **strong pre-conditions** (e.g., master data mapping lookup, available inventory deduction); cross-service accounting and convergence always use **Transactional Outbox + RocketMQ + unique `sourceActionId` idempotent consumption** |
| Directly running `UPDATE` on original stock or vouchers when fixing document errors | Auditors cannot trace who altered the books, and historical report numbers drift every day | Inventory and finance enforce **Append-Only immutable movements/vouchers**: corrections must issue a new reverse return movement or red-ink reversal voucher |
| Letting each service maintain its own isolated partner and material tables | Sales and procurement use different names for the same entity; month-end consolidation relies on manual Excel VLOOKUPs | **Hub-and-Spoke Master Data Center (`omni-master`)** maintains the single authoritative mapping while each domain keeps its own row-level permission tables |

::: tip The Soul of ERP Architecture in One Sentence
**Synchronous calls guard the front line ("Does the mapping exist? Is there enough stock?"), asynchronous events handle the echo ("Post vouchers, roll up costs, sync master records"), and a unique `sourceActionId` guarantees that replaying any step a hundred times produces the exact same result.**
:::

## 3. Hands-On Walkthrough

Want to see every step of this panoramic architecture running live in the UI? Start from the [Master Data & Reference Data Governance Tutorial](usage-master.en.md), and follow the flow through [Sales](usage-sales.en.md) → [Inventory](usage-inventory.en.md) → [Manufacturing](usage-manufacturing.en.md) → [Finance & Month-End Closing](usage-finance.en.md).
