# 执行规范、本地 Docker 单版本控制与测试验收门禁

本规范严格遵循 Omni-Stack 仓库既有治理准则（`AGENTS.md`、`docs/plans/erp/business/execution.md`），确保 `CARGO-PRICING-2026` 的每一步改造均**可验证、可回滚、可交接、可落地**。

---

## 一、本地 Docker 单版本控制与就地替换规程

1. **宿主机零应用进程红线**：
   - 严禁在宿主机直接启动 Spring Boot、Vite 或独立文档服务；所有构建、测试、数据库迁移、业务运行时与浏览器采图均在本机 Docker 内执行。
   - 固定本地项目名 `omni-stack`（应用栈）与 `omni-stack-tools`（工具构建栈）；MySQL 固定端口 `3306`，`omni-pricing` 固定 `8116`，`omni-booking` 固定 `8117`，`omni-frontend` 固定 `3000`，不自动漂移。
2. **标准替换顺序（防契约断裂）**：
   > **Liquibase 迁移（`omni-db-migrator`） → 兼容服务端（`omni-pricing`） → 消费方（`omni-booking`） → 前端与内嵌 Wiki（`omni-frontend`）**
3. **单版本就地替换与镜像一致校验命令**：
   - 构建单服务镜像：`docker compose -p omni-stack --profile full build <service>`
   - 就地无依赖替换：`docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build <service>`
   - 校验运行容器镜像 ID 与标签一致：对比 `docker inspect --format '{{.Image}}' omni-stack-<service>-1` 与 `docker image inspect --format '{{.Id}}' <image-tag>`，确认完全一致。
   - 清理被替换的悬空镜像（`docker image prune -f`），**严禁删除或重建持久化业务数据卷**。
4. **数据库迁移单版本纪律**：
   - 所有表结构变更必须为 `database/changelog/pricing/` 下的前向增量 YAML（`0003` ~ `0007`），严禁修改已执行的历史 changeSet。
   - 任何 `scripts/sql/seed/*.sql` 权限或种子变更必须同步刷新 `database/seed/manifest.yaml` 的 SHA-256 与断言行数，并通过 `omni-db-migrator` 校验。

---

## 二、三层测试与质量验证体系

### 2.1 第一层：Step 级单元测试（每个 Step 完成必跑）
- **后端模块单测**（在 `omni-stack-tools` `backend` 容器执行）：
  - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-pricing -am test`
  - 若涉及 `omni-booking` 契约改造，追加 `-pl omni-pricing,omni-booking -am test`。
  - 覆盖要求：所有核心算法（汇率三跳、区域精度、分组 `EXCLUDE`、8 类计价公式、零漂移分摊、`ZDTH` 特货就高、优选阻断、M 级零单价、杂费 `ALL-IN`/排除、Excel 预检、违约金阶梯）均需 JUnit 5 + Mockito 独立单测，含边界与异常分支。
- **前端构建与静态门禁**（在 `omni-stack-tools` `frontend` 容器执行）：
  - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run build`（`vue-tsc` + Vite）
  - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run lint`（零错误）
  - 新增/修改前端词条后运行 `tools/omni-cli` 的 `npm run ui:i18n:check`。

### 2.2 第二层：WP 级集成测试（每个 WP 末尾必跑）
- **真实 MySQL / Redis / RocketMQ 集成测试**：每个涉及 DB/缓存/MQ 的 WP 均须编写并执行对应的 `*MysqlIT`（验证真实 SQL、索引、乐观锁重试、事务回滚、`TenantLine` 跨租户零越界、Outbox/Inbox 幂等去重、Redis 熔断降级）。
- **全反应器编译校验**：每个后端 WP 退出前至少跑一次 `./mvnw clean install` 确认无跨模块回归和编译告警。
- **单版本容器实测**：对受影响服务执行单版本替换，完成真实 HTTP API 冒烟与关键状态落库验证。

### 2.3 第三层：最终整体业务流程通测（`WP-P08` 必跑）
在全套本地 Docker `omni-stack` 运行环境中，串行跑通 8 阶段完整真实业务剧本并留存结构化证据：
1. 主数据与参数准备（创建机场组/客户组、配置区域精度与 CNY/USD 汇率、配置 ULD 基重）；
2. 运价编制与审批发布（创建二级模板 → 3 步向导新建 `WEIGHTLEVEL` + `MDBL` + `DBSY` 协议 → 查看版本绿红 Diff → 提交 `omni-workflow` 审批 → 审批通过回调发布读模型）；
3. 扩展费率与自动指导价（维护 TACT/特货 `PER` 倍数/燃油 `MY`+安检 `MS`+制单 `AW` → 手动触发 `guideGenerateJobHandler` 滚动生成指导价）；
4. 增强试算与追踪验证（直达/多段 Add-on/泡重密度/ULD 超重/多特货就高/优选阻断试算，核对运费+杂费+佣金+汇率与追踪树）；
5. 订舱与代理门户联动（代理门户试算透明明细 → 有单号/无单号建单 → 核验异步费用回写）；
6. 批舱、分票与账前调整（5 面板批舱看板核验收益 → 120% 分票重算 → 提交 `ZQ` 账前调整覆写并验证新账单）；
7. 考核量与违约金闭环（确认订舱触发 `booking-domain-event` 扣减完成量 → 发起减免审批 → 触发 `quotaCheckCalcJobHandler` 生成违约金记录）；
8. 异常恢复、安全与可观测验收（构造缺汇率场景验证落入 `prc_rate_abnormal` → 补汇率一键重放成功；核验 `CARGO_AGENT` 403、Gateway 内部路由 404、Prometheus 目标 UP 与 Loki Trace 关联）。

---

## 三、Wiki 实景采图与四语同步门禁（`WP-P09`）

1. **真实业务数据截图原则**：
   - 截图必须取自 `WP-P08` 跑通后的真实本地 Docker 运行环境，严禁手工伪造 mock 页面或占位图；
   - 统一使用 `mcr.microsoft.com/playwright:v1.61.1-noble` 采集 `zh-CN`/`en-US`/`ja-JP`/`ko-KR` 四语 `1440×900` 浅色主题 PNG，自动断言 `0 pageerror`、`0 failed_api_calls`、`0` 裸 i18n 键；
   - 通过注册脚本同步至 `docs/images/{locale}/`、`docs/reference/evidence/`、`omni-frontend/e2e-docs/screenshot-manifest.yaml` 与 `screenshot-coverage.yaml`。
2. **文档质量与可读性门禁**：
   - 入门篇与实操篇严禁堆砌无解释的行业缩写，必须沿用“大白话直觉 → 简单算账例题 → 真实业务截图 → 对应系统设计”的渐进结构；
   - `WIKI-03`（`article_kind: usage`）文章严禁包含非 `mermaid` 代码围栏、`<!-- omni:source -->` 或 `/blob/` 链接；
   - 全部更新文档必须产出 5 维 AI 审校证据（`docs/reference/reviews/*.json`）、刷新 `docs/docs-manifest.yaml` 与 `docs/i18n-review-queue.md`；
   - 在 `documentation` 容器内跑通全部门禁：`docs test`、`docs:screenshots:check`、`docs:preset:check`、`docs:quality`、`test:quality-gates`、`npm run build`（VitePress）及 `browser-check.mjs` 四语无死链巡检，最后重建 `omni-frontend` 容器生效。

---

## 四、交接与证据留存规则

- **每 Step 必写交接**：每完成一个 Step，立即更新 [handoff.md](handoff.md) 的顶部状态指针与时间线日志（记录改动文件、执行命令、单测/IT 结果、证据编号 `EV-Pxx-Syy`、未决事项与下一步确切动作）。
- **每 WP 必出交接摘要**：每个 WP 完成退出门后，在 `handoff.md` 固化该 WP 的 6 项标准交接块（退出门检查、已交付契约、新增/变更文件清单、对下游 WP 的约束、遗留风险与回滚边界）。
- **证据目录**：测试日志与验收摘要统一沉淀在 `docs/evidence/cargo-pricing-enhancement/`（或 Docker 证据卷），不在仓库根目录散落临时脚本。
