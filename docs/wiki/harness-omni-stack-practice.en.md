# Omni-Stack's actual harness

This page discusses only what can be pointed to and run in this repository. It is not a capability vision, and it does not present an industry concept as implemented here. The test is simple: every statement should trace to a file or a real check.

## Context: fact documents and entry points

Omni-Stack writes current behavior into the repository instead of leaving it in a conversation:

- Root [AGENTS.md](../../AGENTS.md) keeps global architecture and execution rules concise, while layered `AGENTS.md` files under `omni-backend/`, `omni-frontend/`, `database/`, `tools/omni-cli/` and key services load local rules on demand.
- [Architecture and engineering facts](../architecture.en.md), the [API contract](../api-contract.en.md) and module documents are the maintainer baseline; engineering guardrails and agent-tooling decisions are recorded in `docs/adr/0007-ai-harness-guardrails-and-agent-tooling.md`.
- The [source entry index](../reference/source-map.en.md) locates classes and methods instead of blind directory searches.
- The [documentation manifest](../docs-manifest.yaml) records each document's source, translations, review evidence and status.

These files answer "what is true now," not "what was true once." Historical acceptance records cannot replace verification of the current step.

## Tools: actions that can run

| Action | Entry point | Result |
|---|---|---|
| Backend build and static guardrails | omni-backend/mvnw (JDK 25 in container, Checkstyle 14.6 + ArchUnit 1.5 + SpotBugs 4.10 + JaCoCo 0.8.16) | Compile, test, architecture/code/security static checks |
| Frontend build and zero-debt checks | omni-frontend npm run build, npm run lint (--max-warnings 0), npm run test:unit | Types, build, zero-warning ESLint, unit tests |
| Generate services and multi-domain CRUD | tools/omni-cli (with uniform --json contract output) | New module skeleton, cross-domain CRUD or trimmed project |
| Incremental verification and Git hooks | omni verify --changed, omni hooks install, .githooks/ | Route minimal checks by changed domain; block secrets and commit issues pre-commit |
| Contract export and type generation | omni contract export/gen-types/check/diff, contracts/openapi/ | OpenAPI 3.0 baseline across 17 Servlet services (1,205 endpoints) and frontend type sync |
| Preset structure validation | CLI preset generation and structure assertions | Module, Compose, gateway and seed matrices agree |
| Documentation and fact-drift checks | tools/omni-cli docs scripts and fact-drift-check.mjs | Links, README, i18n, sensitive data, screenshots, and doc-code-monitoring drift |
| Local MCP and evaluation baseline | tools/omni-mcp (stdio JSON-RPC 2.0) and tools/omni-eval | 7 read-only engineering tools for agents and 8 deterministic pass@1 regression tasks |
| Site build | docs npm test, npm run build | Documentation tests and VitePress build |

More automation is not always better. A successful documentation build means pages were generated, not that translations were reviewed. The exit code and the range it covers must be recorded separately.

The screenshot below shows the documentation and CLI quality gate entry points uniformly encapsulated through compose.tools.yaml:

![Automated quality gate pipeline declared in compose.tools.yaml](../images/en-US/evidence-harness-quality-gates.png)

## Constraints: hard rules in the repository

These come from AGENTS.md and the fact documents; they are current constraints, not suggestions:

- Controllers return `R<T>`; pagination returns `R<PageResult<T>>`.
- No @Autowired field injection; services use an interface plus implementation.
- Write operations declare resource:action permission codes, synchronized with permission seeds and frontend directives.
- Gateway 5.x uses the spring.cloud.gateway.server.webflux prefix.
- WebFlux services depend only on the reactive Redis module.
- The data-permission interceptor comes before the pagination interceptor; DataScopeContext must be cleared in finally.
- Four-language, tenant, permission and module boundaries follow each module's documentation.

Constraints matter only when checked. The repository enforces them at compile and test time via `omni-common-archunit` (mounted on all 18 microservices), Checkstyle 14.6, SpotBugs 4.10, a zero-warning frontend ESLint baseline, OpenAPI contract checks and manifest validation rather than documentation alone.

For example, the backend parent POM locks the dependency layering and compilation order of all child modules (currently 30 child modules, including the shared `omni-common-archunit` guardrail module); the screenshot below shows the earlier 29-module layering snapshot:

![29 backend modules and shared dependency layering structure in the parent POM](../images/en-US/evidence-backend-pom-modules.png)

## Verification: layers, not a single point

The repository currently has at least these layers:

1. Unit, architecture and static analysis: backend ArchUnit/Checkstyle/SpotBugs/JaCoCo gates, frontend unit and navigation tests, preset residue and matrix assertions.
2. Build and contracts: Maven reactor, frontend vue-tsc + Vite, OpenAPI 3.0 contract snapshots and generated frontend type drift checks, documentation site build.
3. Documentation and fact truth: docs/scripts/source-excerpts.test.mjs compares local excerpts in principle pages with repository files; fact-drift-check.mjs cross-checks Prometheus scrape targets, documented service counts, port tables and the module catalog; upstream excerpts are checked for a version-provenance marker, which does not prove their contents were compared with upstream source.
4. Content quality and security: links, README responsibilities, i18n content, secret scanning (including `.githooks/pre-commit` and the PR-required `security-and-hygiene` job) and screenshot coverage are checked by docs-quality.mjs and CLI gates by scope.
5. Agent regression evaluation and delivery: tools/omni-eval runs 8 deterministic golden/workspace tasks with negative-trap verification; service health, single-version image replacement, real login and page actions in local Docker are evidenced separately.

Each layer proves only its own range. Unit tests do not prove real login works; a site build does not prove translations were reviewed; correct generated structure does not prove the generated project starts independently.

## Feedback and checkpoints: make invalidation visible

Four mechanisms turn change into visible state:

- Fact-drift detection: fact-drift-check.mjs compares the module catalog, Prometheus scrape config and documented claims on every quality gate run and fails on drift.
- Source-digest refresh: refresh-source-digests.mjs detects SHA-256 drift in Chinese fact sources, sets affected translations back to present-unverified, and removes the old reviewed digest. Old sign-offs cannot keep pretending to be valid.
- Documentation manifest: docs/docs-manifest.yaml records translation status, review evidence and release policy; docs-review-queue.mjs generates the review queue.
- Source and contract checks: Java/TypeScript excerpts in articles are verified by source-excerpts.test.mjs and REST endpoints plus generated frontend types are verified by omni contract check, preventing "the docs or types remain while code has moved."

These mechanisms cover only what they can read. Real page screenshots, external authorization flows and runtime behavior still need separate evidence; when there is none, record it in the unfinished list instead of substituting document status.

## AI assets: canonical sources and derived entry points

[ai/README.md](../../ai/README.en.md) states that ai/ is the canonical source while root AGENTS.md, directory-level AGENTS.md files and engineering facts still define constraints. ai/skills (including 6 vertical development skills), ai/prompts, ai/knowledge, ai/mcp and ai/adapters carry skills, prompt templates, sourced project experience, local MCP templates and tool discovery entries. The bootstrap adapter derives entries for Codex, Qoder, Claude Code, Cursor and GitHub Copilot while protecting user modifications via SHA-256 checks.

AI assets are therefore part of the harness: they have sources, versions, licenses and invalidation conditions rather than being scattered prompts. The repository contains no personal accounts, tokens or memory, and provides no automatic web-research platform.

## What is not implemented

- No persistent autonomous agent runtime, and no channel for a model to auto-commit, publish or operate production.
- No automatic external-research platform; external sources still require a human to open, date and judge them.
- No mechanism that equates a successful build with completed functional verification; the two are recorded separately.
- No screenshot or real external-authorization evidence for every page; gaps remain in the unfinished list.

Stating boundaries is what makes a harness maintainable. Next: complete five-minute onboarding and troubleshooting in [Engineering Guardrails & Agent Tooling in Practice](harness-guardrails-and-tooling.en.md), or continue with [fact maintenance and invalidation](harness-fact-maintenance.en.md) and the [secondary-development task](harness-secondary-development.en.md).
