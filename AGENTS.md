# AGENTS.md

## Project Identity

Omni-Stack is a microservices scaffolding platform built with Spring Boot 4 + Vue 3, organized as a monorepo with a Maven multi-module backend and a standalone npm frontend.

| Layer       | Technology                                  | Version        |
|-------------|---------------------------------------------|----------------|
| JDK         | OpenJDK                                     | 25             |
| Backend     | Spring Boot                                 | 4.0.6          |
| Cloud       | Spring Cloud                                | 2025.1.1       |
| Cloud Alibaba | Spring Cloud Alibaba                     | 2025.1.0.0     |
| Gateway     | Spring Cloud Gateway Server (WebFlux)       | 5.0.1          |
| Service Discovery / Config | Nacos Server              | v3.1.1         |
| Circuit Breaker / Flow Control | Spring Cloud Alibaba Sentinel client | 2025.1.0.0 (Dashboard optional) |
| Frontend    | Vue 3 + TypeScript                          | 3.5.35 / 5.9.3 |
| Bundler     | Vite 8 (Rolldown)                           | 8.2.1          |
| UI Framework| Element Plus                                | 2.14.0         |
| State       | Pinia                                       | 3.0.4          |
| Router      | Vue Router                                  | 5.0.7          |
| Node.js     | Node.js LTS                                 | >= 22.12.0     |

## System Truth & Progressive Context

Architecture, patterns, API contracts, and core flows live in `docs/`. **Read those first.** Domain-specific execution rules are split into directory-level `AGENTS.md` files for progressive disclosure:

| Scope | Local Rules Entry | Primary Fact Document |
|-------|-------------------|-----------------------|
| Backend & Mechanical Guardrails | `omni-backend/AGENTS.md` | `docs/backend-patterns.md`, `docs/architecture.md` |
| Frontend & Zero-Debt Lint | `omni-frontend/AGENTS.md` | `docs/frontend-patterns.md`, `docs/api-contract.md` |
| Database Migrations & Seeds | `database/AGENTS.md` | `docs/architecture.md` (Section 9.2), `docs/repository-governance.md` |
| CLI / MCP / Eval Tooling | `tools/omni-cli/AGENTS.md` | `docs/guides/scaffold-development.md`, `ai/README.md` |
| Auth & Security | `omni-backend/omni-auth/AGENTS.md` | `docs/core-flows.md` |
<!-- omni:modules:workflow -->
| Workflow Engine | `omni-backend/omni-workflow/AGENTS.md` | `docs/workflow.md` |
<!-- omni:modules:end -->
<!-- omni:modules:srm -->
| SRM & Supplier Portal | `omni-backend/omni-srm/AGENTS.md` | `docs/srm.md`, `docs/design/srm-design.md` |
<!-- omni:modules:end -->
<!-- omni:modules:procurement -->
| Procurement | `omni-backend/omni-procurement/AGENTS.md` | `docs/design/procurement-design.md` |
<!-- omni:modules:end -->
<!-- omni:modules:asset -->
| Asset Management | `omni-backend/omni-asset/AGENTS.md` | `docs/design/asset-design.md` |
<!-- omni:modules:end -->
| Other Domains | `docs/reference/source-map.md` | `docs/scheduling.md`, `docs/crm.md`, `docs/cargo-booking.md`, `docs/mq-reliability.md`, `docs/observability.md` |

Read [source entry index](docs/reference/source-map.md) when locating classes, [Wiki](docs/wiki/index.md) for tutorials, and [shared AI assets](ai/README.md) for skills, multi-tool adapters, and MCP templates.

## Build, Verification & Run Commands (Local Docker Only)

All applications, builds, tests, migrations, and browser checks run inside local Docker (`omni-stack` for apps, `omni-stack-tools` for tools). Never start Spring Boot, Vite, or docs servers on the host.

```bash
# Fast incremental verification routed by git diff (recommended)
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- verify --changed

# Full backend reactor (JDK 25 + Checkstyle + ArchUnit + SpotBugs + JaCoCo)
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw clean install

# Frontend zero-debt lint, build, and unit tests
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npm run lint && npm run build && npm run test:unit"

# Facts, docs, and manifest integrity gates
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run test:quality-gates

# Start full stack (fixed ports, single-version images)
docker compose --profile full up -d
```

### Service Ports

| Service          | Port  |
|------------------|-------|
| Frontend (dev)   | 3000  |
| Auth             | 8100  |
| Base             | 8101  |
| Gateway          | 8102  |
| Workflow         | 8103  |
| CRM              | 8104  |
| SRM              | 8105  |
| Procurement      | 8106  |
| Asset            | 8107  |
| Master           | 8108  |
| Inventory        | 8109  |
| Finance          | 8110  |
| Sales            | 8111  |
| Manufacturing    | 8112  |
| Project          | 8113  |
| HR               | 8114  |
| Flight           | 8115  |
| Pricing          | 8116  |
| Booking          | 8117  |
| MySQL            | 3306  |
| Redis            | 6379  |
| Nacos            | 8080, 8848 |
| Sentinel Dashboard (optional) | 8858 |

## Global Hard Constraints

- **Local Docker & Fixed Ports**: Standard project is `omni-stack` (MySQL `3306`, Frontend `3000`, Services `8100–8117`, Management `19900–19917`). In-place container replacement must verify image ID parity and prune dangling images without deleting named data volumes.
- **Single Version Authority**: Parent `omni-backend/pom.xml` owns all managed Java dependencies/plugins; `tools/omni-cli/package.json` owns CLI version; `scaffold/catalog/modules.yaml` owns module topology; `database/seed/manifest.yaml` owns seed digests; `ai/manifest.yaml` owns shared AI assets; `docs/docs-manifest.yaml` owns 4-language doc sign-off.
- **Mechanical Guardrails (No Bypass)**: ArchUnit (`omni-common-archunit`), Checkstyle, SpotBugs, ESLint (`--max-warnings 0`), `fact-drift-check.mjs`, `omni contract check`, and `secret-scan.mjs` are mandatory. Never delete failing tests, relax assertions, or forge human translation sign-off.
- **Backend & Security**: JDK 25 (`./mvnw`); Gateway uses `spring.cloud.gateway.server.webflux` and `omni-common-redis-reactive` only (never mix blocking/reactive Redis); Controllers return `R<T>` / `R<PageResult<T>>`; external write endpoints require `@PreAuthorize("resource:action")`; `@RequiredArgsConstructor` + `final` fields (no `@Autowired` field injection); `@Slf4j` only; no wildcard imports except Controller annotation packages; `serialVersionUID` on `Serializable`; Chinese Javadoc/JSDoc; `// TODO: [module] description`.
- **Date & Monetary Format**: Date-times use `yyyy-MM-dd HH:mm:ss` (`value-format="YYYY-MM-DD HH:mm:ss"` on frontend, `@DateTimeFormat` on backend). Monetary and high-precision numeric JSON fields use decimal strings.
- **MQ & Scheduling**: `ReliableMessageRelay.send(bindingName, payload, tenantId)` requires explicit `Long tenantId`; `sys_mq_message` stays outside `TenantLine`; system jobs declare `@XxlJob` + `@SystemJobMeta`; `MyJobController` uses `verifyOwnership()` (never `@PreAuthorize`).
- **Gateway & XSS**: `SecurityHeadersFilter` sets `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, and `Referrer-Policy`. New Servlet services implement `XssConfigProvider` SPI; XSS writes invalidate Redis cache keys `xss:enabled:{tenantId}` and `xss:rules:{tenantId}`.

## Completion Checklist

- [ ] Incremental or full verification passes in local Docker (`omni verify --changed` / `./mvnw clean install`)
- [ ] Frontend passes zero-debt `npm run lint`, `npm run build`, and `npm run test:unit`
- [ ] Mechanical guardrails (ArchUnit, Checkstyle, SpotBugs, `fact:drift:check`, `secret:scan`) pass with zero violations
- [ ] API contracts (`omni contract check`) and seed digests (`database/seed/manifest.yaml`) are synchronized
- [ ] Javadoc/JSDoc in Chinese on new public APIs; no TODO without `[module]` prefix
- [ ] Updated `docs/` (4 languages + review evidence) if architecture or contracts changed
