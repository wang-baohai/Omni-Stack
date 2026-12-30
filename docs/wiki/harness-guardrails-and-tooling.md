# 工程护栏与 Agent 工具链实战

本文面向首次接入 Omni-Stack 的开发者与 AI 编码代理维护者，回答“**拿到仓库后怎么 5 分钟接入全部工程护栏与工具链，以及被护栏拦截后如何快速排错**”。全仓能力基线与设计边界见[Omni-Stack 的实际 Harness](harness-omni-stack-practice.md)，架构与决策依据见 `docs/adr/0007-ai-harness-guardrails-and-agent-tooling.md`。

## 端到端闭环总览

从首次克隆仓库到代码提交与单版本容器交付，Omni-Stack 用 5 个机械化阶段串起 AI 研发闭环：

```mermaid
flowchart LR
    S1["1. 本地接入<br/>omni hooks + bootstrap"] --> S2["2. 上下文与工具<br/>分层 AGENTS + MCP 7 工具"]
    S2 --> S3["3. 编码与生成<br/>6 垂直 Skill + 多域 CRUD"]
    S3 --> S4["4. 左移校验<br/>verify --changed + pre-commit"]
    S4 --> S5["5. 硬门禁与评估<br/>ArchUnit/SpotBugs + OpenAPI + Eval"]
    S5 -->|"任一门禁失败"| S3
    S5 -->|"全绿通过"| S6["6. 单版本交付<br/>Docker 就地替换 + 四语 Wiki"]
```

## 5 分钟首次接入步骤

所有构建、测试与文档门禁统一在本地 Docker 工具容器（`compose.tools.yaml`）中执行，不在宿主机直接启动 Spring Boot、Vite 或 VitePress。

### 第 1 步：安装版本受控 Git 钩子

将仓库内置的 `.githooks/pre-commit` 与 `.githooks/commit-msg` 激活到当前本地仓库，提交前自动拦截硬编码密钥、JWT 令牌及未同步种子摘要：

```bash
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- hooks install
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- hooks check
```

### 第 2 步：一键派生当前使用的 AI 编码工具配置

`ai/` 是全部 AI 资产的唯一规范源，可通过 `bootstrap.mjs` 一键派生到 Codex、Qoder、Claude Code、Cursor 或 GitHub Copilot，且内置 SHA-256 校验（检测到手工修改时拒绝覆盖）：

```bash
# 预览将生成的派生入口（支持 codex / qoder / claude / cursor / copilot / all）
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node /workspace/ai/adapters/bootstrap.mjs --tool=all --check

# 执行派生写入
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node /workspace/ai/adapters/bootstrap.mjs --tool=all --apply
```

- 根 [AGENTS.md](../../AGENTS.md) 仅保留全局红线与公共命令，具体目录规则会在进入 `omni-backend/`、`omni-frontend/`、`database/`、`tools/omni-cli/` 及核心服务时按需读取局部 `AGENTS.md`。
- 6 个高频垂直开发技能位于 `ai/skills/`（权限变更、Liquibase 迁移、MQ Outbox、DataScope、CRUD 生成、Docker 排障），目录与版本索引见 [ai/README.md](../../ai/README.md)。

### 第 3 步：挂载项目级 MCP Server（7 个只读工程工具）

参考公共模板 `ai/mcp/omni-mcp.template.json`，在支持 MCP 的客户端中配置 `tools/omni-mcp/server.mjs`（零外部依赖 stdio JSON-RPC 2.0，内置工作区路径隔离与敏感值脱敏）。挂载后，Agent 可直接调用以下 7 个确定性工具，而无需靠猜目录或拼长命令：

| MCP 工具名 | 作用 | 底层事实源 |
|---|---|---|
| `omni_catalog_query` | 查询模块拓扑、依赖、端口、MQ 与预设组合 | `scaffold/catalog/modules.yaml` |
| `omni_verify_changed` | 按 `git diff` 计算最小增量验证计划（dry-run） | `tools/omni-cli` `verify` |
| `omni_fact_drift_check` | 校验模块数、Prometheus 目标与事实文档是否漂移 | `fact-drift-check.mjs` |
| `omni_contract_diff` | 检查 OpenAPI 3.0 契约与前端生成类型偏差 | `contracts/openapi/` |
| `omni_seed_manifest` | 读取数据库种子 LF SHA-256 与最新迁移基线 | `database/seed/manifest.yaml` |
| `omni_docker_inspect` | 只读查询 `omni-stack` 容器健康与镜像版本 | 本地 Docker Engine |
| `omni_observability_query` | 查询 Prometheus 18 服务监控抓取目标与端口映射 | `observability/prometheus/prometheus.yml` |

### 第 4 步：日常修改后的快速验证闭环

改动代码或文档后，按“最小增量 → 契约 → 回归评估”的顺序执行：

```bash
# 1. 按 git diff 自动路由最小检查集（加 --dry-run 可先预览）
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- verify --changed

# 2. 检查 17 个 Servlet 服务（1,205 端点）OpenAPI 3.0 契约与前端类型对齐
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- contract check --json

# 3. 执行 8 任务 AI Harness 确定性回归评估（含坏工作区负面陷阱校验）
docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli node /workspace/tools/omni-eval/run-eval.mjs --mode=golden
```

如需在任意 `omni-common-service` 业务域（如 `procurement`、`crm`、`inventory`）生成标准前后端 CRUD，使用 `omni generate crud --spec <spec.yaml> --check` 预览后再 `--apply`。

## 护栏报错速查表

所有约束均已代码化为编译期、测试期或提交期硬门禁，严禁通过删除测试、放宽断言或关闭插件绕过。遇到拦截时按表定位标准修法：

| 拦截门禁 | 典型报错特征 | 规则来源 | 标准修法 |
|---|---|---|---|
| ArchUnit 1.5.1 | `@Autowired` field injection / Controller 未返回 `R<T>` / 写接口缺少 `@PreAuthorize` / 缺 `serialVersionUID` | `omni-common-archunit`（全 18 服务 `ArchitectureGuardTest`） | 改为 `@RequiredArgsConstructor` + `private final` 构造注入；统一包装 `R<T>`；补齐 `resource:action` 权限注解与 `serialVersionUID = 1L` |
| ArchUnit Redis / 域隔离 | WebFlux 网关引入阻塞 Redis / 非 workflow 模块依赖 Flowable / `omni-auth` 使用 `@OperLog` | `OmniArchitectureRules.java` | 网关仅依赖 `omni-common-redis-reactive`；跨服务审批走 MQ 或内部接口；认证日志由登录审计体系承载 |
| Checkstyle 14.6.0 | 通配符导入（`import ...*`）/ `System.out` 或 `printStackTrace` / 裸 `TODO` 无模块前缀 | `omni-backend/config/checkstyle/checkstyle.xml` | 展开显式导入（仅 Controller 注解包豁免）；改用 `@Slf4j`；按 `// TODO: [module] 描述` 补齐归属 |
| SpotBugs 4.10.5 | `NP_NULL_ON_SOME_PATH` / `DMI_RANDOM_USED_ONLY_ONCE` / `DM_BOXED_PRIMITIVE_FOR_PARSING` / 非法动态 SQL | `omni-backend/config/spotbugs/spotbugs-exclude.xml` | 显式空值校验并抛出语义化异常；将 `SecureRandom` 提升为 `private static final`；改用 `Long.parseLong`；参数化查询或严格白名单正则校验 |
| 前端 ESLint 零债务 | 任意 warning 或分号/类型错误（`--max-warnings 0`） | `omni-frontend/eslint.config.mjs`、`lint-baseline.mjs` | 直接修复全部 error 与 warning；生成类型文件遵循无分号风格（`semi: never`） |
| 事实防漂移 | `fact-drift-check` 报告模块数、管理端口、Prometheus 目标或父 POM 版本漂移 | `tools/omni-cli/scripts/fact-drift-check.mjs` | 同步更新 [架构与工程事实](../architecture.md)、[可观测性与监控](../observability.md)、`prometheus.yml` 与父 `pom.xml` 单一版本权威 |
| OpenAPI 契约检查 | `omni contract check` 提示端点快照过期或前端调用路径漂移 | `contracts/openapi/manifest.yaml` | 运行 `omni contract export` 与 `omni contract gen-types` 刷新快照并修正前端 API 路径；确认生产默认保持 `omni.openapi.enabled=false` |
| Git Hook / 安全扫描 | `pre-commit` 退出码 1，`secret-scan` 命中 JWT / 私钥 / 凭证模式 | `.githooks/pre-commit`、`secret-scan.mjs` | 移除真实凭据并改由 `.env` 环境变量注入；测试用例使用明确无害的占位构造，切勿使用 `--no-verify` 跳过 |
| 文档与四语门禁 | `docs-quality` 或 `docs-review-queue` 报告源摘要漂移或译文未同步 | `docs/docs-manifest.yaml`、`ADR-0005` | 同步更新 `en-US` / `ja-JP` / `ko-KR` 译文，落盘 5 维审校证据 JSON，刷新 manifest 并执行 `docs-review-queue.mjs --generate` |

## 下一步阅读

- 回到全局能力边界：[Omni-Stack 的实际 Harness](harness-omni-stack-practice.md)
- 了解事实文档与摘要失效机制：[工程事实维护与失效](harness-fact-maintenance.md)
- 跟着跑一遍完整二开任务：[使用 Harness 做二次开发](harness-secondary-development.md)
