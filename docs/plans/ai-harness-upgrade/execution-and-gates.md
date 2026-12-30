# 执行规范、本地 Docker 单版本控制、版本唯一性与验收门禁

本规范严格对齐 [AGENTS.md](../../../AGENTS.md)、[docs/repository-governance.md](../../repository-governance.md) 与 [CARGO-PRICING-2026 执行规范](../cargo-pricing-enhancement/execution-and-gates.md)，是 `AI-HARNESS-2026` 全部 9 个 WP / 36 Steps 的强制执行契约。

---

## 一、本地 Docker 单版本控制与就地替换规程

1. **宿主机零应用进程红线**：
   - 严禁在宿主机直接启动 Spring Boot、Vite、文档站或数据库；构建、测试、迁移、契约导出、MCP 联调、Eval 评分、文档构建与巡检一律在本地 Docker（`omni-stack` / `omni-stack-tools`）执行。
   - 固定端口不漂移：MySQL `3306`、Redis `6379`、Nacos `8080/8848/9848`、Frontend `3000`、18 个微服务业务端口 `8100–8117`、内部管理端口 `19900–19917`。
2. **工具容器隔离执行命令**：
   - 后端构建/单测/护栏：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw ...`
   - 前端构建/Lint/单测：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ...`
   - CLI / MCP / Eval / 扫描：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli ...`
   - 文档站与质量门禁：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation`
3. **单版本就地替换与镜像一致校验**：
   - 单服务构建：`docker compose -p omni-stack --profile full build <service>`
   - 无依赖就地替换：`docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build <service>`
   - 强一致校验：比对 `docker inspect --format '{{.Image}}' omni-stack-<service>-1` 与 `docker image inspect --format '{{.Id}}' <image-tag>`，确认完全一致。
   - 悬空清理：`docker image prune -f`（确认 `dangling_images=0`），**严禁删除或重建任何持久化业务数据卷**。

---

## 二、全仓版本唯一性（Single Version Authority）真值表

| 维度 | 唯一权威路径 | 强制校验机制 |
|---|---|---|
| 后端父 POM 与插件/依赖版本 | `omni-backend/pom.xml` | 子模块 POM 不得覆写受管版本号；`fact-drift-check.mjs` 校验 |
| CLI 与生成器/模板版本 | `tools/omni-cli/package.json`、`service-generator.ts`、`crud-generator.ts` | `cli` 单测 + `fact-drift-check.mjs` 校验一致 |
| 模块清单、端口与预设闭包 | `scaffold/catalog/modules.yaml`、`scaffold/presets/*.yaml` | `omni catalog validate` + `docs:preset:check` |
| 数据库迁移与种子版本 | `database/changelog/` + `database/seed/manifest.yaml` | Liquibase forward-only + SHA-256 摘要校验 |
| OpenAPI 契约快照版本 | `contracts/openapi/manifest.yaml` | `omni contract check` + SHA-256 校验 |
| 共享 AI 资产版本 | `ai/manifest.yaml` | `ai/adapters/bootstrap.mjs --check` |
| 四语文档与审校版本 | `docs/docs-manifest.yaml` + `docs/reference/reviews/*.json` | `docs:i18n:check` 严格门 |
| 本地 Docker 现役镜像版本 | `omni-stack` 各服务唯一 `:latest` 标签 | `docker inspect` 核对容器 `.Image` === 标签 `.Id` |

---

## 三、三层测试与验收体系

1. **第一层：Step 级单元测试与静态门禁**（每 Step 必跑）
   - 后端单测与护栏：`./mvnw -pl <modules> -am test checkstyle:check spotbugs:check`
   - 前端零债务门禁：`npm run lint`（`--max-warnings 0`）+ `npm run build` + `npm run test:unit`
   - CLI / MCP / Eval 单测：`npm test`（带 Ajv Schema 与负例断言）
2. **第二层：WP 级集成验证**（每 WP 最后一步必跑）
   - 真实容器跨模块编译/负向拦截验证、独立隔离目录预设裁剪与离线验证、真实 MCP 协议端到端调用、多域 CRUD 隔离 MySQL 迁移验证。
3. **第三层：最终 8 阶段全链路通测**（`WP-H08-S04` 必跑）
   - ① 事实漂移 0；② 29 模块全量构建+护栏；③ 前端零债务构建+单测+E2E 类型检查；④ `omni verify --changed` + `pre-commit` 敏感拦截；⑤ 17 服务 OpenAPI + `contract check`；⑥ 5 工具 `bootstrap --check` + MCP 7 工具实调；⑦ 3 域 CRUD + 6 预设结构/交付门禁；⑧ Eval Golden 8/8 + Prometheus 18 目标 UP。

---

## 四、交接与证据留存规则

- 每个 Step 完成后产出 `docs/evidence/ai-harness-upgrade/WP-Hxx/Syy.md`（编号 `EV-Hxx-Syy`），并立即刷新 [handoff.md](handoff.md) 的顶部状态指针、进度表、版本台账与时间线日志。
- 每个 WP 退出门通过后，在 `handoff.md` 固化 6 项标准交接块（退出门、已交付契约、单版本/版本唯一回执、下游约束、遗留风险、回滚边界）。
- 原始临时输出与凭据不得入库，交付前必过 `secret-scan.mjs`。
