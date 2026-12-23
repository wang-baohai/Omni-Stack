# Omni-Stack

An enterprise microservices scaffold and full-stack ERP platform built with Spring Boot 4 and Vue 3, providing multi-tenant isolation, RBAC and data scope control, a cloud-console workspace, integrated business domains, and modular preset generation. Source code, engineering facts, a four-language illustrated Wiki, and AI collaboration rules live in one repository.

[简体中文](README.md) · [日本語](README.jp.md) · [한국어](README.kr.md)

## Key Capabilities & Highlights

- **Public Wiki & Cloud-Console Workspace**: Read the four-language Wiki without signing in; the personal workspace uses a 4-view information architecture (action-first overview, domain-grouped app directory and global drawer, lazy-mounted approvals and personal tasks), enforces a 4-card business signal cap, and separates business users from operations dashboards.
- **Multi-Tenancy & Security Foundation**: Tenant isolation, functional RBAC, and row-level data scopes; supports CAPTCHA login, OAuth2/PKCE, device code flow, GitHub/Gitee social login, self-registration, security audit logs, and three-layer XSS defense.
<!-- omni:modules:workflow -->
- **Standalone Workflow Engine**: `omni-workflow` powered by Flowable 8.0.0 for BPMN visual modeling, dual-version publishing, dynamic candidate resolution, approvals, and multi-instance countersigning.
<!-- omni:modules:end -->
<!-- omni:modules:xxl-job -->
- **Dual-Track Distributed Scheduling**: Unified management of system maintenance jobs and personal user jobs via XXL-JOB 3.3.1.
<!-- omni:modules:end -->
<!-- omni:modules:crm -->
- **CRM Sales Pipeline**: Covers leads, customers, contacts, opportunity progression, win conversion, and follow-up activities.
<!-- omni:modules:end -->
<!-- omni:modules:srm,procurement,asset -->
- **SRM → Procurement → Asset Collaboration**: End-to-end supplier onboarding and standalone portal, evaluation and risk monitoring, requisition approvals, RFQ comparison, purchase orders, goods receipt, and fixed-asset ledger, allocation, transfer, and disposal.
<!-- omni:modules:end -->
<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
- **7 Full-Stack ERP Core Domains & Business-Finance Integration**: `omni-master` (Hub-and-Spoke master data authority) connects **Sales, Inventory, Manufacturing, Finance, Project, and HR**. Without cross-database XA locks, it combines synchronous guardrails with Outbox-based idempotent event convergence to close O2C, P2P, M2I, and R2R loops (moving weighted average valuation, document-driven auto-posting, 3-way matching, and period-end closing).
<!-- omni:modules:end -->
- **Reliability & Observability**: Transactional Outbox, idempotent RocketMQ consumption, and dead-letter recovery; optional Prometheus, Grafana, Tempo, Loki, Alloy, and Alertmanager observability stack.
- **Modular Scaffold & AI Harness**: `tools/omni-cli` prunes standalone projects from 6 presets and scaffolds services and CRUD; `AGENTS.md`, `docs/`, and `ai/` maintain concise engineering facts, shared AI skills, and containerized verification workflows.

> **Technology baseline**: Spring Boot 4.0.6 · JDK 25 · Spring Cloud 2025.1.1 · Spring Cloud Alibaba 2025.1.0.0 · Nacos 3.1.1 · MyBatis-Plus 3.5.16 · RocketMQ 5.3.2 · Flowable 8.0.0 · XXL-JOB 3.3.1 · Vue 3 · TypeScript · Vite 8 · Element Plus.

## Quick Start (Docker)

All local applications, middleware dependencies, and the documentation site run inside Docker (standard project name `omni-stack`, fixed default ports):

```bash
# 1. Prepare local environment variables (fill in secrets and Nacos password per docs/docker-deployment.en.md)
cp .env.example .env

# 2. Start the lightweight core platform (auth, base, gateway, and frontend)
docker compose --profile core up -d

# Or start the full repository stack (including workflow, CRM, supply chain, assets, and all 7 ERP services; 16 GiB+ RAM recommended for Docker)
docker compose --profile full up -d
```

- **Main entry point**: `http://localhost:3000` (read the four-language Wiki without signing in; sign in to open the personal workspace).
- **Standalone Wiki site**: `docker compose -f compose.docs.yaml up -d`, then visit `http://localhost:4173`.
- See the [Docker Deployment Guide](docs/docker-deployment.en.md) and [Presets Overview](docs/wiki/presets-overview.en.md) for deployment parameters, health checks, and preset selection.

## Project Structure

| Path | Purpose and entry points |
|---|---|
| `omni-backend/` | Multi-module Maven backend; `omni-backend/pom.xml` aggregates all microservices and 10 shared `omni-common-*` libraries. |
| `omni-frontend/` | Vue 3 + TypeScript application hosting the public Wiki portal, cloud-console workspace, supplier portal, and business admin views. |
| `database/` · `scripts/sql/seed/` | Liquibase migrations live under `database/changelog/`; official seed scripts and assertions are registered in `database/seed/manifest.yaml`. |
| `scaffold/` · `tools/omni-cli/` | `scaffold/catalog/modules.yaml` defines module dependencies, `scaffold/presets/` defines 6 presets, and the CLI generates standalone projects, services, and CRUD. |
| `docker/` · `compose*.yaml` | Dockerfiles live in `docker/`; `compose.yaml` combines `infra`, `apps`, and `observability`, `compose.docs.yaml` serves the Wiki, and `compose.tools.yaml` provides build and verification runners. |
| `observability/` | Optional configuration for metrics, tracing, log collection, dashboards, and alert rules. |
| `docs/` | Engineering reference, design specifications, four-language VitePress Wiki, and the [source code index](docs/reference/source-map.en.md). |
| `AGENTS.md` · `ai/` | Project operating rules and canonical shared AI assets (skills, prompts, knowledge, and tool adapters; see the [AI tools guide](ai/README.en.md)). |
| `.github/workflows/` | GitHub Actions quality gate `quality.yml` (container jobs for backend, frontend, CLI contracts, documentation quality and site build). The workflow file does not establish that it has run or passed on GitHub. |

### Backend Services & Modules

- **Platform Foundation**: `omni-gateway` (unified entry and routing), `omni-auth` (authentication, authorization, and security audit), `omni-base` (dictionaries, jobs, logs, workspace aggregation), `omni-db-migrator` (unified migrations and seeding), and 10 `omni-common-*` shared libraries.
<!-- omni:modules:workflow -->
- **Workflow Engine**: `omni-workflow` (BPMN modeling, publishing, candidate resolution, approvals, and countersigning).
<!-- omni:modules:end -->
<!-- omni:modules:crm -->
- **Customer & Sales Pipeline**: `omni-crm` (leads, customers, contacts, opportunities, and follow-up activities).
<!-- omni:modules:end -->
<!-- omni:modules:srm,procurement,asset -->
- **Supply Chain & Assets**: `omni-srm` (suppliers and standalone portal), `omni-procurement` (end-to-end purchasing), and `omni-asset` (fixed-asset ledger and disposal).
<!-- omni:modules:end -->
<!-- omni:modules:master,inventory,finance,sales,manufacturing,project,hr -->
- **Full-Stack ERP Core Domains**: `omni-master` (master data hub), `omni-sales` (sales quotes and fulfillment), `omni-inventory` (multi-warehouse locations and moving weighted average valuation), `omni-manufacturing` (BOM/MRP and work-order costing), `omni-finance` (general ledger vouchers, 3-way matching, treasury/tax, and period closing), `omni-project` (projects, timesheets, and profitability), and `omni-hr` (employee records, attendance, and payroll handoff).
<!-- omni:modules:end -->

### Presets & Full Wiki

> `core` (minimal core platform) · `workflow` (core + approvals) · `crm` (core + sales pipeline) · `supply-chain` (core + approvals + master/SRM/procurement/asset) · `full` (core + workflow + CRM + supply chain, assets & master data) · `erp-full` (complete 7-domain full-stack ERP combination, exportable as a standalone project via `tools/omni-cli`).

<!-- omni:preset-table:start -->
`core` · `crm` · `erp-full` · `full` · `supply-chain` · `workflow`

[Full Wiki: introduction, illustrated usage, startup, and development](docs/wiki/index.en.md)
<!-- omni:preset-table:end -->

[Apache License 2.0](LICENSE) · © Wang Baohai
