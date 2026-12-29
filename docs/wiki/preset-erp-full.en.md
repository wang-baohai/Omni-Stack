# The erp-full Preset: All 7 ERP Business Domains & Complete Platform Capabilities

> In one sentence: erp-full is Omni-Stack's complete combination for full-stack enterprise ERP scenarios. Building on the full preset (core platform, workflow, CRM, SRM, procurement, asset, and master data), it brings up Inventory, Finance, Sales, Manufacturing, Project Management, and HR all at once, connecting the end-to-end "Master Data Governance → Sales/Supply/Production Chain → General Ledger & Period Close" loop.

## Who It Is For

- Enterprises or teams that need to run complete end-to-end O2C (Order to Cash), P2P (Procure to Pay), M2I (Manufacture to Inventory), and R2R (Auto-Posting & Period Close) loops.
- Architects and implementation consultants validating cross-domain master data synchronization (materials, business partners, warehouses, GL accounts, legal entities) and multi-tenant data permission isolation in a single environment.
- Developers who want to experience all 5 business domains, 16 applications, and the 4-view personal workspace cloud console.

::: warning When should you NOT choose erp-full?
If your host has less than 16 GiB of available memory, or you only want to verify login, RBAC, and workflow first, prefer the [core preset](preset-core.en.md) or [workflow preset](preset-workflow.en.md). If you only need supply chain (SRM/procurement/asset) without manufacturing, finance, and HR, the [supply-chain preset](preset-supply-chain.en.md) or [full preset](preset-full.en.md) is lighter.
:::

## From 15 Explicit Modules to 21 Closure Modules

scaffold/presets/erp-full.yaml declares 15 explicit modules:

```text
crm, asset, master, inventory, finance, sales, manufacturing, project, hr, gateway, mysql, redis, nacos, rocketmq, xxl-job
```

After dependency resolution against scaffold/catalog/modules.yaml, the actual closure contains 21 modules:

```text
platform, auth, base, workflow, crm, srm, master, procurement, asset, nacos, xxl-job, gateway, mysql, redis, rocketmq, inventory, finance, sales, manufacturing, project, hr
```

The dependency topology at a glance:

```mermaid
flowchart LR
    CORE["Foundation<br/>auth · base · gateway"] --> MDM["master (8108)<br/>Master Data Hub"]
    CORE --> WF["workflow (8103)<br/>Approval Engine"]
    CORE --> CRM["crm (8104)<br/>Customers & Deals"]
    MDM --> SALES["sales (8111)"]
    CRM --> SALES
    MDM --> INV["inventory (8109)"]
    SALES --> INV
    MDM --> PROC["srm / procurement / asset<br/>(8105–8107)"]
    MDM --> MFG["manufacturing (8112)"]
    PROC --> MFG
    INV --> MFG
    MDM --> FIN["finance (8110)"]
    WF --> HR["hr (8114)"]
    CORE --> PROJ["project (8113)"]
    SALES --> FIN
    INV --> FIN
    PROC --> FIN
```

## Actual Services and Ports Overview

The 21 closure modules correspond to 23 Compose services (15 backend microservices, 1 frontend, 1 one-shot migrator omni-db-migrator, and 6 infrastructure containers). Backend containers listen on internal port 8080, with default host-mapped ports listed below (browsers access everything through frontend `http://localhost:3000` via omni-gateway):

| Service | Source Module | Default Host Port | Core Responsibilities |
| --- | --- | --- | --- |
| omni-db-migrator | platform | — (one-shot exit) | Liquibase schema migrations and seed initialization for 16 database targets |
| omni-frontend | platform | 3000 | Vue 3 cloud console workspace and full-module UI |
| omni-auth / omni-base / omni-gateway | auth / base / gateway | 8100 / 8101 / 8102 | Authentication & authorization, RBAC, dictionaries, unified gateway |
| omni-workflow | workflow | 8103 | Flowable BPMN approval runtime |
| omni-crm / omni-srm | crm / srm | 8104 / 8105 | Customer sales pipeline and supplier portal |
| omni-procurement / omni-asset | procurement / asset | 8106 / 8107 | End-to-end procurement and fixed asset ledger |
| omni-master | master | 8108 | Master data governance (legal entities, materials, partners, warehouses, accounts, currencies/tax) |
| omni-inventory | inventory | 8109 | Multi-warehouse/location inventory, inbound/outbound documents, moving-average costing & stocktaking |
| omni-finance | finance | 8110 | Vouchers & GL, AR/AP, bank reconciliation, auto-posting & period close |
| omni-sales | sales | 8111 | Sales quotations, sales orders, outbound shipment & AR integration |
| omni-manufacturing | manufacturing | 8112 | BOM, work centers, MRP calculation & shop-floor production work orders |
| omni-project | project | 8113 | Project initiation, WBS task breakdown, timesheets & budget control |
| omni-hr | hr | 8114 | Employee profiles, org/positions, attendance/shifts & payroll calculation |
| Infrastructure stack | mysql / redis / nacos / rocketmq / xxl-job | 3306 / 6379 / 8848 / 19876 / 18080 | Storage, cache, discovery/config, reliable messaging (namesrv+broker) & distributed scheduling |

Each business service is deployed with its own isolated database, and MigrationTargetCatalog centrally manages all database targets and the Transactional Outbox integration topology:

![Database targets and Outbox service topology in MigrationTargetCatalog](../images/en-US/evidence-erp-outbox-topology.png)

## Benefits and Resource Budget

- Resource hints: Summing resourceHints in scaffold/catalog/modules.yaml, erp-full has a minimum memory hint of 10880 MB and a recommended memory hint of 17152 MB (see [Preset Dependency Matrix](../preset-dependency-matrix.en.md)). In practice, allocate at least 16–20 GiB of memory to Docker Desktop.
- Core benefits: All 7 full-stack ERP services share one tenant isolation layer, data permission engine, Transactional Outbox reliable messaging mechanism, and master data hub, enabling out-of-the-box end-to-end business-finance closed loops.

## Starting and Verifying in Docker

All services and tools run inside containers—never start backend or frontend dev servers directly on the host:

```bash
# 1. Start all 7 full-stack ERP services (ensure .env has private passwords and secrets configured per docs/docker-deployment.md)
docker compose --profile erp-full up -d

# 2. Or start the source subset via the repository CLI using the erp-full preset
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- dev up --preset erp-full --project-name omni-stack

# 3. Check health status of all services
docker compose ps
```

Once all containers are ready, docker compose ps reports all full-stack application and infrastructure containers as healthy, as shown below:

![Full-stack Docker Compose service health check output](../images/en-US/evidence-docker-compose-ps.png)

::: tip Next Steps
- Want to walk through all 7 ERP modules end to end with screenshots? Jump straight to [Master Data Governance Tutorial](usage-master.en.md) → [Sales](usage-sales.en.md) → [Inventory](usage-inventory.en.md) → [Manufacturing](usage-manufacturing.en.md) → [Finance](usage-finance.en.md) → [Project](usage-project.en.md) → [HR](usage-hr.en.md).
- Want to understand the underlying business-finance integration architecture? Read [Full-Stack ERP Business-Finance Integration Architecture Panorama](erp-architecture-panorama.en.md).
:::
