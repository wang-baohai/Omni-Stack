# Omni-Stack AI Harness 全能力补全实施方案（AI-HARNESS-2026）

本计划围绕 AI Agent 高可靠自治研发需求，对 Omni-Stack 脚手架的 9 项短板实施一次性系统化补全，严格对齐仓库既有 [CARGO-PRICING-2026](../cargo-pricing-enhancement/README.md) 的多 WP、多 Step、本地 Docker 单版本控制、全仓版本唯一权威、三层测试验收与逐 Step 交接账本制度。

## 一、计划文档导航

| 文档 | 核心内容 | 查阅时机 |
|---|---|---|
| [ADR-0007](../../adr/0007-ai-harness-guardrails-and-agent-tooling.md) | 架构决策 D-H01 ~ D-H09 与单一版本权威边界 | 核对架构红线与取舍依据 |
| [work-packages.md](work-packages.md) | 9 个工作包（`WP-H01` ~ `WP-H09`）共 36 个 Step 的改造范围、单测、WP 集成测与交付证据（`EV-Hxx-Syy`） | 逐 Step 研发实施与验收 |
| [execution-and-gates.md](execution-and-gates.md) | 本地 Docker 单版本控制、版本唯一性真值表、三层测试门禁与四语 Wiki 收口规范 | 每次构建、替换容器、跑测试与收口前 |
| [handoff.md](handoff.md) | 实时状态总表、WP 进度看板、版本唯一台账、跨会话恢复清单与逐 Step 交接日志 | 每次 Step/WP 完成或会话交接时必更 |

## 二、9 个工作包（WP）总览与依赖关系

```mermaid
flowchart LR
    H01["WP-H01<br/>基线、ADR-0007 与事实防漂移<br/>(4 Steps)"] --> H02["WP-H02<br/>后端机械式护栏<br/>ArchUnit+Checkstyle+SpotBugs<br/>(4 Steps)"]
    H01 --> H03["WP-H03<br/>左移反馈环<br/>omni verify+Hooks+PR安全门<br/>(4 Steps)"]
    H01 --> H04["WP-H04<br/>OpenAPI 3.0 契约层与<br/>前端契约漂移校验<br/>(4 Steps)"]
    H01 --> H05["WP-H05<br/>分层上下文、多工具适配与<br/>6 大高频垂直 Skill<br/>(4 Steps)"]
    H03 --> H06["WP-H06<br/>结构化 CLI --json 与<br/>项目级 MCP Server<br/>(4 Steps)"]
    H04 --> H06
    H05 --> H06
    H02 --> H07["WP-H07<br/>确定性 CRUD 生成器<br/>全业务服务泛化<br/>(4 Steps)"]
    H04 --> H07
    H06 --> H08["WP-H08<br/>AI Harness Eval 基准集与<br/>Docker 单版本全链路通测<br/>(4 Steps)"]
    H07 --> H08
    H08 --> H09["WP-H09<br/>四语 Wiki 同步、治理收口与<br/>前端镜像刷新<br/>(4 Steps)"]
```

| WP 编号 | 名称 | Step 数 | 前置依赖 | 核心交付物 | 关键退出门 |
|---|---|---|---|---|---|
| `WP-H01` | 基线冻结、ADR-0007、事实防漂移与历史 Lint 清零 | 4 | 无 | 计划 4 件套、`ADR-0007`、`fact-drift-check.mjs`、文档/Prometheus 纠偏、前端零债务收敛 | `fact:drift:check` 0 漂移 + 前端零告警 lint + `documentation` 门禁通过 |
| `WP-H02` | 后端机械式护栏（ArchUnit + Checkstyle + SpotBugs + JaCoCo） | 4 | `WP-H01` | `omni-common-archunit`、Checkstyle/SpotBugs/JaCoCo、29 模块违规清零 | 29 模块 `./mvnw clean install` 全绿 + 5 类违规负例必阻断 |
| `WP-H03` | 左移快速反馈环（`omni verify --changed` + Git Hooks + PR 安全扫描） | 4 | `WP-H01` | `omni verify` 增量路由、`.githooks/` + `omni hooks`、PR `security-and-hygiene` Job | 5 类 diff 路由单测通过 + 暂存敏感串被 `pre-commit` 拦截 |
| `WP-H04` | 机器可读 API 契约层（OpenAPI 3.0 离线导出 + 前端契约漂移校验） | 4 | `WP-H01` | `omni-common` 条件化 OpenAPI、17 服务离线导出、`omni contract export/gen-types/check/diff` | 17 服务合法 OpenAPI 快照 + 契约漂移负例必检出 |
| `WP-H05` | 上下文渐进式披露、多 Agent 工具适配与高频垂直 Skill 矩阵 | 4 | `WP-H01` | 根 `AGENTS.md` 瘦身 + 分层 `AGENTS.md`、`bootstrap.mjs` 适配 5+ 工具、6 垂直 Skill | 5 工具幂等与防覆盖通过 + 6 预设裁剪 AI 资产自洽 |
| `WP-H06` | 结构化 CLI（`--json`）与项目级 MCP Server（`tools/omni-mcp`） | 4 | `WP-H03`, `WP-H04`, `WP-H05` | CLI 统一 `--json` Schema、`tools/omni-mcp` 7 大受控工具、公开 MCP 模板 | MCP Client 端到端全工具调用通过 + 安全隔离负例通过 |
| `WP-H07` | 确定性 CRUD 生成器全业务服务泛化 | 4 | `WP-H02`, `WP-H04` | `modules.yaml` 元数据驱动全业务服务 CRUD、3 域 Golden 样例 | 3 域生成 → 后端全护栏编译 + 前端 build/lint + MySQL 迁移全绿 |
| `WP-H08` | AI Harness Eval 基准集、版本唯一核验与 Docker 单版本全链路通测 | 4 | `WP-H06`, `WP-H07` | `tools/omni-eval/` 8 任务评测集与确定性 Runner、全仓版本唯一终审、单版本替换与 8 阶段通测 | Eval Golden 8/8 全绿 + 镜像 ID 一致 + 悬空镜像 0 + 全链 0 失败 |
| `WP-H09` | 四语 Wiki 同步、治理文档升级与全站发布收官 | 4 | `WP-H08` | 事实文档 + `ai-harness-guide` 四语同步与 5 维审校、`omni-frontend` 单版本刷新 | `documentation` 全门禁 + VitePress 四语巡检 + 线上可访问 |

## 三、核心架构红线

1. **本地 Docker 唯一运行环境**：宿主机零应用进程，固定 `-p omni-stack` 与 `-p omni-stack-tools`，端口固定不漂移，严禁删业务数据卷。
2. **全仓版本唯一权威**：POM、CLI、Catalog、Seed Manifest、OpenAPI Manifest、`ai/manifest.yaml`、`docs-manifest.yaml`、本地运行镜像均遵循单一权威源。
3. **零妥协护栏底线**：不得放宽规则、删失败测试、大面积 `@SuppressWarnings`、暴露生产 Swagger UI 或伪造人工签核。
4. **每步必证、每层必测、每步必交接**：每 Step 产出 `EV-Hxx-Syy` 并刷新 [handoff.md](handoff.md)。
