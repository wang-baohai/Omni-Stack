# Omni-Stack Documentation

Welcome to the official Omni-Stack Wiki. The documentation is organized into **14 top-level menus** flowing naturally from first-run orientation to deep architectural mastery: start with a single **Project overview** menu (platform highlights, presets, and Docker deployment), jump straight into **Illustrated feature tutorials** (zero-barrier concepts and real screenshots explaining why each feature exists, what it does, and which pain point it solves), and then explore **12 specialized deep-dive topics** in dependency order from platform foundations to ERP and Air Cargo.

[简体中文](index.md) · [日本語](index.jp.md) · [한국어](index.kr.md) · [Project overview (README)](../../README.en.md)

![Cloud console workspace overview and application catalog](../images/en-US/platform-workspace.png)

## Quick Entry by Role

| Reading Goal | Recommended Starting Path |
|---|---|
| First run & local startup | [Project overview (README)](../../README.en.md) -> [Presets overview](presets-overview.en.md) -> [Docker deployment guide](../docker-deployment.en.md) |
| Business consultants & hands-on walkthroughs | [Platform & workspace](usage-platform.en.md) -> [CRM](usage-crm.en.md) / [SRM portal](usage-srm.en.md) / [Procurement](usage-procurement.en.md) / [Assets](usage-asset.en.md) -> [Air cargo tutorials (5 chapters)](usage-cargo.en.md) -> [ERP feature tutorials (7 chapters)](usage-master.en.md) |
| Architects & platform engineers | [Master data (MDM)](mdm-why-hub-and-spoke.en.md) -> [Auth & cloud console](authentication-principles.en.md) -> [Multi-tenancy](tenancy-principles.en.md) -> [Workflow engine](workflow-principles.en.md) -> [Reliable async messaging](mq-principles.en.md) -> [Distributed jobs](distributed-jobs-principles.en.md) -> [Unified logging](logging-principles.en.md) -> [Observability](observability-principles.en.md) -> [Common capabilities](common-core.en.md) |
| AI engineering & industry domains | [Harness, AI & engineering facts](harness-what-and-why.en.md) -> [System architecture](../architecture.en.md) -> [ERP deep-dive](erp-fundamentals-basics.en.md) -> [Air cargo deep-dive](cargo-fundamentals-basics.en.md) |

> Screenshots and sample record numbers across tutorials were captured from a live local Docker environment for illustration; actual IDs and data depend on your own deployment.

## 14 Top-Level Menu Map

| # | Top-Level Menu | Direct Entry | Focus & Scope |
|---:|---|---|---|
| 1 | Project overview | [README](../../README.en.md) · [Presets](presets-overview.en.md) · [Docker deployment](../docker-deployment.en.md) | Single onboarding menu: platform identity, six presets, and local Docker deployment |
| 2 | Illustrated feature tutorials | [Platform & workspace](usage-platform.en.md) · [Air cargo](usage-cargo.en.md) · [Master & ERP](usage-master.en.md) | Directly follows Project overview: beginner concepts + real UI screenshots showing why features exist, what they do, and what problems they solve |
| 3 | Topic 1: Master data (MDM) | [Why Hub-and-Spoke MDM](mdm-why-hub-and-spoke.en.md) | Partner/SKU/legal-entity/reference governance, three authority boundaries, Outbox+Inbox sync, and drift guardrails |
| 4 | Topic 2: Auth & cloud console | [AuthN & AuthZ basics](authentication-principles.en.md) · [4-view workspace IA](workspace-ia-evolution.en.md) | OAuth2/PKCE/SSO/social/portal authentication unified with cloud console IA and RBAC governance |
| 5 | Topic 3: Multi-tenancy & data isolation | [Multi-tenancy basics](tenancy-principles.en.md) | Shared-schema tenancy, `TenantLine` interception, row-level data scopes, and async/job tenant boundaries |
| 6 | Topic 4: Approval workflow engine | [Workflow basics](workflow-principles.en.md) | Flowable internals, dual-version publishing, candidate resolution, countersigning, and async callbacks |
| 7 | Topic 5: Reliable async messaging | [Reliable async messaging](mq-principles.en.md) | Transactional Outbox, RocketMQ relay, exponential backoff, idempotent consumption, and dead-letter recovery |
| 8 | Topic 6: Distributed scheduled jobs | [Distributed job basics](distributed-jobs-principles.en.md) | XXL-JOB architecture, system vs. user dual tracks, recovery, and custom job extensions |
| 9 | Topic 7: Unified logging | [Runtime, oper & audit logs](logging-principles.en.md) | Three-track log governance, ECS collection pipeline, OperLog diff/masking, and troubleshooting |
| 10 | Topic 8: Observability & alerting | [Observability basics](observability-principles.en.md) | Metrics/traces/logs stack, W3C trace correlation, 10 dashboards, alerting rules, and SLO targets |
| 11 | Topic 9: Common capabilities | [common-core contracts & SPI](common-core.en.md) | Ten shared libraries, Servlet vs. WebFlux boundaries, and auto-configuration SPIs |
| 12 | Topic 10: Harness, AI & engineering facts | [Harness engineering](harness-what-and-why.en.md) · [System architecture](../architecture.en.md) · [API contract](../api-contract.en.md) | Harness + AI methodology, scaffold extension, and all authoritative platform & domain engineering facts |
| 13 | Topic 11: ERP deep-dive | [ERP basics](erp-fundamentals-basics.en.md) · [ERP panorama](erp-architecture-panorama.en.md) | From four-flow fundamentals to integrated business-finance loops across sales, inventory, manufacturing, finance, projects, and HR |
| 14 | Topic 12: Air cargo deep-dive | [Air cargo basics](cargo-fundamentals-basics.en.md) · [3 services & pricing](cargo-architecture-three-services.en.md) | Dynamic schedules, 12-step validation & pricing engine v2, 5-panel approval & 120% split, CBA FBL/4, and pull-goods |

## Repository Directory Responsibilities

| Directory | Scope | When to Inspect |
|---|---|---|
| omni-backend/ | Spring Boot microservices and ten shared common libraries | Backend implementation, auth, multi-tenancy, workflow, and business domains |
| omni-frontend/ | Vue 3 single-page app (portal, cloud console workspace, and domain UIs) | Components, route permissions, workspace IA, and frontend tests |
| scaffold/ | Single source of truth for module dependencies and six presets | Selecting/pruning presets and auditing module dependencies |
| database/ | Liquibase incremental migrations and seed verification manifests | Checking schema evolution, official seeds, and migration history |
| docker/ & compose*.yaml | App, build-tool, and documentation container definitions | Local startup, container builds, and deployment troubleshooting |
| docs/ | Engineering truth docs, design baselines, 4-locale Wiki, and quality gates | Checking contracts, reading tutorials, and verifying translation parity |
| ai/ | Canonical shared AI asset sources and tool adapters | Using or maintaining skills, prompts, and knowledge workflows |
| tools/ | `omni-cli` pruning CLI, preset generators, and doc quality validators | Generating standalone presets or running repository quality gates |
| observability/ | Metrics, tracing, log collection, and alerting configs | Configuring and debugging the local observability stack |
| scripts/ | Official SQL seeds, controlled screenshot fixtures, and ops scripts | Seeding demo data or running verification fixtures |

## Repository Maintenance Baseline

- Single source of truth: [GitHub](https://github.com/wang-baohai/Omni-Stack) is the primary remote, mirrored to [Gitee](https://gitee.com/wang-baohai/Omni-Stack). All Wiki pages project directly from `docs/`.
- Four-locale governance: Simplified Chinese is the canonical source; review status across English, Japanese, and Korean is tracked in [docs-manifest.yaml](../docs-manifest.yaml).
- Exact contracts: For system boundaries, payload schemas, and request traces, consult [System architecture](../architecture.en.md), [Core flows](../core-flows.en.md), and [API contract](../api-contract.en.md).
