# Master Data & Reference Data Governance Tutorial: Legal Entities, SKUs, Partners, Mappings, and Four Reference Tables

What does the most frustrating daily "data clash" in an enterprise look like? Sales creates "Smart Manufacturing Trading Co., Ltd." in CRM, Procurement creates "Smart Mfg Trading" in SRM, the warehouse calls an item "Sensor Module A", and nobody maintains the chart of accounts in Finance—then at month-end reconciliation or when placing a sales order, the system throws errors and reports refuse to balance.

After reading this tutorial, you will know how to use **Master Data (`master`)** and the **four standalone domain reference data governance pages** to keep cross-module standard master records and domain baseline parameters cleanly aligned—and see firsthand how CRM, SRM, and Procurement data automatically converge into the master data hub.

## Target Roles & Core Capabilities

- **Target Roles**: Master Data Administrator, Finance & Warehouse Reference Data Administrator, Super Administrator (frontline business users directly reference active master records when placing orders or issuing materials without manual maintenance).
- **Workspace Entry**: `My Workspace → Applications → Platform & Governance → Master Data` (supporting enumerations live under `Platform & Governance → Dictionaries & Codes`; the four domain reference tables reside inside Inventory and Finance).

| Core Page / Capability | Data Managed | Problem Solved |
|---|---|---|
| Legal Entities | Independently accounted legal entities and functional currencies (e.g., `LE-PILOT-01` / `CNY`) | Unifies document attribution and general ledger accounting across all business domains; own legal entities automatically sync `INT-*` internal partners |
| SKU Catalog | Cross-module standard SKUs (e.g., `SKU-WIKI-001`) and unit conversions | Eliminates mixed units like "pcs/PCS/ea" via controlled dictionary dropdowns |
| Business Partners | Unified partner profiles, creation wizard pre-deduplication, unified 360 drawer, legal-entity bindings, and orthogonal blacklist | Consolidates dual-role companies, enforces legal-entity three-layer view isolation, and protects PII with masking |
| Partner Review Desk | Centralized approval for partner onboarding (two-stage), sensitive field changes, and finance supplement diffs | Replaces offline email approvals and prevents unauthorized edits to partner names, tax IDs, or bank accounts |
| Partner Governance Policies | Configure approval modes, required documents, and re-approval trigger fields by segment, role, and partner category | Codifies "which changes require re-approval" into executable tenant-level policies |
| Partner Groups | Maintain parent-subsidiary corporate group memberships | Supports group-level Partner 360 views and unified credit pools |
| Source Mappings | Auto-synced CRM / SRM / Procurement mappings, conflict review queue, and batch backfill | Converges cross-service records automatically and adjudicates conflicts without silent overwrites |
| Four Domain Reference Tables | Standalone pages for Warehouses & Locations, Chart of Accounts, Exchange Rates, and Tax Configuration | Eliminates the operational blind spot of tables without UI menus that require direct DB edits |

::: tip Three Governance Boundaries in One Glance
- **Master Data (Platform & Governance → Master Data, 8 pages total)**: Manages core entities shared across multiple microservices—Master Overview, Legal Entities, SKU Catalog, Business Partners, Partner Review Desk, Partner Governance Policies, Partner Groups, and Source Mappings.
- **Dictionaries & Codes (Platform & Governance → Dictionaries & Codes)**: Manages site-wide dropdown enumerations—such as unit of measure `proc_material_unit`, SKU category `md_sku_category`, and asset category `asset_category`.
- **Domain Reference Data (under each business module)**: Manages reference tables tightly bound to a specific domain—Warehouses & Locations (Inventory), Chart of Accounts / Exchange Rates / Tax Configuration / Finance Partners & Terms / FX / Credit Pools (Finance), and Work Center Rates (Manufacturing).
:::

## End-to-End Business Flow

Partner and material changes originating in upstream CRM, SRM, and Procurement are automatically routed via events into the master data hub for mapping convergence, then supplied as unified standard master records across all ERP business domains:

```mermaid
flowchart LR
    CRM["CRM Customer"] -- "Change sync" --> MAP["Source Mapping &<br/>Conflict Check"]
    SRM["SRM Supplier"] -- "Approved" --> MAP
    PROC["Procurement Material"] -- "Material sync" --> MAP
    MAP -- "No conflict" --> HUB["Master Data Hub<br/>Entity / SKU / Partner"]
    MAP -- "Tax/Code conflict" --> REV["Manual Review Queue<br/>Merge, Never Overwrite"]
    HUB --> ERP["Downstream ERP<br/>Sales/Inv/Mfg/Fin/HR"]
```

## 1. Master Overview & Legal Entities

### 1.1 Master Overview

- **Who can do this**: Master Data Administrator or Super Administrator.
- **Where to go**: Workspace "Applications" → "Platform & Governance" → "Master Data" → "Master Overview".

![Master Data overview page: central entry for legal entities, standard SKUs, business partners, and source mappings](../images/en-US/master-overview.png)

From the overview page, use the quick cards or left navigation to jump directly to all 7 governance ledgers—**Legal Entities, SKU Catalog, Business Partners, Partner Review Desk, Partner Governance Policies, Partner Groups, and Source Mappings** (8 pages including Overview).

### 1.2 Maintaining Legal Entities (Auto-Syncs `INT-*` Internal Partners)

- **Goal**: Define independently accounted legal entities and their functional currencies (such as pilot legal entity `LE-PILOT-01` with functional currency `CNY`) for end-to-end reference across Procurement, Inventory, Sales, Manufacturing, Finance, Project, and HR.

![Legal Entity master data ledger: displays LE-PILOT-01 code, name, functional currency, and status](../images/en-US/master-legal-entity.png)

- **How to operate**: Click "New Legal Entity", enter a unique entity code, entity name, and 3-letter functional currency code, then save. After creating an own legal entity, the system automatically creates a corresponding `INT-*` internal partner under Business Partners (used so internal transactions are exempt from external credit freezes). Before disabling an entity, confirm it has no open business documents.

## 2. Standard SKUs & Controlled Dictionary Dropdowns

### 2.1 Creating a Standard SKU (No More Free-Text Chaos)

- **Goal**: Establish a unique standard SKU for goods or materials flowing across modules (such as `SKU-WIKI-001` Precision Sensor Module) and maintain unit conversion relationships.
- **How to operate**: Open "SKU Catalog" and click "New SKU". Notice that both **Base Unit** and **Category Code** are controlled dropdowns reading directly from `proc_material_unit` and `md_sku_category` in "Dictionaries & Codes", preventing mixed entries like "pcs/PCS/ea".

![Standard SKU ledger and creation dialog: Base Unit and Category Code use controlled dictionary dropdowns](../images/en-US/master-sku-dict-select.png)

- **How to recover from failure**: If the required unit or category is not yet in the dropdown, go to "Platform & Governance → Dictionaries & Codes" to add the dictionary item and refresh the cache, then return and select it. Submitting an invalid code format is blocked directly by the server with a clear message.

## 3. Unified Business Partners (Creation Wizard, 360 Drawer, Legal-Entity Bindings & Governance Loop)

### 3.1 Unified Partner Ledger, Creation Wizard & Pre-Deduplication

- **Goal**: When the same company is both your customer and your supplier, maintain a single unified partner master record and automatically pre-check duplicates by Unified Social Credit Code and name before creation so one company never ends up with multiple codes.

![Unified Business Partner master data ledger: displays partner code, name, type, and multi-role tags](../images/en-US/master-partner.png)

- **How to operate**:
  1. In "Business Partners", filter by keyword, role (Customer / Supplier / Internal Partner), approval status, business status, and blacklist marker;
  2. Click "New Partner" to open the **creation wizard (`PartnerCreateWizard`)**: first enter the name and credit code to run **pre-deduplication** (if an existing partner matches, reuse it or append a role directly), then complete basic profile details, legal-entity bindings, and initial bank/contact details; governance policy determines whether it activates immediately or enters two-stage onboarding approval;
  3. **Orthogonal Three States & Rename/Disable Guardrails**: Partners independently track approval status, business status (`ACTIVE`/`SUSPENDED`/`INACTIVE`), and an orthogonal blacklist marker; sensitive changes such as renaming or tax-ID edits are intercepted by governance policies and re-approval guardrails, disabling checks open documents first, and contact details and bank account numbers are automatically masked when the user lacks PII permission.

![Partner creation wizard and pre-deduplication dialog: checks name and Unified Social Credit Code before creation](../images/en-US/master-partner-wizard.png)

### 3.2 Unified Partner 360 Drawer & 5 Sub-Resource Categories

Click "360 View" on a partner row (or click "Open Partner 360" directly from the CRM Customers list or SRM Suppliers list) to open `PartnerOverviewDrawer`, where tabs let you inspect and maintain in one place:
- **Basic Profile & Role Tags** (Customer / Supplier / Internal Partner, credit code, group membership);
- **Legal-Entity Binding View (`md_partner_legal_entity`)**: Controls partner onboarding and activation per legal entity following the SAP BP three-layer view model, isolated by `MasterDataPermissionHandler` legal-entity data permissions;
- **5 Sub-Resource Categories**: Addresses, contacts, bank accounts, qualification certificates, and source mappings, plus historical change diff records.

![Unified Partner 360 drawer: aggregates basic profile, legal-entity bindings, five sub-resource categories, and change diffs](../images/en-US/master-partner-360.png)

### 3.3 Partner Review Desk (`master:partner-review`)

- **Where to go**: Left menu "Partner Review Desk".
- **What it does**: Centrally reviews and processes `partner_onboarding_two_stage` (two-stage partner onboarding: Master Data review → Finance review) and `partner_change_approval` (sensitive field change approval) requests, inspecting before/after values item by item through the field-level diff view (`PartnerFieldDiffViewer`), with support for submit, approve, reject, and withdraw (`CANCEL_CMD`).

![Partner Review Desk: centrally handles two-stage onboarding and sensitive field change approval requests](../images/en-US/master-partner-review.png)

### 3.4 Partner Governance Policies (`master:partner-policy`) & Partner Groups (`master:partner-group`)

- **Partner Governance Policies**: Maintain onboarding approval modes, mandatory fields, and sensitive fields that trigger re-approval by business segment, partner role, and category;
- **Partner Groups**: Create corporate/affiliated groups and add parent and subsidiary partners as members so Finance's "Credit Pools" can share credit limits and risk alerts at the group level.

![Partner Governance Policies configuration page: codifies onboarding and re-approval rules by segment, role, and category](../images/en-US/master-partner-policy.png)

![Partner Groups ledger: maintains parent-subsidiary memberships to support group-level credit control](../images/en-US/master-partner-group.png)

## 4. Source Mapping Auto-Convergence, Manual Import & Conflict Review

### 4.1 Automatic Sync & Conflict Review Queue

Whenever you create a customer in CRM, approve a supplier in SRM, or maintain a material in Procurement, the backend automatically syncs changes to the master data hub via reliable messaging and creates an `ACTIVE` source mapping—**no manual double-entry required**.

In edge cases (for example, a CRM customer and an SRM supplier share a name but have ambiguous tax IDs or codes), the system never silently overwrites existing data. Instead, it routes the record into the `PENDING` queue under "Source Mappings" for a master data administrator to adjudicate and merge manually.

![Source Mappings & Conflict Review page: displays the pending review queue and batch import entry](../images/en-US/master-source-mapping.png)

### 4.2 Manual Batch Import of Source Mappings (One-Click Recovery for Historical Gaps)

- **When to use**: When migrating historical data, or when placing a sales order for a newly created customer whose async sync has not yet finished triggers a `409 Conflict` block and redirects you here in one click.
- **How to operate**: Click "Import Source Mapping" in the top-right corner, select the source domain (`CRM` / `SRM` / `PROCUREMENT`), source type, and source ID (pre-filled automatically when redirected from a Sales 409 dialog), and submit to activate immediately.

![Source Mapping batch import dialog: supports single and batch backfill of cross-module master data bindings](../images/en-US/master-source-mapping-import.png)

## 5. Four Standalone Domain Reference Data Governance Pages

Beyond the master data hub, four core reference tables in the Warehouse and Finance domains also have dedicated governance pages, eliminating the operational blind spot of "tables without menus that require direct DB edits":

### 5.1 Warehouses & Locations (Inventory → Warehouses & Locations)

Maintain physical warehouses under the tenant (such as pilot warehouse `WH-PILOT-01` and East China main warehouse `WH-WIKI-01`). Click "Manage Locations" on any row to view and add subordinate storage locations in the right-hand drawer (such as default location `DEFAULT`, finished goods zone `LOC-A01`, and inspection zone `LOC-QC1`).

![Warehouses & Locations reference data governance page: main table manages warehouse status, right drawer manages locations in real time](../images/en-US/inventory-warehouse-locations.png)

### 5.2 Chart of Accounts (Finance → General Ledger → Chart of Accounts)

Filter the general ledger chart of accounts across the 5 categories—Assets, Liabilities, Equity, Revenue, and Expenses (such as `1002 Bank Deposits`, `1405 Inventory Goods`, and the newly added `1405.WIKI Smart Mfg Finished Goods`)—with controlled creation and enable/disable controls.

![Chart of Accounts reference data governance page: filter GL accounts by type and status and control enable/disable](../images/en-US/finance-account.png)

### 5.3 Exchange Rates (Finance → Treasury & Tax → Exchange Rates)

Register and query foreign currency conversion rate snapshots by ledger (such as `USD → CNY = 7.245000`) for foreign-currency AR invoicing, receipts, and automated FX gain/loss accounting.

![Multi-ledger exchange rate snapshot governance page: filter by ledger and register the latest rate snapshots](../images/en-US/finance-exchange-rate.png)

### 5.4 Tax Configuration (Finance → Treasury & Tax → Tax Configuration)

Query approved and published external tax configuration versions (such as `LE-PILOT-01 / CNY / Output / VAT13 / 0.130000`) and publish new versions under controlled approval credentials.

![External tax configuration version governance page: manage active tax versions by legal entity, currency, and input/output direction](../images/en-US/finance-tax-config.png)

## Under the Hood

- Want to know why customers, suppliers, and materials are not forced into one giant table? Read [Why Hub-and-Spoke Master Data Architecture](mdm-why-hub-and-spoke.en.md) and [Three-Tier Authority Boundaries](mdm-authority-boundaries.en.md).
- Want to see the RocketMQ async sync and `md_sync_inbox` deduplication internals? Read [Hub-and-Spoke Event Convergence Principles](mdm-event-sync-inbox.en.md).
- Continue to the business flow: read the [Sales Management Tutorial](usage-sales.en.md).

<details>
<summary>Verification Environment, Data & Scope Notes</summary>

- All screenshots on this page were captured from a real local Docker `omni-stack` runtime (`1440×900`, light theme, controlled test identity), with traceability evidence in `docs/reference/evidence/erp-wiki-part1.json` and `docs/reference/evidence/partner-mdm-2026.json`.
- Sample data is based on pilot legal entity `LE-PILOT-01` and the demo script (`SKU-WIKI-001`, `WH-WIKI-01`, `1405.WIKI`, `USD→CNY 7.245000`, `VAT13`); actual document numbers and IDs vary by your runtime environment.

</details>
