# Omni-Stack

Omni-Stack is an enterprise microservices scaffold and full-stack business platform built with Spring Boot 4.0.6, JDK 25, and Vue 3. Backend services, the frontend console, database migrations, modular pruning tools, and four-language Wiki documentation are maintained in a single repository, so you can either launch the complete business stack directly or generate an independent deliverable project trimmed to a chosen preset.

[简体中文](README.md) · [日本語](README.jp.md) · [한국어](README.kr.md) · [Open the Full Wiki Home](docs/wiki/index.en.md)

## Platform Overview & Core Capabilities

Open the local home page without signing in to browse the four-language documentation portal. After signing in, you enter the cloud-console workspace, which organizes daily work into four views—Overview, App Directory, My Approvals, and Personal Tasks—while keeping business operations cleanly separated from system operations dashboards.

![Public four-language documentation portal without login](docs/images/en-US/platform-site-home.png)

![Cloud-console personal workspace overview](docs/images/en-US/platform-workspace.png)

At the platform foundation layer, the system provides multi-tenant data isolation, role-based menu permissions, and row-level data scope control. It supports CAPTCHA login, OAuth2 with PKCE single sign-on, device code authorization, third-party social login, self-registration, security auditing, and three-layer XSS defense.

<!-- omni:modules:workflow -->
Approval workflows run in the standalone omni-workflow service powered by Flowable 8.0.0, providing visual BPMN modeling, dual-version publishing, dynamic candidate resolution, and multi-instance countersigning.
<!-- omni:modules:end -->

<!-- omni:modules:xxl-job -->
Distributed scheduling is built on XXL-JOB 3.3.1 with a dual-track model separating system maintenance jobs from personal self-service jobs, supporting both background batch operations and user-managed schedules in the workspace.
<!-- omni:modules:end -->

<!-- omni:modules:crm -->
Customer Relationship Management covers lead follow-up, customer and contact records, opportunity stage progression, and win conversion, supplying customer credit ratings and master data sources to downstream sales and air cargo booking.
<!-- omni:modules:end -->

<!-- omni:modules:srm,procurement,asset -->
Supply chain and asset collaboration connects supplier onboarding, a standalone supplier portal, performance evaluation, purchase requisition approval, RFQ comparison, purchase orders, and goods receipt through to fixed-asset card creation, allocation, transfer, and disposal.
<!-- omni:modules:end -->

<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
Full-stack ERP centers on the omni-master hub to connect sales fulfillment, multi-warehouse locations with moving weighted average costing, BOM/MRP manufacturing execution, general-ledger auto-posting with three-way matching, project timesheet profitability accounting, and HR with three-stage payroll handoff. Cross-service collaboration combines synchronous guardrails with Outbox-based idempotent convergence to avoid the coupling and lock contention of cross-database distributed locks.
<!-- omni:modules:end -->

The Air Cargo Booking domain is formed by three collaborating microservices—flight capacity (omni-flight, port 8115), cargo products and tariffs (omni-pricing, port 8116), and space booking (omni-booking, port 8117)—paired with a standalone agent portal for external freight forwarders. It covers rolling 14-day dynamic scheduling and space pool initialization, 12-step booking validation with live tiered rating, a 5-panel tonnage control approval board and no-AWB allocation splitting, 4-strategy mixed booking changes, CBA preloading plans with IATA FBL/4 export, terminal pull-goods replenishment, and next-day revenue rollover. For step-by-step operations see the [Air Cargo Booking Tutorial](docs/wiki/usage-cargo.en.md); for engine internals and schema design see [Air Cargo Booking Engineering Facts](docs/cargo-booking.en.md).

![Air Cargo five-panel tonnage approval workbench](docs/images/en-US/booking-approve-board.png)

Asynchronous messaging and operational observability rely on Transactional Outbox, idempotent RocketMQ consumption, and dead-letter recovery, with an optional observability stack combining Prometheus, Grafana, Tempo, Loki, Alloy, and Alertmanager. Project pruning and code generation are handled by tools/omni-cli, which outputs standalone projects from six presets.

Technology baseline: Spring Boot 4.0.6, JDK 25, Spring Cloud 2025.1.1, Spring Cloud Alibaba 2025.1.0.0, Nacos 3.1.1, MyBatis-Plus 3.5.16, RocketMQ 5.3.2, Flowable 8.0.0, XXL-JOB 3.3.1, Vue 3, TypeScript, Vite 8, and Element Plus.

## Quick Start (Docker)

Local development, application services, and the documentation site all run in Docker containers with the fixed project name omni-stack and fixed default ports:

```bash
# 1. Prepare local environment variables (fill in private secrets and Nacos password per docs/docker-deployment.en.md)
cp .env.example .env

# 2. Start the core platform (auth, base, gateway, and frontend only)
docker compose --profile core up -d

# Or start the full business stack (including workflow, CRM, supply chain/assets, ERP, and Air Cargo; 16 GiB+ RAM recommended for Docker)
docker compose --profile full up -d
```

Once the full stack starts, 25 infrastructure and microservice containers run healthily in local Docker as shown below:

![Local Docker full-stack container health evidence](docs/images/en-US/evidence-docker-compose-ps.png)

- Console and built-in documentation entry: `http://localhost:3000` (read the four-language Wiki without signing in; sign in to open the workspace).
- Standalone static documentation site: run docker compose -f compose.docs.yaml up -d and visit `http://localhost:4173`.
- For environment variables, health checks, and preset comparisons, see the [Docker Deployment Guide](docs/docker-deployment.en.md) and [Presets Overview & Trade-offs](docs/wiki/presets-overview.en.md).

## Project Directory Structure

| Directory | Responsibilities |
|---|---|
| omni-backend/ | Multi-module Maven backend containing 18 business microservices, a unified database migrator, and 10 shared common libraries. |
| omni-frontend/ | Vue 3 and TypeScript single application hosting the public documentation portal, cloud-console workspace, supplier portal, and agent portal. |
| database/ and scripts/sql/seed/ | Liquibase incremental database migration changelogs, official seed data, and integrity verification assertions. |
| scaffold/ and tools/omni-cli/ | Module dependency catalog, six preset definitions, and the CLI for project pruning and code generation. |
| docker/ and compose*.yaml | Container image definitions and local orchestration files for applications, build tools, and the documentation site. |
| observability/ | Optional configuration for metrics collection, distributed tracing, log aggregation, and alerting rules. |
| docs/ | Engineering facts, design baselines, four-language VitePress Wiki, and the [Source Entry Index](docs/reference/source-map.en.md). |
| AGENTS.md and ai/ | Project collaboration rules and shared AI skills, prompts, and tool adapters; see the [AI Tools Guide](ai/README.en.md). |
| .github/workflows/ | Continuous integration quality gate workflows validating backend, frontend, scaffold, and documentation site builds in containers. |

### Backend Microservice Layout

- Platform Foundation: omni-gateway handles unified routing and security boundaries, omni-auth handles authentication, authorization, and auditing, omni-base handles dictionaries, scheduled jobs, logs, and workspace aggregation, and omni-db-migrator runs unified migrations and initialization, backed by 10 shared common libraries.
<!-- omni:modules:workflow -->
- Workflow Engine: omni-workflow provides visual BPMN modeling, dual-version publishing, dynamic candidate resolution, and multi-instance countersigning.
<!-- omni:modules:end -->
<!-- omni:modules:crm -->
- Customer & Sales Pipeline: omni-crm manages leads, customers, contacts, opportunities, and follow-up activities.
<!-- omni:modules:end -->
<!-- omni:modules:srm,procurement,asset -->
- Supply Chain & Assets: omni-srm handles supplier governance and the supplier portal, omni-procurement covers end-to-end purchasing, and omni-asset manages the fixed-asset ledger and disposal.
<!-- omni:modules:end -->
<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
- Full-Stack ERP Core Domains: omni-master serves as the master data hub coordinating six business services—omni-sales, omni-inventory, omni-manufacturing, omni-finance, omni-project, and omni-hr.
<!-- omni:modules:end -->
- Air Cargo Booking Domain: omni-flight (port 8115, airports, routes, and dynamic schedules), omni-pricing (port 8116, cargo products, tiered tariffs, and AWB stock ranges), and omni-booking (port 8117, space pools, booking validation, approval board, splitting, changes, CBA messages, pull-goods replenishment, and the agent portal).

### Preset Combinations & Full Documentation

The repository ships with six presets: core keeps only the platform foundation, workflow adds approval workflows, crm adds the sales pipeline, supply-chain covers master data and supply-chain/asset domains, full combines the main collaborative domains, and erp-full enables all seven ERP business domains. Any preset can be exported into an independent project via tools/omni-cli.

<!-- omni:preset-table:start -->
`core` · `crm` · `erp-full` · `full` · `supply-chain` · `workflow`

[Full Wiki: introduction, illustrated usage, startup, and development](docs/wiki/index.en.md)
<!-- omni:preset-table:end -->

[Apache License 2.0](LICENSE) · © Wang Baohai
