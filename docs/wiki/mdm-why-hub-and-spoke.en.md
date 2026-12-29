# Why CRM Customers, SRM Suppliers, and Materials Cannot Be Forced Into One Table

This article explains the design rationale behind Omni-Stack's Hub-and-Spoke master data architecture, showing why each business domain retains its own entity tables and asynchronously converges into omni-master via events—simultaneously solving cross-system data fragmentation while avoiding permission clashes, lifecycle coupling, and broken modular pruning caused by force-merging tables.

## 1. Why "Merging Into One Mega Table" Hits Three Brick Walls

When architects look at Omni-Stack's database for the first time, they almost always ask: "If CRM already has crm_customer, SRM has srm_supplier, and Procurement has proc_material, why does Master Data also have md_partner and md_sku? Why not just drop the first three tables and let everyone share the master data tables so there is zero dual-writing?"

It sounds wonderfully clean—until you actually try it, and slam into three brick walls within a week: permissions, lifecycles, and modular pruning. Therefore Omni-Stack rejects the "single-DB mega table" in favor of letting each domain keep autonomous tables and row-level scopes, converging automatically via Outbox + RocketMQ events into omni-master (maintaining md_partner, md_sku, and md_source_mapping) for downstream sales, inventory, manufacturing, and finance services to consume by authoritative ID:

```mermaid
flowchart TD
    subgraph BAD["Trap: One Mega Table"]
        ONE["Force-Merged Table<br/>Shared by all domains"] --> P1["Pitfall 1: Scope Clash<br/>Isolation vs. sharing"]
        ONE --> P2["Pitfall 2: Lifecycle<br/>Leads need tax fields"]
        ONE --> P3["Pitfall 3: No Pruning<br/>Domains cannot split"]
    end

    subgraph GOOD["Solution: Hub-and-Spoke"]
        SPOKE["Autonomous Tables<br/>Own row-level scope"] -- "Outbox Events" --> HUB["Master Data Hub<br/>IDs & source mappings"]
        HUB --> DOWN["Downstream Domains<br/>Consume master IDs"]
    end
```

## 2. Three Unavoidable Brick Walls in Microservices

1. Completely Different Row-Level Data Permission (@ServiceDataScope) Models: CRM customers require strict row-level isolation by owner_user_id (sales rep / department); SRM suppliers require isolation by procurement governance ownership while also supporting external supplier portal links; meanwhile in omni-master, the core partner header table md_partner and standard material table md_sku are tenant-wide shared authoritative master tables, while BP-MDM-2026's SAP BP three-layer views (legal-entity bindings md_partner_legal_entity and change requests md_partner_change_request) are strictly isolated by MasterDataPermissionHandler according to authorized legal entities and row-level scope. Jamming three security models of different granularities into one business table inevitably causes permission leakage or query performance collapse.
2. Different Business Lifecycle Cadences: When a salesperson jots down a prospect in CRM, they only have a company name and phone number—no tax ID, invoicing profile, or bank account yet. A unified trading partner identity is only needed when that entity is ready to sign orders, move stock, or post accounting entries.
3. Scaffold Modular Pruning Must Hold: Omni-Stack supports a standalone crm preset (without ERP master data or finance). Keeping crm_customer allows lightweight presets to stay clean and self-contained; when erp-full is enabled, Hub-and-Spoke automatically converges domain entities into omni-master.

::: tip Architectural Trade-off in One Sentence
Each business domain owns its "local context and row-level security," while the Master Data Hub owns the cross-system "single authoritative ID and source mapping." Dual-writing is solved by event-driven automatic convergence—not by collapsing domain tables.
:::

![Unified trading partner master ledger: displays the single authoritative partner code, multi-role tags, and orthogonal statuses converged from CRM/SRM](../images/en-US/master-partner.png)

![Unified partner 360 drawer: aggregates base profile, SAP BP three-layer legal-entity bindings, five child resources, and change diffs in a single view](../images/en-US/master-partner-360.png)

## 3. Hands-On Walkthrough

Want to see what the Master Data Hub and source mappings look like in the real UI? Read the [Master Data & Reference Data Governance Tutorial](usage-master.en.md).
