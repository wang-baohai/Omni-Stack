# Omni-Stack documentation

Welcome to the official Omni-Stack Wiki. Documentation is organized into **5 channels**: **Getting started** (positioning, presets, and Docker deployment) → **Tutorials** (12 full-stack illustrated walkthroughs) → **Architecture** (ERP business-finance loops, MDM, workspace IA, and platform internals) → **Development** (Harness methodology and scaffold extension) → **Reference** (system boundaries, contracts, and domain rules).

[简体中文](index.md) · [日本語](index.jp.md) · [한국어](index.kr.md) · [Project overview and highlights](../../README.en.md)

## Quick paths by role

| Your goal | Recommended path |
|---|---|
| **First try / local startup** | [Project overview](../../README.en.md) → [Presets overview](presets-overview.en.md) → [Quick preset selection](../preset-quick-selection.en.md) → [Docker deployment guide](../docker-deployment.en.md) |
| **Business consultant / product tour** | [Platform & workspace](usage-platform.en.md) → [CRM](usage-crm.en.md) / [SRM portal](usage-srm.en.md) / [Procurement](usage-procurement.en.md) / [Assets](usage-asset.en.md) → [Master data](usage-master.en.md) → [Sales](usage-sales.en.md) → [Inventory](usage-inventory.en.md) → [Manufacturing](usage-manufacturing.en.md) → [Finance closing](usage-finance.en.md) → [Project management](usage-project.en.md) / [HR](usage-hr.en.md) |
| **Architect / deep evaluation** | [ERP panorama](erp-architecture-panorama.en.md) → [Master data governance (MDM)](mdm-why-hub-and-spoke.en.md) → [Cloud console workspace IA](workspace-ia-evolution.en.md) → [Auth](authentication-principles.en.md) / [Multi-tenancy](tenancy-principles.en.md) / [Workflow](workflow-principles.en.md) |
| **Developer / AI-assisted customization** | [What Harness is & why](harness-what-and-why.en.md) → [Customization walkthrough](harness-secondary-development.en.md) → [Scaffold development](../guides/scaffold-development.en.md) → [System architecture](../architecture.en.md) & [API contract](../api-contract.en.md) |

> Screenshots and document numbers in tutorials come from real containerized runs for illustration; use the IDs returned by your own environment.

## Five-channel roadmap

| Channel | Entry points | What you will find |
|---|---|---|
| **1. Getting started** | [Overview](../../README.en.md) · [Presets & Docker](presets-overview.en.md) | Positioning, tech baseline, 6 presets (`core`–`erp-full`), [dependency matrix](../preset-dependency-matrix.en.md), and [Docker deployment](../docker-deployment.en.md) |
| **2. Tutorials** | [Illustrated feature tutorials](usage-platform.en.md) | 12 real-screenshot tutorials grouped into 4 areas (Platform & workspace / CRM, supply chain & assets / Core ERP / Projects & HR) |
| **3. Architecture (Business)** | [ERP integration](erp-architecture-panorama.en.md) · [MDM](mdm-why-hub-and-spoke.en.md) · [Workspace IA](workspace-ia-evolution.en.md) | Non-XA business-finance loops, moving weighted average costing, auto-posting & close, Hub-and-Spoke MDM, 4-view workspace & 4-card cap |
| **3. Architecture (Platform)** | [Auth](authentication-principles.en.md) · [Tenancy](tenancy-principles.en.md) · [Workflow](workflow-principles.en.md) · [MQ](mq-principles.en.md) · [Jobs](distributed-jobs-principles.en.md) · [Logs](logging-principles.en.md) · [Observability](observability-principles.en.md) · [Common libs](common-core.en.md) | First-principles to source-code walkthroughs covering security, isolation, Flowable, Outbox, XXL-JOB, logging, observability, and 10 shared libs |
| **4. Development** | [Harness & customization](harness-what-and-why.en.md) | Harness concepts and practices, end-to-end customization walkthrough, [scaffold service/CRUD generation](../guides/scaffold-development.en.md), and AI workflows |
| **5. Reference** | [Platform facts](../architecture.en.md) · [Domain facts](../crm.en.md) | Authoritative lookup reference: system boundaries, API contract, backend/frontend patterns, observability baseline, and CRM/SRM/Procurement/Asset plus the 7 ERP service facts |

## Repository directory responsibilities

| Directory | Responsibility | When to enter |
|---|---|---|
| `omni-backend/` | Spring Boot microservices and 10 `omni-common-*` shared libraries | Backend implementation, auth, tenancy, workflow, and full-stack ERP domains |
| `omni-frontend/` | Vue 3 single app (public Wiki portal, workspace, admin console, supplier portal) | UI, routing, permissions, workspace IA, and frontend tests |
| `scaffold/` | Single source of truth for the module catalog and six presets | Choosing or trimming a preset, confirming module dependency closures |
| `database/` | Liquibase migrations and seed assertion manifest | Checking schema, official seeds, and migration state |
| `docker/` · `compose*.yaml` | Image builds and local orchestration for apps, tools, and docs | Local startup, containerized builds, or deployment troubleshooting |
| `docs/` | Engineering facts, design baselines, four-language Wiki, and quality scripts | Checking contracts, reading tutorials, and verifying i18n release status |
| `ai/` | Canonical shared AI assets and tool adapters | Using or maintaining Skill / Prompt / Knowledge workflows |
| `tools/` | `omni-cli`, preset generation, documentation and quality scripts | Generating standalone preset projects or running quality gates |
| `observability/` | Metrics, tracing, logging, and alerting configurations | Setting up and debugging the local observability stack |
| `scripts/` | Official SQL seeds, controlled fixtures, and ops scripts | Initializing data or running controlled verification fixtures |

## Repository relationships & engineering reference

- **Remotes & single source of truth**: Source code uses [GitHub](https://github.com/wang-baohai/Omni-Stack) as `origin` and [Gitee](https://gitee.com/wang-baohai/Omni-Stack) as the `gitee` sync remote. Wiki content is generated directly from `docs/` in this repository with no duplicate copy.
- **Four-language review baseline**: Chinese is the canonical baseline; translation review status follows [docs-manifest.yaml](../docs-manifest.yaml). A successful site build does not substitute for translation review.
- **Exact contract lookup**: Refer to [System architecture](../architecture.en.md), [Core flows](../core-flows.en.md), and the [API contract](../api-contract.en.md) for authoritative boundaries, request traces, and API formats.
