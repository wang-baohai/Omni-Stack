# 3. Harness + AI 资产与工程事实四层架构全景

前面两篇讲清了“什么是 Harness 工程、为什么 AI 协作需要自动化护栏而不是口头叮嘱”。本文作为 **Harness + AI 专题 + 工程事实（WIKI-02）** 的核心架构篇，将全仓的 **AI 共享规范资产（`ai/`）**、**脚手架 CLI 门禁引擎（`tools/omni-cli/`）** 与 **37 篇权威工程事实文档（`docs/*.md`、`docs/design/`、`docs/adr/`）** 统一收口到 **L4 业务架构 → L5 应用架构 → L6 数据与台账架构 → L7 技术架构** 四层蓝图中。

---

## 一、L4 业务架构：三大治理支柱与 37 篇工程事实地图

在 Omni-Stack 中，“工程规范”不是一份落灰的 Word 文档，而是由 **AI 协同资产、代码/文档自动化门禁、以及单一事实源（Single Source of Truth）** 组成的闭环治理系统：

| 治理支柱 | 仓库位置 | 解决的真实研发痛点 |
|---|---|---|
| **支柱 1：共享 AI 工程资产** | `ai/`（`skills/`、`prompts/`、`knowledge/`、`adapters/`、`manifest.yaml`） | 解决不同开发者使用 Codex / Qoder / Claude / Antigravity 时规则漂移、提示词散落个人本机、派生项目带不走工程经验的问题 |
| **支柱 2：脚手架与预设门禁** | `tools/omni-cli/` + `scaffold/catalog/` + `docs/scripts/` | 解决“改了代码忘了改文档、改了 SQL 忘了刷校验和、改了中文忘了同步英/日/韩、裁剪预设时漏掉模块依赖”的长期熵增 |
| **支柱 3：权威工程事实（37 篇）** | 本专题下设「平台底座工程事实（17 篇）」与「业务领域工程事实（20 篇）」 | 区分“面向读者的教程（Wiki）”与“约束编码与验收的硬契约（工程事实 + ADR）”，任何冲突以工程事实与源码为准 |

### 本专题四组文档阅读导航

1. **Harness 工程与 AI 协作**（本组）：从零理解 Harness、内部解剖、四层架构（本篇）、行业实践、Omni-Stack 实践、事实维护与二次开发；
2. **脚手架与自定义预设**：脚手架开发手册、自定义预设教程、预设升级与兼容指南、预设维护规范；
3. **平台底座工程事实（17 篇）**：系统架构、API 契约、核心流程、前后端模式、Workflow / Scheduling / MQ / Observability 事实、源码索引、仓库治理与 6 篇关键 ADR（`ADR-0001` ~ `ADR-0006`）；
4. **业务领域工程事实（20 篇）**：CRM / SRM / 采购 / 资产 / 航空货运订舱、主数据/库存/财务/销售/制造/项目/人力 7 大 ERP 服务事实，以及客商信控与工作台 IA 规范。

---

## 二、L5 应用架构：规范源 → 适配器 → 多层门禁 → 发布闭环

```mermaid
flowchart TB
    subgraph Sources["权威规范源（人工与受控 AI 共维护）"]
        A1["AGENTS.md<br/>根执行约束与命令"]
        A2["ai/ 共享资产规范源<br/>skills / prompts / knowledge / manifest.yaml"]
        A3["docs/ 工程事实 + Wiki 四语正文<br/>docs-manifest.yaml + 审校证据"]
        A4["database/ + scripts/sql/seed/<br/>Liquibase 迁移 + seed/manifest.yaml"]
    end

    subgraph Adapters["工具适配器（防覆盖派生）"]
        AD["ai/adapters/bootstrap.mjs<br/>--tool=codex / qoder --apply / --check"]
        Derived[".agents/skills/ 与 .qoder/skills/<br/>原生发现入口（禁止手工直改）"]
    end

    subgraph Gates["容器化自动化质量门禁（compose.tools.yaml）"]
        G1["docs npm test (29 项契约测试)<br/>侧边栏顺序 / usage 红线 / 源码引用 / 架构事实"]
        G2["cli docs:preset:check<br/>4 预设四语侧边栏与无死链校验"]
        G3["cli docs:quality + test:quality-gates<br/>SHA-256 哈希 / 5 维审校证据 / 零汉字泄漏 / 0 待复核"]
        G4["VitePress 四语构建 + Playwright browser-check<br/>0 404 / 0 Mermaid 截断 / 0 横向溢出"]
    end

    subgraph Runtime["单版本 Docker 交付面"]
        Docker["omni-stack 本地 Docker 单版本运行<br/>omni-frontend:latest + 18 微服务"]
    end

    A2 --> AD --> Derived
    A1 --> G1
    A3 --> G1 --> G2 --> G3 --> G4 --> Docker
    A4 --> G3
```

### AI 适配器安全与防漂移机制

- **规范源唯一**：`ai/` 是唯一可编辑的规范源；执行 `bootstrap.mjs --apply` 才会派生 `.agents/skills/` 或 `.qoder/skills/`。
- **反覆写保护**：如果开发者在派生目录做了手工改动，适配器会自动检测内容摘要不一致并拒绝覆盖，提示回流规范源。
- **脱敏入库铁律**：共享资产仅包含公开模板与知识，严禁把 Token、Cookie、OAuth 密钥、私有地址、运行日志或个人对话记忆提交进 `ai/`。

---

## 三、L6 数据与台账架构：三本加密哈希账本（ER）

Harness 之所以能做到“机器可核验、不靠人肉记忆”，核心在于仓库内维护了 **三本带 SHA-256 指纹的声明式账本**：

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

### 三本账本的自动化拦截效果

| 账本文件 | 监控范围 | 拦截的典型人为疏漏 |
|---|---|---|
| `docs/docs-manifest.yaml` + `docs/reference/reviews/*.json` | 全部四语 Wiki、工程事实、截图清单元数据与界面文案 | 改了中文忘了同步三语、翻译残留汉字、绕过 5 维审校直接改状态、正文有死链或指向未发布草稿 |
| `database/seed/manifest.yaml` | `scripts/sql/seed/*.sql` 全部权限/角色/业务基线种子 | 修改了权限 SQL 却忘了刷新 SHA-256，或漏写了迁后数据存在性断言 |
| `ai/manifest.yaml` | 全部 Skill、Prompt、Knowledge 与工具适配器 | 规范源更新后未同步派生入口，或引入未声明许可来源的外部资产 |

---

## 四、L7 技术架构：授权 AI 审校机制与容器化验证纪律

### 4.1 区分 `HUMAN_REVIEW` 与受控 `AI_REVIEW`（ADR-0005）

为了兼顾四语 Wiki 高频演进速度与可追溯质量，仓库通过 [ADR-0005](../adr/0005-authorized-antigravity-translation-review.md) 明确界定：
- 真人复核记录 `HUMAN_REVIEW`；
- 经仓库所有者正式授权的 AI 审校记录 `AI_REVIEW`，**但必须绑定授权 ADR 的 SHA-256、源文与三语译文的 LF 规范化 SHA-256，以及 5 个维度的结构化检查结论**（覆盖与语义、技术字面量、安全与失败语义、语言与术语、图片与链接），绝不允许无证据“一键标绿”。

### 4.2 容器化与单版本执行硬纪律

1. **工具与运行全容器化**：后端 `./mvnw clean install`、前端 `npm run build/lint`、文档 `npm test / build`、CLI 质量门禁、Playwright 浏览器巡检全部在 `compose.tools.yaml` 或 Playwright 官方容器内执行，彻底消除“我本机 Node/JDK 版本不同”的漂移。
2. **宿主零应用进程 + Docker 单版本控制**：严禁在宿主机直接拉起 Spring Boot 或 Vite 进程；每次业务或 Wiki 改动完成后，在本地 `omni-stack` Docker 中重建目标镜像、原地替换容器并执行 `docker image prune -f`，确保镜像 ID 与运行容器 100% 一致、悬空镜像为 `0`。
3. **证据驱动验收（Evidence-First）**：所有“已完成”宣称必须附带当轮可复现的命令退出码、测试通过数、单版本镜像哈希或浏览器巡检 JSON 证据，历史截图与旧日志不作为本轮变更的通过凭证。

---

## 延伸阅读

- [什么是 Harness 工程与为什么需要它](./harness-what-and-why.md)
- [Harness 内部解剖](./harness-anatomy.md)
- [Omni-Stack 中的 Harness 实践](./harness-omni-stack-practice.md)
- [工程事实维护指南](./harness-fact-maintenance.md)
- [基于 Harness 做二次开发](./harness-secondary-development.md)
- [仓库治理指南](../repository-governance.md)
