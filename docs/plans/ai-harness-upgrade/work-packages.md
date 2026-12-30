# 详细工作包与 Step 任务书（WP-H01 ~ WP-H09，共 36 Steps）

> 每个 Step 严格闭环：**改造范围 → 核心实现要点 → Step 容器单测/门禁 → 验收证据（`EV-Hxx-Syy`）→ 刷新 `handoff.md` 交接**；每个 WP 最后一步必过 **WP 级集成验证** 与退出门审查。

---

## WP-H01：基线冻结、ADR-0007、事实防漂移与历史 Lint 清零（4 Steps）

- **目标**：冻结基线与 `ADR-0007`，上线自动化代码-文档事实防漂移校验，修平既有文档与 Prometheus 目标漂移，收敛前端零债务 ESLint 基线。
- **退出门**：`fact:drift:check` 0 漂移；前端 `npm run lint` 0 error / 0 warning；`documentation` 工具容器全门禁通过。

| Step | 名称与改动范围 | 核心实现要点 | Step 验证与证据 |
|---|---|---|---|
| `WP-H01-S01` | 基线快照、计划落盘与 `ADR-0007` 冻结（`docs/plans/ai-harness-upgrade/*`、`docs/adr/0007-*.md`） | 登记 Git HEAD、Docker 引擎与运行容器基线；落盘计划 4 件套与 `ADR-0007`；清理 `tools/omni-cli/dist/.tmp-agentC/` | 基线核验记录；证据 `EV-H01-S01` |
| `WP-H01-S02` | 源码-文档事实一致性检查器（`tools/omni-cli/scripts/fact-drift-check.mjs`、`tools/omni-cli/test/fact-drift-check.test.ts`） | 自动校验 `pom.xml`、`compose.apps.yaml`、`prometheus.yml`、`modules.yaml` 与 `architecture.md`、`observability.md`、`AGENTS.md` 中的模块数、管理端口、依赖覆盖度与唯一版本真值表 | `cli` 容器 `fact-drift-check.test.ts`（含正反例）；证据 `EV-H01-S02` |
| `WP-H01-S03` | 修平既有事实漂移与收敛零债务 Lint 基线（`docs/architecture.md`、`docs/observability.md`、`observability/prometheus/prometheus.yml`、`tools/omni-cli/scripts/lint-baseline.mjs`） | 修正 `architecture.md` 11.3 节 `11→14`、`observability.md` `15→18` 服务与端口 `19900–19917`；`prometheus.yml` 补齐 `omni-flight:19915`、`omni-pricing:19916`、`omni-booking:19917`；验证前端 `eslint --max-warnings 0` 零债务并收紧 `lint-baseline.mjs` 断言 | `frontend` 容器 `npm run lint && npm run build && npm run test:unit` + `fact-drift-check` 0 漂移；证据 `EV-H01-S03` |
| `WP-H01-S04` | **WP-H01 集成验证与门禁接入**（`tools/omni-cli/package.json`、`compose.tools.yaml`） | 注册 `fact:drift:check` 脚本并接入 `compose.tools.yaml` `documentation` 服务与 `test:quality-gates`；全量运行 `cli`、`frontend`、`documentation` 门禁 | 容器全门禁退出码 0；证据 `EV-H01-S04` |

---

## WP-H02：后端机械式护栏（ArchUnit + Checkstyle + SpotBugs + JaCoCo）（4 Steps）

- **目标**：把 `AGENTS.md` 与 `docs/backend-patterns.md` 的后端硬规范全面代码化为 ArchUnit + Checkstyle + SpotBugs 确定性检查，全仓 29 模块零违规通过。
- **前置条件**：`WP-H01` 退出门通过。
- **退出门**：`backend` 容器全 Reactor `./mvnw clean install` 全绿，5 类刻意违规负例 100% 被护栏拦截。

| Step | 名称与改动范围 | 核心实现要点 | Step 验证与证据 |
|---|---|---|---|
| `WP-H02-S01` | 父 POM 插件版本唯一化与共享护栏模块（`omni-backend/pom.xml`、`omni-backend/config/{checkstyle,spotbugs}/`、`omni-backend/omni-common-archunit/`） | 父 POM 统一锁定 ArchUnit、Checkstyle、SpotBugs、JaCoCo 唯一版本（JDK 25 兼容）；新建纯 `test` 用共享规则模块 `omni-common-archunit` | `./mvnw -pl omni-common-archunit -am test` 通过；证据 `EV-H02-S01` |
| `WP-H02-S02` | ArchUnit 规则全集与负例自测（`omni-common-archunit` + 业务服务测试挂载） | 固化 9 条核心架构规则（禁 `@Autowired` 字段注入、禁 `System.out`/`printStackTrace`、Controller 返回 `R<T>`、写端点 `@PreAuthorize`、Gateway/Servlet Redis 隔离、非 workflow 禁 Flowable、auth 禁 `@OperLog`、`serialVersionUID`、Service 分层）并附修复指引 | `ArchUnitNegativeGuardTest` 5 类反例全拦截；证据 `EV-H02-S02` |
| `WP-H02-S03` | Checkstyle + SpotBugs + JaCoCo 落地与存量清零（`omni-backend/**`） | Checkstyle 强校验禁通配符导入（保留 Controller 注解包白名单）与 `// TODO: [module]`；SpotBugs 开启高置信度检查；JaCoCo 输出报告；最小修复全仓存量违规至零 | 全模块 `checkstyle:check spotbugs:check test` 0 违规；证据 `EV-H02-S03` |
| `WP-H02-S04` | **WP-H02 集成验证**（全 Reactor 构建 + 服务模板同步） | 更新 `scaffold/templates/service/backend/ServiceSkeletonContractTest.java.hbs` 继承 `omni-common-archunit`；`backend` 容器跑通全模块 `./mvnw clean install` | 全部子模块 `BUILD SUCCESS`；证据 `EV-H02-S04` |

---

## WP-H03：左移快速反馈环（`omni verify --changed` + Git Hooks + PR 安全扫描）（4 Steps）

- **目标**：提供按 `git diff` 自动计算最小验证集的增量命令 `omni verify --changed`，落地版本受控 `.githooks/`，并将安全与卫生扫描升级为 PR CI 必跑 Job。
- **前置条件**：`WP-H01` 退出门通过。
- **退出门**：5 类 diff 路由单测通过；`pre-commit` 实测阻断敏感串提交；PR CI `security-and-hygiene` 本地演练通过。

| Step | 名称与改动范围 | 核心实现要点 | Step 验证与证据 |
|---|---|---|---|
| `WP-H03-S01` | 增量验证路由命令（`tools/omni-cli/src/verify.ts`、`src/cli.ts`、`test/verify.test.ts`） | 基于 `git diff` + `pom.xml` 依赖图 + `modules.yaml` 自动路由受影响后端模块、前端构建/Lint/单测、Seed 摘要、Docs/Drift 校验与 `secret-scan`，支持 `--changed`、`--base`、`--scope`、`--dry-run`、`--json` | `verify.test.ts` 覆盖 5 类变更矩阵；证据 `EV-H03-S01` |
| `WP-H03-S02` | 受控 Git Hooks 与安装/校验命令（`.githooks/{pre-commit,commit-msg}`、`tools/omni-cli/src/hooks.ts`） | `pre-commit` 跑 `secret-scan --staged` + 变更 Seed 摘要与 YAML 校验；提供 `omni hooks install` / `omni hooks check` | `hooks.test.ts` + 临时仓伪造 JWT 阻断实测；证据 `EV-H03-S02` |
| `WP-H03-S03` | PR CI 安全与卫生门禁升级（`.github/workflows/quality.yml`） | 新增 PR 必跑 `security-and-hygiene` Job，串联 `secret:scan`、`fact:drift:check`、`catalog validate`、`bootstrap --check` 与 Seed manifest 完整性校验 | 本地 `cli` 容器完整跑通 Job 命令链；证据 `EV-H03-S03` |
| `WP-H03-S04` | **WP-H03 集成验证** | 实测 `omni verify --changed --dry-run` 与真实容器执行、验证 `preset create` 生成物正确携带 `.githooks/` | 集成回归全绿；证据 `EV-H03-S04` |

---

## WP-H04：机器可读 API 契约层（OpenAPI 3.0 离线导出 + 前端契约漂移校验）（4 Steps）

- **目标**：为全部 17 个 Servlet 微服务建立确定性离线 OpenAPI 3.0 契约，生成前端 `.d.ts` 参考类型并支持自动化前后端契约漂移检查。
- **前置条件**：`WP-H01` 退出门通过。
- **退出门**：17 个 Servlet 服务导出合法 OpenAPI JSON；`omni contract check` 通过；生产默认不暴露 Swagger UI。

| Step | 名称与改动范围 | 核心实现要点 | Step 验证与证据 |
|---|---|---|---|
| `WP-H04-S01` | 条件化 OpenAPI 自动配置（`omni-backend/pom.xml`、`omni-common/.../openapi/`） | 父 POM 锁定 `springdoc-openapi` 唯一版本；默认 `omni.openapi.enabled=false`；定制 `LocalDateTime` 与十进制字符串金额 Schema 规则及内外部接口分组 | `OmniOpenApiAutoConfigurationTest` 通过；证据 `EV-H04-S01` |
| `WP-H04-S02` | 17 个 Servlet 服务离线导出器与快照（`contracts/openapi/<service>.json`、`contracts/openapi/manifest.yaml`） | 在测试 classpath 无 DB/Redis/Nacos 依赖下离线导出键排序确定性的 OpenAPI 3.0 JSON 及 SHA-256 清单 | `backend` 容器导出 17/17 服务合法 JSON；证据 `EV-H04-S02` |
| `WP-H04-S03` | CLI 契约命令与漂移检查（`tools/omni-cli/src/contract.ts`、`omni-frontend/src/types/generated/`） | 实现 `omni contract export / gen-types / check / diff`；静态校验 `omni-frontend/src/api/*.ts` 的路径、方法与核心字段契约 | `contract.test.ts` 覆盖 3 类漂移负例拦截；证据 `EV-H04-S03` |
| `WP-H04-S04` | **WP-H04 集成验证** | 修平首次契约扫描发现的前后端偏差；验证生产默认不暴露 `/v3/api-docs`；将 `omni contract check` 接入 `omni verify` 与 CI | 契约全绿 + 安全负例通过；证据 `EV-H04-S04` |

---

## WP-H05：上下文渐进式披露、多 Agent 工具适配与高频垂直 Skill 矩阵（4 Steps）

- **目标**：拆分膨胀的根 `AGENTS.md` 实现按目录按需加载；扩展适配器覆盖 5+ 主流 AI 工具；新增 6 个高频垂直研发 Skill。
- **前置条件**：`WP-H01` 退出门通过。
- **退出门**：全部 5 工具幂等/防覆盖测试通过；6 预设裁剪产物各自独立发现适用 Skill。

| Step | 名称与改动范围 | 核心实现要点 | Step 验证与证据 |
|---|---|---|---|
| `WP-H05-S01` | 上下文渐进式披露拆分（根 `AGENTS.md` + `omni-backend/`、`omni-frontend/`、`database/`、`tools/omni-cli/` 及领域子目录 `AGENTS.md`） | 根 `AGENTS.md` 精简为全局红线、公共命令与导航；子域专属约束下沉至对应目录，保持单一事实与 `<!-- omni:modules:* -->` 裁剪兼容 | `preset-generator.test.ts` + `docs:links:check` 全绿；证据 `EV-H05-S01` |
| `WP-H05-S02` | 多 Agent 适配器升级（`ai/adapters/bootstrap.mjs`、`bootstrap.test.mjs`、`.gitignore`） | 支持 `codex`、`qoder`、`claude`、`cursor`、`copilot` 及 `all`；嵌入 SHA-256 防用户篡改保护，支持 `--apply` / `--check` | `bootstrap.test.mjs` 全工具全场景通过；证据 `EV-H05-S02` |
| `WP-H05-S03` | 6 大高频垂直 Skill 建设（`ai/skills/omni-{add-permission,liquibase-migration,mq-outbox,data-scope,crud-scaffold,docker-debug}/SKILL.md`、`ai/manifest.yaml`） | 逐一编写强可执行、带负例校验清单的 Skill，在 `ai/manifest.yaml` 登记唯一版本、模块归属与 SHA-256 | `ai/manifest.yaml` 与链接检查通过；证据 `EV-H05-S03` |
| `WP-H05-S04` | **WP-H05 集成验证** | 生成 5 套典型预设到隔离目录，离线独立执行 `bootstrap.mjs --tool=all --apply` 与 `--check`，验证裁剪后无越界依赖 | 多预设独立发现测试全绿；证据 `EV-H05-S04` |

---

## WP-H06：结构化 CLI（`--json`）与项目级 MCP Server（4 Steps）

- **目标**：统一 CLI 结构化 JSON 输出并封装轻量只读优先的项目级 MCP Server，让 AI Agent 可通过标准协议直接查拓扑、跑增量验证、查契约/漂移与查观测。
- **前置条件**：`WP-H03`、`WP-H04`、`WP-H05` 退出门通过。
- **退出门**：CLI `--json` 全部通过 Ajv Schema 校验；MCP Server 7 大工具协议端到端调用全绿。

| Step | 名称与改动范围 | 核心实现要点 | Step 验证与证据 |
|---|---|---|---|
| `WP-H06-S01` | CLI 全局 `--json` 信封契约（`tools/omni-cli/src/{cli,json-output}.ts`、`scaffold/schemas/cli-output.schema.json`） | 为全部只读与验证类命令输出稳定 JSON 信封（`schemaVersion`、`ok`、`summary`、`data`、`findings[]`、`nextActions[]`），stdout 纯 JSON、stderr 走诊断日志 | `cli-json-output.test.ts` Schema 全绿；证据 `EV-H06-S01` |
| `WP-H06-S02` | 项目级 MCP Server（`tools/omni-mcp/`） | 使用 `@modelcontextprotocol/sdk`（stdio）实现 7 工具：`omni_catalog_query`、`omni_verify_changed`、`omni_fact_drift_check`、`omni_contract_diff`、`omni_seed_manifest`、`omni_docker_inspect`、`omni_observability_query`，内置路径隔离与日志脱敏 | `tools/omni-mcp` 单元测试与安全负例全绿；证据 `EV-H06-S02` |
| `WP-H06-S03` | MCP 公开模板、工具镜像与预设交付（`ai/mcp/omni-mcp.template.json`、`docker/tools/Dockerfile`、`preset-generator.ts`） | 模板不含个人绝对路径与密钥；更新工具镜像与预设生成器同步携带 `tools/omni-mcp` | `preset-generator.test.ts` 通过；证据 `EV-H06-S03` |
| `WP-H06-S04` | **WP-H06 集成验证** | `cli` 容器内起真实 MCP 进程，使用 MCP Client 逐一调用 7 个工具并断言返回结构与边界拦截 | MCP 协议端到端实测通过；证据 `EV-H06-S04` |

---

## WP-H07：确定性 CRUD 生成器全业务服务泛化（4 Steps）

- **目标**：通过 `modules.yaml` 元数据驱动 `generate crud` 覆盖所有 `omni-common-service` 业务微服务，生成代码默认满足 ArchUnit、Checkstyle、SpotBugs 与 OpenAPI 规范。
- **前置条件**：`WP-H02`、`WP-H04` 退出门通过。
- **退出门**：3 个不同业务域（`procurement`、`crm`、`inventory`）独立生成 → 后端全护栏编译 → 前端 build/lint → MySQL 迁移全绿。

| Step | 名称与改动范围 | 核心实现要点 | Step 验证与证据 |
|---|---|---|---|
| `WP-H07-S01` | 元数据驱动 CRUD 约定（`scaffold/schemas/module.schema.json`、`scaffold/catalog/modules.yaml`、`tools/omni-cli/src/crud-generator.ts`） | 为所有 `omni-common-service` 业务模块补齐 `crudTarget` 元数据；移除 `SUPPORTED_MODULES` 硬编码仅限 `procurement` 限制 | `catalog.test.ts` + `crud-spec.test.ts` 全绿；证据 `EV-H07-S01` |
| `WP-H07-S02` | CRUD 模板对齐护栏与 OpenAPI（`crud-generator.ts`、`CRUD_TEMPLATE_VERSION=1.2.0`） | 升级模板产物严格符合 ArchUnit/Checkstyle/SpotBugs/OpenAPI 约定与 Seed 摘要同步 | `crud-generator.test.ts` + 幂等重跑验证；证据 `EV-H07-S02` |
| `WP-H07-S03` | 多域规格样例与 Golden 矩阵（`scaffold/specs/{crm-campaign,inventory-bin-zone}.yaml`、`scripts/crud-golden.mjs`） | 新增含 DataScope 与仅租户非 DataScope 两类新规格并纳入 Golden 矩阵回归 | `test:crud-golden` 3 域全绿；证据 `EV-H07-S03` |
| `WP-H07-S04` | **WP-H07 集成验证** | 在隔离生成工程内对 3 域执行 `generate crud --apply` → 后端全护栏构建 → 前端 `lint+build` → 隔离 MySQL 迁移验收 | 3/3 域端到端全绿；证据 `EV-H07-S04` |

---

## WP-H08：AI Harness Eval 基准集、版本唯一核验与 Docker 单版本全链路通测（4 Steps）

- **目标**：建立可量化的 8 任务 AI Harness Eval 基准集，完成全仓 8 维版本唯一终审、本地 Docker 单版本替换与 8 阶段端到端通测。
- **前置条件**：`WP-H06`、`WP-H07` 退出门通过。
- **退出门**：Eval Golden 8/8 全绿；版本唯一核验 0 冲突；容器镜像 ID 100% 一致且 `dangling_images=0`；8 阶段通测 0 失败。

| Step | 名称与改动范围 | 核心实现要点 | Step 验证与证据 |
|---|---|---|---|
| `WP-H08-S01` | 8 任务 Eval 基准集（`tools/omni-eval/tasks/E01..E08/`、`schema/eval-task.schema.json`） | 定义涵盖迁移权限、跨租户修复、契约同步、MQ Outbox、多域 CRUD、护栏自纠偏、观测排障、预设交付 8 个任务的初始化补丁、Golden 补丁与确定性 Grader | Ajv Schema 全检通过；证据 `EV-H08-S01` |
| `WP-H08-S02` | 确定性 Eval Runner（`tools/omni-eval/run-eval.mjs`、`test/eval-runner.test.ts`） | 隔离工作区容器执行 `--mode=golden` 与 `--mode=workspace`，输出 `eval-report.json`，并包含坏补丁必判 FAIL 负例校验 | Golden 8/8 通过 + 坏补丁负例 FAIL；证据 `EV-H08-S02` |
| `WP-H08-S03` | 全仓版本唯一终审与本地 Docker 单版本替换 | 逐项核验 8 维版本真值表；单版本重建 `omni-stack-tools:local` 与受影响 `omni-stack` 容器并核对 `docker inspect` 镜像 ID 一致，`docker image prune -f` 清悬空镜像 | 版本台账 + 镜像 ID 一致回执；证据 `EV-H08-S03` |
| `WP-H08-S04` | **WP-H08 最终 8 阶段全链路通测** | 串行跑通 `fact-drift` → 29 模块全量构建护栏 → 前端零债务构建单测 → `verify`+`pre-commit` → 17 服务 OpenAPI+契约 → 5 工具适配器+MCP 7 工具 → 3 域 CRUD+6 预设门禁 → Eval 8/8+Prometheus 18 目标验收 | 8/8 阶段 0 失败终验回执；证据 `EV-H08-S04` |

---

## WP-H09：四语 Wiki 同步、治理文档升级与全站发布收官（4 Steps）

- **目标**：同步更新全部事实文档、四语 Wiki 与 `CHANGELOG.md`，完成 5 维审校证据登记与全站发布门禁，单版本刷新 `omni-frontend` 容器完成交付。
- **前置条件**：`WP-H08` 退出门通过。
- **退出门**：`documentation` 全门禁 + VitePress 四语浏览器巡检全绿；`omni-frontend` 线上 `/wiki/` 可访问且镜像一致。

| Step | 名称与改动范围 | 核心实现要点 | Step 验证与证据 |
|---|---|---|---|
| `WP-H09-S01` | 事实文档、治理说明与中文权威 Wiki 升级（`docs/*.md`、`ai/README.md`、`CHANGELOG.md`、新增 `docs/wiki/ai-harness-guide.md`） | 同步所有新增护栏、增量验证、OpenAPI 契约、多工具适配、MCP、多域 CRUD 与 Eval 说明 | `docs:links:check` + `fact:drift:check` 全绿；证据 `EV-H09-S01` |
| `WP-H09-S02` | 四语译文同步与 5 维 AI 审校登记（`en-US`/`ja-JP`/`ko-KR`、`docs/reference/reviews/*.json`、`docs/docs-manifest.yaml`） | 逐篇同步三语译文，按 `ADR-0005`（Antigravity 授权）完成 5 维语义审校与 LF SHA-256 绑定，刷新审校队列 | `docs:i18n:check` 严格门通过；证据 `EV-H09-S02` |
| `WP-H09-S03` | 全量文档门禁与 VitePress 四语浏览器巡检（`documentation` 工具容器） | 运行 `docs test`、`docs:preset:check`、`docs:quality`、`fact:drift:check`、`test:quality-gates`、`npm run build` 与 `browser-check.mjs` 四语巡检 | 全部门禁退出码 0；证据 `EV-H09-S03` |
| `WP-H09-S04` | `omni-frontend` 单版本刷新与最终验收收官（`docs/evidence/ai-harness-upgrade/final-acceptance.md`、`handoff.md`） | 单版本构建并就地替换 `omni-frontend` 容器，核对镜像 ID 与 `localhost:3000/wiki/` 四语巡检；落盘终验报告并关闭交接账本 | 终验报告 + `handoff.md` `ALL DONE`；证据 `EV-H09-S04` |
