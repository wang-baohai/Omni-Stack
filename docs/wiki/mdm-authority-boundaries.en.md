# Three-Tier Authority Boundaries: Master Data, Controlled Dictionaries, and Domain Reference Data

This article sets out the three-tier authority boundary model for foundational data (Core Master Data, Controlled Enum Dictionaries, and Domain Reference Data) established in Omni-Stack's MDM-GOV-2026, helping engineering and architecture teams place any new configuration table with certainty while eliminating overlapping menus, unmanaged ghost tables, and broken reporting caused by free-text inputs.

## 1. Why Clear Three-Tier Boundaries for Foundational Data Matter

In day-to-day development, one of the most frequent team debates is: "I just added a new configuration table—should it live in omni-master, in omni-base dictionaries, or stay inside my own business microservice?"

Without a crisp layering rule, naming collisions quickly emerge (for example, base was historically called "Basic Data" even though it only held a single dictionary menu, while master was stuffed under "HR & Master Data"), or reference tables exist in the database without any frontend governance UI. To eliminate ambiguity, Omni-Stack strictly partitions all foundational data into three top-down authority tiers:

```mermaid
flowchart TB
    L1["Tier 1: Core Master Data<br/>Shared across domains"]
    L2["Tier 2: Controlled Dicts<br/>Site-wide codes & enums"]
    L3["Tier 3: Domain Ref Data<br/>Single-domain rules"]
    L1 --- L2 --- L3
```

## 2. One Table for 100% Accurate Placement Decisions

| Decision Dimension | Master Data Hub (omni-master) | Dictionaries & Codes (omni-base) | Domain Microservice (Dedicated Menu) |
|---|---|---|---|
| Consumed by how many microservices | Core entities shared across 3 or more business domains | Dropdown enums used across any form site-wide | Tightly bound to accounting or operational rules of 1 core domain |
| Data structure shape | Rich attributes, multi-role flags, versioning, and cross-system mappings | Lightweight code + label + sort + i18n key-value pairs | Domain-specific columns (e.g., ledger ID, tax effective window, location hierarchy) |
| Typical examples | Legal entity md_legal_entity, standard md_sku (with UOM conversions), unified partner md_partner plus legal-entity bindings / change requests / governance policies / partner groups, source mappings | Unit proc_material_unit, SKU category md_sku_category, asset category asset_category, supplier category srm_supplier_category | Warehouses & locations inv_warehouse/inv_location, accounts fin_account, exchange rates & partner FX rates fin_exchange_rate/fin_partner_fx_rate, payment terms & credit pools fin_partner_settlement_rule/`fin_credit_*`, tax config fin_tax_configuration, work center rates manufacturing_work_center_rate, SRM risk indicators |
| Navigation entry | Platform & Governance → Master Data | Platform & Governance → Dictionaries & Codes | Dedicated sidebar menu under the owning business module |

::: warning Why Converge asset_category and md_sku_category Into Controlled Dictionaries?
Historically, asset categories and SKU units/categories were free-text `<el-input>` fields, causing the same "Desktop PC" to be entered four ways (PC, pc, 台式机, DESKTOP), completely breaking rollup reports. After converging them to controlled `<el-select>` dropdowns plus backend uppercase regex validation, the frontend enforces clean input while still rendering legacy non-standard values read-only for a zero-breakage migration.
:::

![Tier 1 core master data in action: standard SKU form constrains unit of measure and category code via Tier 2 controlled dictionary dropdowns](../images/en-US/master-sku-dict-select.png)

![Tier 3 domain reference data in action: finance chart of accounts is maintained and toggled independently within its owning business module](../images/en-US/finance-account.png)

## 3. Hands-On Walkthrough

To inspect screenshots of Dictionaries & Codes, the Master Data Hub, and the 4 newly added domain reference data governance pages, read the [Master Data & Reference Data Governance Tutorial](usage-master.en.md).
