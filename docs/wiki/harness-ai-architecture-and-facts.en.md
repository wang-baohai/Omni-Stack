# 3. Harness + AI Assets & Engineering Truths Four-Layer Architecture

The previous two articles explained what Harness engineering is and why AI-assisted collaboration requires automated guardrails rather than verbal reminders. As the core architectural overview for the **Harness + AI & Engineering Truths series (WIKI-02)**, this article consolidates the repository's **shared AI specification assets (`ai/`)**, **scaffold CLI quality-gate engine (`tools/omni-cli/`)**, and **37 authoritative engineering truth documents (`docs/*.md`, `docs/design/`, `docs/adr/`)** into a unified four-layer blueprint: **L4 Business Architecture -> L5 Application Architecture -> L6 Data & Ledger Architecture -> L7 Technical Architecture**.

---

## 1. L4 Business Architecture: Three Governance Pillars & Map of 37 Engineering Truths

In Omni-Stack, "engineering standards" are not dusty Word documents — they form a closed-loop governance system composed of **shared AI collaboration assets, automated code/doc gates, and a Single Source of Truth**:

| Governance Pillar | Repository Location | Real Engineering Pain Point Solved |
|---|---|---|
| **Pillar 1: Shared AI Engineering Assets** | `ai/` (`skills/`, `prompts/`, `knowledge/`, `adapters/`, `manifest.yaml`) | Eliminates rule drift across Codex / Qoder / Claude / Antigravity, scattered personal prompts, and lost conventions in derived repositories |
| **Pillar 2: Scaffold & Preset Quality Gates** | `tools/omni-cli/` + `scaffold/catalog/` + `docs/scripts/` | Prevents chronic entropy: updating code without docs, editing SQL without refreshing checksums, changing Chinese docs without syncing EN/JA/KO, or pruning presets with broken module links |
| **Pillar 3: Authoritative Engineering Truths (37 Docs)** | Split into Platform Base Engineering Truths (17 docs) and Business Domain Engineering Truths (20 docs) | Clearly separates reader-oriented tutorials (Wiki) from enforceable coding and acceptance contracts (Engineering Truths + ADRs); source code and engineering truths always win on conflict |

### Four Document Groups in This Series

1. **Harness Engineering & AI Collaboration** (this group): What Harness is, internal anatomy, four-layer architecture (this article), industry practice, Omni-Stack practice, fact maintenance, and secondary development.
2. **Scaffold & Custom Presets**: Scaffold developer handbook, custom preset tutorial, preset upgrade & compatibility guide, and preset maintenance spec.
3. **Platform Base Engineering Truths (17 docs)**: System architecture, API contract, core flows, backend/frontend patterns, Workflow / Scheduling / MQ / Observability truths, source map, repository governance, and 6 key ADRs (`ADR-0001` through `ADR-0006`).
4. **Business Domain Engineering Truths (20 docs)**: CRM / SRM / Procurement / Asset / Air Cargo Booking, the 7 ERP service truths (Master / Inventory / Finance / Sales / Manufacturing / Project / HR), plus Partner Credit-Control and Workspace IA specifications.

---

## 2. L5 Application Architecture: Canonical Source -> Adapters -> Multi-Layer Gates -> Release Loop

```mermaid
flowchart TB
    subgraph Sources["Authoritative Sources (Human & Controlled AI Co-Maintained)"]
        A1["AGENTS.md<br/>Root Execution Rules & Commands"]
        A2["ai/ Shared Asset Canonical Source<br/>skills / prompts / knowledge / manifest.yaml"]
        A3["docs/ Engineering Truths + 4-Locale Wiki<br/>docs-manifest.yaml + Review Evidence"]
        A4["database/ + scripts/sql/seed/<br/>Liquibase Changelogs + seed/manifest.yaml"]
    end

    subgraph Adapters["Tool Adapters (Overwrite-Protected Derivation)"]
        AD["ai/adapters/bootstrap.mjs<br/>--tool=codex / qoder --apply / --check"]
        Derived[".agents/skills/ & .qoder/skills/<br/>Native Discovery Entries (No Manual Edits)"]
    end

    subgraph Gates["Containerized Automated Quality Gates (compose.tools.yaml)"]
        G1["docs npm test (29 Contract Tests)<br/>Sidebar Order / Usage Guardrails / Source Refs / Architecture Facts"]
        G2["cli docs:preset:check<br/>4 Presets x 4 Locales Sidebar & Zero Dead-Link Check"]
        G3["cli docs:quality + test:quality-gates<br/>SHA-256 Hashes / 5-Dim Review Evidence / Zero Han Leakage / 0 Pending"]
        G4["VitePress 4-Locale Build + Playwright browser-check<br/>0 404s / 0 Mermaid Clipping / 0 Horizontal Overflow"]
    end

    subgraph Runtime["Single-Version Docker Delivery Surface"]
        Docker["omni-stack Local Docker Single-Version Runtime<br/>omni-frontend:latest + 18 Microservices"]
    end

    A2 --> AD --> Derived
    A1 --> G1
    A3 --> G1 --> G2 --> G3 --> G4 --> Docker
    A4 --> G3
```

### AI Adapter Safety & Anti-Drift Protections

- **Single Canonical Source**: `ai/` is the sole editable source; running `bootstrap.mjs --apply` derives `.agents/skills/` or `.qoder/skills/`.
- **Anti-Overwrite Protection**: If a developer manually edits a derived directory, the adapter detects the content-digest mismatch and refuses to overwrite, prompting changes to flow back to the canonical source.
- **Zero-Secret Commit Rule**: Shared assets contain only sanitized templates and knowledge — tokens, cookies, OAuth secrets, private URLs, runtime logs, and personal chat memory must never be committed to `ai/`.

---

## 3. L6 Data & Ledger Architecture: Three Cryptographic-Hash Ledgers (ER)

Harness achieves "machine-verifiable governance without relying on human memory" by maintaining **three declarative ledgers backed by SHA-256 fingerprints**:

```mermaid
erDiagram
    DOCS_MANIFEST ||--o{ REVIEW_EVIDENCE_JSON : "verifies_sha256"
    DOCS_MANIFEST ||--|| I18N_REVIEW_QUEUE : "generates_0_pending"
    SEED_MANIFEST ||--o{ SQL_SEED_FILE : "hashes_and_asserts"
    AI_MANIFEST ||--o{ SKILL_ADAPTER_ENTRY : "bootstraps_and_checks"
    ADR_AUTHORIZATION ||--o{ REVIEW_EVIDENCE_JSON : "authorizes_ai_review"

    DOCS_MANIFEST {
        string id PK
        string wiki_section "WIKI-01..WIKI-17"
        string article_kind "usage or omitted"
        string source_sha256 "LF-normalized SHA-256"
        string reviewed_source_sha256 "must match source_sha256"
        string translation_sha256 "per locale en/ja/ko"
        string review_evidence_sha256 "binds 5-dim JSON"
    }
    REVIEW_EVIDENCE_JSON {
        string document_id FK
        string review_type "HUMAN_REVIEW or AI_REVIEW"
        string authorization_sha256 "ADR-0005 SHA-256"
        object checks "5 mandatory dimensions"
    }
    SEED_MANIFEST {
        string file_path PK
        string sha256 "must match scripts/sql/seed/*.sql"
        array assertions "post-migration row checks"
    }
    AI_MANIFEST {
        string asset_id PK
        string version
        string license "e.g. MIT"
        array tools "codex / qoder"
    }
```

### Automated Blocking Coverage of the Three Ledgers

| Ledger File | Monitored Scope | Typical Human Oversights Caught Automatically |
|---|---|---|
| `docs/docs-manifest.yaml` + `docs/reference/reviews/*.json` | All 4-locale Wiki articles, engineering truths, screenshot manifests, and UI copy | Updating Chinese without syncing EN/JA/KO, residual Han characters in translations, flipping review status without 5-dim evidence, dead links, or links to unpublished drafts |
| `database/seed/manifest.yaml` | All permission/role/business baseline seeds under `scripts/sql/seed/*.sql` | Editing permission SQL without refreshing its SHA-256, or omitting post-migration existence assertions |
| `ai/manifest.yaml` | All Skills, Prompts, Knowledge files, and tool adapters | Updating canonical sources without syncing derived entries, or adding external assets without declared licenses |

---

## 4. L7 Technical Architecture: Authorized AI Review & Containerized Verification Discipline

### 4.1 Separating `HUMAN_REVIEW` from Controlled `AI_REVIEW` (ADR-0005)

To balance rapid four-locale Wiki iteration with auditable quality, [ADR-0005](../adr/0005-authorized-antigravity-translation-review.md) establishes a strict boundary:
- Human reviews record `HUMAN_REVIEW`.
- Owner-authorized AI reviews record `AI_REVIEW`, **and must bind the authorizing ADR's SHA-256, LF-normalized SHA-256 digests of the source and all three translations, and structured findings across 5 mandatory review dimensions** (coverage & semantics, technical literals, security & failure semantics, language & terminology, images & links) — never allowing evidence-free rubber-stamping.

### 4.2 Containerized & Single-Version Execution Discipline

1. **Fully Containerized Tooling & Runtime**: Backend `./mvnw clean install`, frontend `npm run build/lint`, docs `npm test / build`, CLI quality gates, and Playwright browser checks all run inside `compose.tools.yaml` or official Playwright containers, eliminating local Node/JDK version drift.
2. **Zero Host App Processes + Single-Version Docker**: Never start Spring Boot or Vite servers directly on the host. After every business or Wiki change, rebuild the target image in local `omni-stack` Docker, replace the container in place, and run `docker image prune -f` so running containers match built image IDs 100% with `0` dangling images.
3. **Evidence-First Acceptance**: Every completion claim must include fresh exit codes, test pass counts, single-version image digests, or Playwright inspection JSON from the current round — historical screenshots and old logs never count as proof for new changes.

---

## Further Reading

- [What Is Harness Engineering & Why It Matters](./harness-what-and-why.en.md)
- [Inside the Harness Anatomy](./harness-anatomy.en.md)
- [Harness Practice in Omni-Stack](./harness-omni-stack-practice.en.md)
- [Engineering Fact Maintenance Guide](./harness-fact-maintenance.en.md)
- [Secondary Development on Harness](./harness-secondary-development.en.md)
- [Repository Governance Guide (Chinese source)](../repository-governance.md)
