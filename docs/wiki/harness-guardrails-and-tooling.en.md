# Engineering Guardrails & Agent Tooling in Practice

This guide is for developers and AI coding-agent maintainers onboarding to Omni-Stack. It answers how to connect every engineering guardrail and agent tool within five minutes after cloning, and how to fix each deterministic gate failure cleanly. For overall capability boundaries see [Omni-Stack's actual harness](harness-omni-stack-practice.en.md); architectural decisions live in `docs/adr/0007-ai-harness-guardrails-and-agent-tooling.md`.

## End-to-End Closed Loop

From initial clone to commit and single-version Docker delivery, Omni-Stack connects AI development through six deterministic stages:

```mermaid
flowchart LR
    S1["1. Local Setup<br/>omni hooks + bootstrap"] --> S2["2. Context & Tools<br/>Layered AGENTS + 7 MCP Tools"]
    S2 --> S3["3. Code & Scaffold<br/>6 Vertical Skills + Multi-Domain CRUD"]
    S3 --> S4["4. Shift-Left Checks<br/>verify --changed + pre-commit"]
    S4 --> S5["5. Hard Gates & Eval<br/>ArchUnit/SpotBugs + OpenAPI + Eval"]
    S5 -->|"Any gate fails"| S3
    S5 -->|"All green"| S6["6. Single-Version Delivery<br/>In-Place Docker + 4-Locale Wiki"]
```

## Five-Minute Onboarding

Run all builds, tests, and documentation gates inside the local Docker tooling stack (`compose.tools.yaml`). Never launch Spring Boot, Vite, or VitePress directly on the host.

### Step 1: Install Versioned Git Hooks

Activate the repository's `.githooks/pre-commit` and `.githooks/commit-msg` so secret patterns, JWT tokens, and stale seed digests are blocked before every commit:

```bash
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- hooks install
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- hooks check
```

### Step 2: Bootstrap Your AI Coding Tool

`ai/` is the single canonical source of AI assets. Run `bootstrap.mjs` to derive entries for Codex, Qoder, Claude Code, Cursor, or GitHub Copilot with built-in SHA-256 protection against overwriting manual edits:

```bash
# Preview pending entries (supports codex / qoder / claude / cursor / copilot / all)
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node /workspace/ai/adapters/bootstrap.mjs --tool=all --check

# Apply derived configuration files
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node /workspace/ai/adapters/bootstrap.mjs --tool=all --apply
```

- Root [AGENTS.md](../../AGENTS.md) stays focused on global rules and common commands, while directory-level `AGENTS.md` files under `omni-backend/`, `omni-frontend/`, `database/`, `tools/omni-cli/`, and core services load domain constraints on demand.
- Six vertical skills live in `ai/skills/` (permissions, Liquibase migrations, MQ Outbox, DataScope, CRUD scaffolding, Docker debugging), indexed in [ai/README.md](../../ai/README.en.md).

### Step 3: Attach the Project MCP Server (7 Read-Only Tools)

Use `ai/mcp/omni-mcp.template.json` to wire `tools/omni-mcp/server.mjs` (zero-dependency stdio JSON-RPC 2.0 with workspace path isolation and secret redaction) into your MCP-capable client. Agents can then invoke seven deterministic tools directly:

| MCP Tool | Purpose | Backing Source of Truth |
|---|---|---|
| `omni_catalog_query` | Query module topology, dependencies, ports, MQ bindings, and presets | `scaffold/catalog/modules.yaml` |
| `omni_verify_changed` | Compute the minimal incremental verification plan from `git diff` (dry-run) | `tools/omni-cli` `verify` |
| `omni_fact_drift_check` | Verify module counts, Prometheus targets, and fact documents for drift | `fact-drift-check.mjs` |
| `omni_contract_diff` | Inspect OpenAPI 3.0 contract freshness and generated frontend type alignment | `contracts/openapi/` |
| `omni_seed_manifest` | Read database seed LF SHA-256 digests and migration baseline metadata | `database/seed/manifest.yaml` |
| `omni_docker_inspect` | Inspect `omni-stack` container health and single-version image IDs (read-only) | Local Docker Engine |
| `omni_observability_query` | Inspect all 18 Prometheus scrape targets and management port mappings | `observability/prometheus/prometheus.yml` |

### Step 4: Daily Change Verification Loop

After editing code or documentation, run the loop from fastest incremental check to full contract and Eval verification:

```bash
# 1. Route minimal checks by git diff (add --dry-run to preview)
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- verify --changed

# 2. Verify OpenAPI 3.0 snapshots across 17 Servlet services (1,205 endpoints)
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- contract check --json

# 3. Run the 8-task deterministic AI Harness Eval suite (including negative-trap check)
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node /workspace/tools/omni-eval/run-eval.mjs --mode=golden
```

To scaffold standard CRUD in any `omni-common-service` domain (such as `procurement`, `crm`, or `inventory`), preview with `omni generate crud --spec <spec.yaml> --check` before applying with `--apply`.

## Guardrail Failure Quick Reference

Every rule below is enforced automatically at compile, test, or commit time. Never bypass failures by deleting tests, weakening assertions, or disabling plugins:

| Gate | Typical Failure Signal | Rule Source | Standard Fix |
|---|---|---|---|
| ArchUnit 1.5.1 | `@Autowired` field injection, controller not returning `R<T>`, write endpoint missing `@PreAuthorize`, missing `serialVersionUID` | `omni-common-archunit` (`ArchitectureGuardTest` on all 18 services) | Use `@RequiredArgsConstructor` + `private final` constructor injection; wrap responses in `R<T>`; add `resource:action` permission annotation and `serialVersionUID = 1L` |
| ArchUnit Redis & Domain Isolation | WebFlux gateway pulling blocking Redis, non-workflow module depending on Flowable, or `@OperLog` inside `omni-auth` | `OmniArchitectureRules.java` | Keep gateway strictly on `omni-common-redis-reactive`; integrate approvals via MQ/internal APIs; use auth login audit rather than `@OperLog` |
| Checkstyle 14.6.0 | Wildcard imports (`import ...*`), `System.out` or `printStackTrace`, or bare `TODO` without `[module]` prefix | `omni-backend/config/checkstyle/checkstyle.xml` | Expand explicit imports (only controller annotation packages are whitelisted); use `@Slf4j`; format as `// TODO: [module] description` |
| SpotBugs 4.10.5 | `NP_NULL_ON_SOME_PATH`, `DMI_RANDOM_USED_ONLY_ONCE`, `DM_BOXED_PRIMITIVE_FOR_PARSING`, or non-constant SQL execution | `omni-backend/config/spotbugs/spotbugs-exclude.xml` | Add explicit null guards with domain exceptions; hoist `SecureRandom` to `private static final`; use `Long.parseLong`; parameterize SQL or validate identifiers strictly |
| Frontend Zero-Debt ESLint | Any warning or semicolon/type violation under `--max-warnings 0` | `omni-frontend/eslint.config.mjs`, `lint-baseline.mjs` | Fix every error and warning directly; keep generated `.d.ts` files semicolon-free (`semi: never`) |
| Fact-Drift Gate | `fact-drift-check` reports drifted module counts, ports, Prometheus targets, or child POM versions | `tools/omni-cli/scripts/fact-drift-check.mjs` | Synchronize [Architecture and engineering facts](../architecture.en.md), [Observability baseline](../observability.en.md), `prometheus.yml`, and parent `pom.xml` single version authority |
| OpenAPI Contract Check | `omni contract check` reports stale snapshots or frontend API path drift | `contracts/openapi/manifest.yaml` | Run `omni contract export` and `omni contract gen-types`, fix mismatched frontend calls, and keep `omni.openapi.enabled=false` in production |
| Git Hook & Secret Scan | `pre-commit` exits 1; `secret-scan` matches a JWT, private key, or credential pattern | `.githooks/pre-commit`, `secret-scan.mjs` | Remove real secrets and inject via `.env`; use clearly benign test fixtures; never bypass with `--no-verify` |
| Docs & Four-Locale Gate | `docs-quality` or `docs-review-queue` reports drifted source SHA-256 or unreviewed locales | `docs/docs-manifest.yaml`, `ADR-0005` | Update `en-US`, `ja-JP`, and `ko-KR` translations, write 5-dimension review JSON evidence, update manifest digests, and run `docs-review-queue.mjs --generate` |

## Next Steps

- Review overall capability boundaries: [Omni-Stack's actual harness](harness-omni-stack-practice.en.md)
- Learn how source digests invalidate stale facts: [Fact maintenance and invalidation](harness-fact-maintenance.en.md)
- Walk through a full customization task: [Secondary-development walkthrough](harness-secondary-development.en.md)
