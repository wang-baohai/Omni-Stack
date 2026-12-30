# 变更记录

只记录有依据的行为、兼容性和升级要求；提交细节由 Git 保留。没有已核验的正式发布标签，本文件不补造版本号。

## 未发布

- 完成 AI Harness 全能力升级（`AI-HARNESS-2026` / [ADR-0007](docs/adr/0007-ai-harness-guardrails-and-agent-tooling.md)）：
  - 后端全面接入机械式护栏：`omni-common-archunit`（18 服务全挂载）、Checkstyle 14.6.0、SpotBugs 4.10.5 与 JaCoCo 0.8.16，全 31 模块零违规清零；
  - 新增 `fact-drift-check.mjs` 源码-文档与全仓版本唯一性防漂移检查，补齐 Prometheus 18 目标（含 `omni-flight`/`omni-pricing`/`omni-booking`）并收敛前端 ESLint 零债务基线；
  - 新增左移增量验证 `omni verify --changed`、受控 `.githooks/`（`omni hooks install/check`）与 PR 必跑 `security-and-hygiene` CI 门禁；
  - 落地条件化 OpenAPI 3.0 自动配置（默认关闭生产零暴露）、17 服务 1,205 端点离线契约导出与 `omni contract export/gen-types/check/diff`；
  - 实施目录级分层 `AGENTS.md`、5 工具适配器（Codex/Qoder/Claude/Cursor/Copilot）、6 项垂直研发 Skill、统一 CLI `--json` 信封、项目级只读优先 stdio MCP Server（`tools/omni-mcp`）、全业务域 CRUD 生成器泛化及 8 任务 AI Harness Eval 基准集（`tools/omni-eval`）。
- README 调整为定位、能力、启动入口与导航，教学内容进入仓库 Wiki。
- 新增独立四语言文档站与单一正文投影、本地搜索和 Docker 入口。
- 文档人工复核绑定中文和译文摘要；源变化使旧签核失效，AI 审校记录与人工签核区分。
- 共享 AI 资产集中管理，工具发现入口与裁剪交付随规范源维护。
- 修正 CRM 客户概览的商机查询状态为契约定义的 OPEN；可靠消息页面只为 FAILED、DEAD_LETTER 提供重发操作，避免向仅允许这两态的接口发送 PENDING 请求。
- 修正工作流设计器的模型键、候选配置 XML 与多实例属性；普通身份启动时在同步候选解析前注入服务端确认的发起人，拒绝或清除客户端伪造的保留变量。现有运行实例保持其发布版本。
- 种子校验按五个正式工作流模型自然键取样，额外用户模型不再导致升级误报；期望数量、摘要和缺失种子失败门保留。已经执行的 Liquibase changeSet 未修改。
- 新增受控消息与备份恢复入口。逻辑恢复按九库表与迁移历史、八库稳定数据摘要核对；原始 SQL 和凭据保存在仓库外。

## 主干基线 fc165e3

该提交集成模块化脚手架、统一迁移与最终验收修复。兼容和验证范围见 [2026-10-08 验收结论](docs/evidence/final-acceptance.md)，背景见 [ADR-0001](docs/adr/0001-scaffold-upgrade-foundations.md)。该历史结论覆盖 P0 范围，不能代表本次文档站、全语言复核或新截图通过。
