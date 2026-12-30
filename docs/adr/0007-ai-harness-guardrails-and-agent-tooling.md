# ADR-0007：AI Harness 机械式护栏、契约层与多 Agent 工具面架构决策

- 状态：Accepted
- 决策日期：2026-12-30
- 适用起点：主干基线 `6e8b59ff09d6e4c8ed7edc4d7b7fc5a9a7c13846`（计划 `AI-HARNESS-2026`）
- 依据：项目所有者于 2026-12-30 批准一次性补全 AI Harness 研发脚手架的全部短板，执行约束对齐既有 `CARGO-PRICING-2026`
- 关系：补充 [ADR-0001](0001-scaffold-upgrade-foundations.md)、[ADR-0002](0002-repository-wiki-and-ai-assets.md) 与 [ADR-0005](0005-authorized-antigravity-translation-review.md)，不削弱既有安全、租户、迁移或四语复核规则

## 背景

Omni-Stack 已具备完整的微服务平台、事务型 CLI 脚手架、容器化构建工具链、Liquibase 迁移与四语文档质量门禁。但在面向 AI Agent 高可靠自治研发的维度上，仍存在 7 类关键缺口：后端硬规范仅靠文本约束缺乏机械护栏、缺少机器可读 OpenAPI 契约与前后端漂移检查、缺乏左移增量验证与 Git Hooks、AI 资产与多工具适配面偏窄且根上下文膨胀、缺少项目级结构化 CLI/MCP 工具面、CRUD 生成器仅限 `procurement` 单模块试点，以及缺乏 Harness 自动化评测基准（Eval Suite）与代码-文档事实漂移检测。

## 决策

| ID | 决策项 | 关键约束与单一权威源 |
|---|---|---|
| D-H01 | 全仓版本唯一性（Single Version Authority） | 后端依赖与静态分析插件唯一归 `omni-backend/pom.xml`；CLI/模板版本唯一归 `tools/omni-cli/package.json` 与生成器常量；模块/预设/CRUD 元数据唯一归 `scaffold/catalog/modules.yaml`；种子摘要唯一归 `database/seed/manifest.yaml`；AI 资产唯一归 `ai/manifest.yaml`；文档签核唯一归 `docs/docs-manifest.yaml`；本地 Docker 仅保留每服务单版本现役标签并核验镜像 ID 一致。 |
| D-H02 | 源码-文档事实防漂移门禁 | 引入 `tools/omni-cli/scripts/fact-drift-check.mjs`，直接从 `pom.xml`、`compose.apps.yaml`、`observability/prometheus/prometheus.yml` 与 `modules.yaml` 校验文档中的模块数、端口与依赖统计，接入 `documentation` 与 PR CI 门禁。 |
| D-H03 | 后端机械式护栏 | 父 POM 统一锁定并接入 ArchUnit（经共享测试模块 `omni-common-archunit`）、Checkstyle、SpotBugs 与 JaCoCo，将 `AGENTS.md` 硬约束代码化且每条规则提供明确修复指引；不通过放宽规则或豁免基线换取通过。 |
| D-H04 | 左移增量验证与受控 Git Hooks | CLI 新增 `omni verify --changed` 按 `git diff` 推导最小受影响集合并路由至 `omni-stack-tools` 容器执行；引入版本受控 `.githooks/`（`omni hooks install/check`）与 PR CI 必跑 `security-and-hygiene` Job，使 `secret-scan` 不再仅限于手动触发。 |
| D-H05 | 机器可读 OpenAPI 3.0 离线契约层 | `omni-common` 提供默认关闭（`omni.openapi.enabled=false`）的条件化 OpenAPI 配置；各 Servlet 服务通过离线测试导出排序确定性的 `contracts/openapi/<service>.json`；生产与 Gateway 公开路径绝不暴露 Swagger UI；`omni contract` 提供 TS 类型生成与前后端契约漂移检查。 |
| D-H06 | 上下文渐进式披露与多 Agent 适配 | 根 `AGENTS.md` 瘦身为全局红线与导航索引，子域约束下沉至目录级 `AGENTS.md`；`ai/adapters/bootstrap.mjs` 扩展适配 `codex`、`qoder`、`claude`、`cursor`、`copilot`，保留 SHA-256 防覆盖保护；新增 6 个高频垂直研发 Skill。 |
| D-H07 | 结构化 CLI（`--json`）与项目级 MCP Server | CLI 只读/校验命令提供统一 `--json` Schema 信封；新增 `tools/omni-mcp/` 基于 stdio 暴露只读优先的受控工具集，公开模板 `ai/mcp/omni-mcp.template.json` 零密钥、零个人绝对路径并随预设裁剪交付。 |
| D-H08 | 确定性 CRUD 生成器全业务域泛化 | 解除 `crud-generator.ts` 的 `procurement` 硬编码限制，改由 `modules.yaml` 的 `crudTarget` 元数据驱动覆盖所有 `omni-common-service` 业务服务，生成物默认满足 ArchUnit、Checkstyle、SpotBugs 与 OpenAPI 契约。 |
| D-H09 | AI Harness Eval 基准集 | 新增 `tools/omni-eval/` 8 任务隔离评测集与确定性 Grader（`--mode=golden` 回归自洽 + `--mode=workspace` 评分），量化度量 Harness 改动对一次通过率与违规拦截的真实收益。 |

## 后果与复审

- 新增的护栏、契约导出与评测工具均运行在 `omni-stack-tools` 隔离容器内，不引入宿主机运行时依赖，不改变生产微服务业务边界或认证协议。
- 未来升级 JDK、Spring Boot、MCP SDK 或新增业务微服务时，需同步通过 `fact-drift-check`、ArchUnit、OpenAPI 导出与 Eval Golden 门禁；若架构约束变化，须新增 ADR 替代对应条款。
