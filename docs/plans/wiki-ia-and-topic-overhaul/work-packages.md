# WIKI-IA-2026 工作包与 Step 细粒度实施清单（10 WP / 39 Steps）

> 严格执行节奏：**每 Step 单测/局部校验 + 更新 `handoff.md` → 每 WP 全量文档门禁 + 本地 Docker `omni-frontend` 单版本替换 + 实站巡检**。

---

## WP-W01：信息架构重组、菜单收敛与自动化测试对齐（4 Steps）

- **目标**：不破坏现有任何文章正文的前提下，率先把顶层菜单从 17 个收口为 **14 个精确排序菜单**（`项目介绍` 1 个菜单直达 `全功能图文使用教程`，后面紧接精确顺序的 12 大专题），并完成所有受影响的构建脚本、4 语 UI 字典与测试断言同步。

| Step | 精确交付内容 | 涉及文件 | Step 退出门禁 | 证据编号 |
|---|---|---|---|---|
| `WP-W01-S01` | 重构 `docs/scripts/prepare-site.mjs`：`WIKI_DISPLAY_ORDER` 改为 14 项精确顺序（`WIKI-01` → `WIKI-03` → `WIKI-15` → `WIKI-05` → `WIKI-06` → `WIKI-07` → `WIKI-12` → `WIKI-13` → `WIKI-11` → `WIKI-10` → `WIKI-08` → `WIKI-02` → `WIKI-14` → `WIKI-17`）；新增 `INTRO_SUBGROUPS`（合并原 `WIKI-01` + `WIKI-04` 选型部署）、`AUTH_CONSOLE_SUBGROUPS`（合并 `WIKI-05` + `WIKI-16`）、`HARNESS_TRUTH_SUBGROUPS`（将原 `engineering` 37 篇 + 脚手架运维吸收进 `WIKI-02`）、`ERP_TOPIC_SUBGROUPS`（`WIKI-14` 4 子分组）；将 `USAGE_SUBGROUPS` 纯化为仅含 `usage-*`；升级 `NAV_CHANNELS`（5 频道：项目介绍 / 使用教程 / 平台专题 / 工程与 AI / 行业专题） | `docs/scripts/prepare-site.mjs` | `node --check docs/scripts/prepare-site.mjs` | `EV-W01-S01` |
| `WP-W01-S02` | 调整 `docs/docs-manifest.yaml` 元数据：原 `WIKI-04` 选型与部署 10 篇迁入 `WIKI-01`，`custom-preset-tutorial` / `preset-upgrade-guide` 迁入 `WIKI-02`；原 `WIKI-03` 中 11 篇 `erp-*` 迁回 `WIKI-14`（7 篇深挖文取消 `article_kind: usage`）；原 `WIKI-16` 3 篇工作台 IA 迁入 `WIKI-05`；新增 `docs/plans/wiki-ia-and-topic-overhaul/` 至 `source_only`；同步更新 4 语 `docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json` 章节名、子分组名、顶栏名与 `navTitles` | `docs/docs-manifest.yaml`、`docs/.vitepress/locales/*.json`、`docs/reference/reviews/wiki-site-interface-copy-*.json` | `docs:i18n:check` 通过、`docs-review-queue.mjs --generate` 待复核 0 | `EV-W01-S02` |
| `WP-W01-S03` | 同步重写 4 语首页导航 `docs/wiki/index.{md,en.md,jp.md,kr.md}` 对齐新 14 项菜单地图，并升级 `docs/scripts/prepare-site.test.mjs`、`docs/scripts/usage-articles.test.mjs`、`docs/scripts/browser-check.mjs` 断言（验证 14 项精确顺序、首菜单展开、子分组正确、顶栏 >=5、零死链） | `docs/wiki/index*.md`、`docs/scripts/{prepare-site,usage-articles}.test.mjs`、`docs/scripts/browser-check.mjs` | `docs npm test` 全绿 + `cli npm test` 全绿 | `EV-W01-S03` |
| `WP-W01-S04` | **WP-W01 集成门与单版本替换**：运行全套文档质量门禁与 `vitepress build`，单版本重建并就地替换 `omni-frontend:latest`，核验 Image ID 与 `dangling_images=0`，通过浏览器检查脚本确认 `localhost:3000/wiki/` 新 14 项侧边栏顺序四语生效 | `omni-frontend` Docker 镜像、`handoff.md` | `docs:quality` + `test:quality-gates` + `vitepress build` + `localhost:3000` 4 语 200 | `EV-W01-S04` |

---

## WP-W02：全功能图文使用教程（`WIKI-03`）纯化、缺失补齐与截图 4 语对称（4 Steps）

- **目标**：把 `WIKI-03` 打造成“零技术门槛、有图有真相、一眼看懂为什么有/干什么/解决什么问题”的 19 篇精品图文手册，彻底清零内部表名/HTTP 码/权限码/架构术语。

| Step | 精确交付内容 | 涉及文件 | Step 退出门禁 | 证据编号 |
|---|---|---|---|---|
| `WP-W02-S01` | 补齐截图 4 语对称缺口：在 Docker Playwright 补采 `/admin/dashboard`（1 场景 × 4 语 = 4 张）及补齐 `scheduling-system-jobs.png`、`scheduling-ui-system-jobs.png`（`zh-CN`）、`scheduling-ui-cron-origin-proof.png`（`en-US/ja-JP/ko-KR`），登记至 `screenshot-manifest.yaml` 与新溯源回执 `docs/reference/evidence/wiki-ia-2026-screenshots.json` | `scripts/fixtures/capture-wiki-ia-gaps.mjs`、`docs/images/**`、`omni-frontend/e2e-docs/screenshot-manifest.yaml` | `docs:screenshots:check` 全绿、4 语 PNG 数量 100% 对等 | `EV-W02-S01` |
| `WP-W02-S02` | **新增 2 篇缺失的图文实操教程（中文源）**：① `docs/wiki/usage-workflow.md`（工作流零基础入门 + BPMN 设计器/版本发布/加签减签委派驳回撤回/统计，复用 28 张现成实景图）；② `docs/wiki/usage-ops-monitor.md`（日常运维与监控零基础入门 + 定时任务/XXL-JOB 调度中心/MQ 死信恢复/Grafana 看板/日志查询/告警查看，复用 39 张现成实景图）；登记至 `docs-manifest.yaml`（`WIKI-03`，`article_kind: usage`）与 `USAGE_SUBGROUPS` | `docs/wiki/usage-workflow.md`、`docs/wiki/usage-ops-monitor.md`、`docs/scripts/prepare-site.mjs`、`docs/docs-manifest.yaml` | `usage-articles.test.mjs` 对新增 2 篇零违规 | `EV-W02-S02` |
| `WP-W02-S03` | **全量 17 篇既有 `usage-*.md` 去黑话与可读性统一打磨（中文源）**：重点改写 `usage-hr.md`、`usage-sales.md`、`usage-finance.md`、`usage-master.md`、`usage-project.md`、`usage-inventory.md`、`usage-manufacturing.md`、`usage-platform.md` 及轻量清理 `usage-procurement`/`usage-cargo*`，确保每篇都有：① 零基础概念与痛点开篇、② 功能清单与解决什么问题、③ 真实截图分步实操、④ 篇尾“背后原理传送门”直连对应深度专题 | `docs/wiki/usage-*.md`（中文源） | `usage-articles.test.mjs` + 人工/脚本正则核查 0 技术黑话残留 | `EV-W02-S03` |
| `WP-W02-S04` | **WP-W02 四语同步、全量门禁与单版本替换**：3 路并发完成 19 篇使用教程的 `en-US`/`ja-JP`/`ko-KR` 同步与 5 维度审校证据刷新，通过全部质量门禁并单版本替换 `omni-frontend` | `docs/wiki/usage-*.{en,jp,kr}.md`、`docs/reference/reviews/*`、`docs/i18n-review-queue.md` | `docs npm test` + `test:quality-gates` + `vitepress build` + Docker 替换 | `EV-W02-S04` |

---

## WP-W03：专题 1（主数据 `WIKI-15`）+ 专题 2（认证授权与控制台 `WIKI-05`）7 层深度补齐（4 Steps）

| Step | 精确交付内容 | 涉及文件 | Step 退出门禁 | 证据编号 |
|---|---|---|---|---|
| `WP-W03-S01` | **专题 1：主数据专题（`WIKI-15`）7 层重构（中文源）**：新增 `mdm-fundamentals-and-flows.md`（L1 零基础主数据/参照数据/字典/客商三层视图 + L2 客商建档→预判重→审批→法人绑定→变更单→信控消费完整业务流）与 `mdm-four-layer-architecture.md`（提炼 `partner-mdm-architecture.md` 的 L4 能力边界、L5 枢纽应用架构、L6 SAP BP 三层视图/正交三态/表归属与信控账本 ER、L7 幂等与防漂移技术架构）；打通现有 4 篇 `mdm-*.md` 的互链与编号 | `docs/wiki/mdm-*.md`、`docs/docs-manifest.yaml` | 7 层覆盖自检 7/7、Mermaid 语法零报错 | `EV-W03-S01` |
| `WP-W03-S02` | **专题 2：认证授权专题（统一认证 + 控制台 `WIKI-05`）7 层补齐（中文源）**：新增 `console-rbac-and-governance.md`（补齐 `omni-base` 控制台用户/角色/菜单/组织/动态路由/`v-permission`/XSS 三层防护/系统配置完整机制）与 `auth-console-architecture-and-data.md`（L4 统一认证+控制台业务能力图谱、L5 Gateway+Auth+Base+Frontend 应用拓扑、L6 `sys_user/role/permission/menu/org/oauth2_client/audit_log` 完整 ER 与 Redis 会话/黑名单数据结构、L7 RS256+网关HMAC断言+安全头技术架构）；梳理与原 `workspace-*` 3 篇的统一递进编号与子分组 | `docs/wiki/console-rbac-and-governance.md`、`docs/wiki/auth-console-architecture-and-data.md`、`docs/wiki/authentication-*.md`、`docs/wiki/workspace-*.md` | 7 层覆盖自检 7/7、零断链 | `EV-W03-S02` |
| `WP-W03-S03` | 3 路并发完成专题 1、专题 2 全部新增/修订文档的 `en-US`/`ja-JP`/`ko-KR` 翻译、4 语 `locales/*.json` 标题同步与 5 维度审校证据刷新 | `docs/wiki/{mdm,auth,console,workspace}-*.{en,jp,kr}.md`、`docs/.vitepress/locales/*.json`、`docs/reference/reviews/*` | `docs:i18n:check` 0 漂移、`docs-review-queue.mjs` 待复核 0 | `EV-W03-S03` |
| `WP-W03-S04` | **WP-W03 集成门与单版本替换**：运行全套文档测试与构建，单版本替换 `omni-frontend` 并核验专题 1、2 在 `localhost:3000` 渲染正常 | `omni-frontend`、`handoff.md` | `docs npm test` + `test:quality-gates` + `vitepress build` + Docker 替换 | `EV-W03-S04` |

---

## WP-W04：专题 3（多租户与数据隔离 `WIKI-06`）+ 专题 4（工作审批流 `WIKI-07`）7 层深度补齐（4 Steps）

| Step | 精确交付内容 | 涉及文件 | Step 退出门禁 | 证据编号 |
|---|---|---|---|---|
| `WP-W04-S01` | **专题 3：多租户和数据隔离专题（`WIKI-06`）7 层补齐（中文源）**：新增 `tenancy-architecture-and-data.md`（补齐 L2 租户开通编排到跨服务隔离业务流、L4 多租户与数据范围能力矩阵、L5 Gateway→Servlet/WebFlux→Outbox/XXL-JOB 全链路隔离拓扑、L6 **17 个业务库 `TenantLine` 拦截/排除表全景矩阵** + 各域 `DataPermissionHandler` 列映射与子表继承 ER、L7 `ThreadLocal` 清理/防串租/HR&Project&Finance 特例）；增补既有 `tenancy-*.md` Mermaid 图表 | `docs/wiki/tenancy-architecture-and-data.md`、`docs/wiki/tenancy-*.md`、`docs/docs-manifest.yaml` | 7 层覆盖 7/7、Mermaid >= 4 张 | `EV-W04-S01` |
| `WP-W04-S02` | **专题 4：工作审批流专题（`WIKI-07`）7 层补齐（中文源）**：新增 `workflow-architecture-and-data.md`（补齐 L4 通用审批能力边界、L5 SRM/采购/资产/财务/HR/货运 6 大域统一对接 `omni-workflow` 零 Flowable 侵入拓扑、L6 `wf_process_model`/`wf_process_model_version` 双版本草稿 vs Flowable `ACT_RE_*/ACT_RU_*/ACT_HI_*` + `wf_task_todo` + `wf_approval_record` + Outbox 完整 ER 与状态机、L7 悲观锁发布/`MI_END`/会签防重技术架构） | `docs/wiki/workflow-architecture-and-data.md`、`docs/wiki/workflow-*.md`、`docs/docs-manifest.yaml` | 7 层覆盖 7/7、`source-excerpts.test.mjs` 全绿 | `EV-W04-S02` |
| `WP-W04-S03` | 3 路并发完成专题 3、专题 4 四语翻译、`locales/*.json` 同步与 5 维度审校证据更新 | `docs/wiki/{tenancy,workflow}-*.{en,jp,kr}.md`、`docs/reference/reviews/*` | `docs:i18n:check` 通过 | `EV-W04-S03` |
| `WP-W04-S04` | **WP-W04 集成门与单版本替换**：全套门禁 + `vitepress build` + `omni-frontend` 单版本替换 | `omni-frontend`、`handoff.md` | 全门禁绿 + Image ID 一致 | `EV-W04-S04` |

---

## WP-W05：专题 5（可靠异步消息 `WIKI-12`）+ 专题 6（分布式定时任务 `WIKI-13`）7 层深度补齐（4 Steps）

| Step | 精确交付内容 | 涉及文件 | Step 退出门禁 | 证据编号 |
|---|---|---|---|---|
| `WP-W05-S01` | **专题 5：可靠异步消息专题（`WIKI-12`）全面扩充（中文源）**：新增 `mq-architecture-and-data.md` 并扩充过薄的既有 6 篇（原仅 304 行）：补齐 L2 订单提交→Outbox 落库→中继投递→Inbox 消费完整时序、L4 **全平台 14 个 Outbox 服务与核心事件主题目录**、L5 `ReliableMessageRelay` → `MqMessageRelayService` → `MessageSender(RocketMQ)` → 消费者 → Base 聚合页（明确口径仅聚 base+crm）应用拓扑、L6 `sys_mq_message` 全字段/索引/状态机 + 各域 `*_event_inbox` 唯一键去重表 ER、L7 显式 `tenantId` 禁 ThreadLocal / 指数退避 `2^n×10s` / 抢占锁与死信治理 | `docs/wiki/mq-architecture-and-data.md`、`docs/wiki/mq-*.md`、`docs/docs-manifest.yaml` | 7 层覆盖 7/7、专题总深度达标 | `EV-W05-S01` |
| `WP-W05-S02` | **专题 6：分布式定时任务专题（`WIKI-13`）7 层补齐与界面篇去重（中文源）**：新增 `distributed-jobs-architecture-and-data.md`（补齐 L4 系统任务+个人任务双轨能力矩阵、L5 **全平台跨服务系统任务执行器拓扑**（`mqRelayHandler`、`flightScheduleGenerateHandler`、`guideGenerateJobHandler`、`quotaFlightAdjustJobHandler`、`quotaCheckCalcJobHandler`、归档任务等）、L6 `sys_user_job` / `sys_user_job_type` vs XXL-JOB `xxl_job_info/group/log` 双库 ER 与强一致回滚状态机、L7 双注解扫描、`volatile` Cookie 自动重登、单 Handler 路由防并发技术细节）；优化 `distributed-jobs-admin`/`usage` 与 `usage-ops-monitor` 形成原理与实操互补 | `docs/wiki/distributed-jobs-architecture-and-data.md`、`docs/wiki/distributed-jobs-*.md`、`docs/docs-manifest.yaml` | 7 层覆盖 7/7、`usage-articles.test.mjs` 通过 | `EV-W05-S02` |
| `WP-W05-S03` | 3 路并发完成专题 5、专题 6 四语翻译、`locales/*.json` 同步与 5 维度审校证据更新 | `docs/wiki/{mq,distributed-jobs}-*.{en,jp,kr}.md`、`docs/reference/reviews/*` | `docs:i18n:check` 通过 | `EV-W05-S03` |
| `WP-W05-S04` | **WP-W05 集成门与单版本替换**：全套门禁 + `vitepress build` + `omni-frontend` 单版本替换 | `omni-frontend`、`handoff.md` | 全门禁绿 + Image ID 一致 | `EV-W05-S04` |

---

## WP-W06：专题 7（统一日志 `WIKI-11`）+ 专题 8（可观测 `WIKI-10`）7 层深度补齐（4 Steps）

| Step | 精确交付内容 | 涉及文件 | Step 退出门禁 | 证据编号 |
|---|---|---|---|---|
| `WP-W06-S01` | **专题 7：统一日志专题（`WIKI-11`）重点重写与 7 层补齐（中文源）**：彻底扭转原全站最薄短板（252 行），新增 `logging-architecture-and-data.md` 并深度扩充 6 篇：补齐 L1 三类日志类比入门、L2 一次写请求同时产出运行日志+操作日志+审计事件的完整流、L4 **三轨日志治理矩阵**（9 个接入 `@OperLog` 服务 vs `omni-auth` 严禁 `@OperLog` 边界 vs 审计投影规则）、L5 Docker JSON→Alloy→Loki→Grafana / AOP→Outbox→RocketMQ→Base / Auth→`sys_audit_log` 三链应用拓扑、L6 **ECS 8.11 JSON Schema + `sys_oper_log` 热冷归档表 + `sys_audit_log` 及登录投影视图 ER**、L7 脱敏正则/差异快照/保留策略与吞吐保护 | `docs/wiki/logging-architecture-and-data.md`、`docs/wiki/logging-*.md`、`docs/docs-manifest.yaml` | 7 层覆盖 7/7、Mermaid >= 4 张 | `EV-W06-S01` |
| `WP-W06-S02` | **专题 8：可观测专题（`WIKI-10`）7 层补齐（中文源）**：新增 `observability-architecture-and-data.md`（补齐 L2 告警触发→看板定位→Trace 下钻→日志还原排障业务流、L4 **SLO/SLI 与 10 张 Grafana 看板业务域守护映射**、L5 业务端口 81xx vs 管理端口 199xx 隔离 + OTel Collector / Alloy / Prometheus / Tempo / Loki / 4 语原生 Alertmanager 应用拓扑、L6 **Prometheus 指标命名与低基数 Label 规范 + Tempo/Loki 保留周期 + `traceId`/`spanId` 三支柱统一关联数据模型**、L7 采样/降噪/告警抑制技术架构） | `docs/wiki/observability-architecture-and-data.md`、`docs/wiki/observability-*.md`、`docs/docs-manifest.yaml` | 7 层覆盖 7/7 | `EV-W06-S02` |
| `WP-W06-S03` | 3 路并发完成专题 7、专题 8 四语翻译、`locales/*.json` 同步与 5 维度审校证据更新 | `docs/wiki/{logging,observability}-*.{en,jp,kr}.md`、`docs/reference/reviews/*` | `docs:i18n:check` 通过 | `EV-W06-S03` |
| `WP-W06-S04` | **WP-W06 集成门与单版本替换**：全套门禁 + `vitepress build` + `omni-frontend` 单版本替换 | `omni-frontend`、`handoff.md` | 全门禁绿 + Image ID 一致 | `EV-W06-S04` |

---

## WP-W07：专题 9（Common 能力 `WIKI-08`）+ 专题 10（Harness + AI + 工程事实 `WIKI-02`）深度补齐（3 Steps）

| Step | 精确交付内容 | 涉及文件 | Step 退出门禁 | 证据编号 |
|---|---|---|---|---|
| `WP-W07-S01` | **专题 9：Common 能力专题（`WIKI-08`）置顶全景篇 + 专题 10（Harness + AI + 工程事实 `WIKI-02`）全景整合（中文源）**：① 新增 `docs/wiki/common-overview-and-architecture.md`（L1 为何拆 10 个公共库而非 1 个大 `common`、L2 一次 HTTP/MQ/Job 请求穿过哪些 common 组件、L3 模块解耦与自动装配思路、L4 10 库能力域地图、L5 Maven 依赖分层拓扑与 **Servlet vs WebFlux 严禁混用红线矩阵**、L6 共享基础实体/`R<T>`/`PageResult`/Outbox/OperLog 表与 DTO 契约数据架构、L7 `AutoConfiguration.imports` + SPI 扩展技术架构），在 `prepare-site.mjs` 为 `WIKI-08` 增加 2 子分组（全景架构 / 10 库源码剖析）；② 新增 `docs/wiki/harness-ai-architecture-and-facts.md`（串联 Harness 工程方法 + `ai/` 共享技能与多工具适配器体系 + 37 篇工程事实查表导航，补齐 L4 护栏能力域 / L5 `omni-cli` + 质量门 + CI 应用架构 / L6 `docs-manifest` + 审校证据 + 种子 SHA-256 账本数据架构 / L7 自动化门禁技术架构） | `docs/wiki/common-overview-and-architecture.md`、`docs/wiki/harness-ai-architecture-and-facts.md`、`docs/scripts/prepare-site.mjs`、`docs/docs-manifest.yaml` | 专题 9 & 10 均达到 7/7 层完整覆盖 | `EV-W07-S01` |
| `WP-W07-S02` | 3 路并发完成 2 篇新全景篇的四语翻译、`locales/*.json` 子分组/标题同步与 5 维度审校证据刷新 | `docs/wiki/{common-overview,harness-ai}-*.{en,jp,kr}.md`、`docs/.vitepress/locales/*.json`、`docs/reference/reviews/*` | `docs:i18n:check` 0 漂移 | `EV-W07-S02` |
| `WP-W07-S03` | **WP-W07 集成门与单版本替换**：全套 `docs` + `cli` 测试、`vitepress build`、`omni-frontend` 单版本替换 | `omni-frontend`、`handoff.md` | 全门禁绿 + Image ID 一致 | `EV-W07-S03` |

---

## WP-W08：专题 11（ERP 专题 `WIKI-14`）全域四层架构 + 11 业务域深度补齐（5 Steps）

- **目标**：把 `WIKI-14` 建设为涵盖 **11 个 ERP 与供应链资产服务**（CRM、SRM、采购、资产、主数据协同、销售、库存、制造、财务、项目、人力）的标杆级 7 层递进专题。

| Step | 精确交付内容 | 涉及文件 | Step 退出门禁 | 证据编号 |
|---|---|---|---|---|
| `WP-W08-S01` | **升级《ERP 全域四层架构全景》**（重构 `docs/wiki/erp-architecture-panorama.md`）：完整呈现 **L4 11 服务业务架构**（O2C / P2P / M2I / R2R / 客户与供应商 / 资产 / 项目 / 人力全景能力地图）、**L5 应用集成架构**（同步 Feign 四重防线 + 异步 Outbox 过账/入库/收货链 + 门户与工作台拓扑）、**L6 跨库业财数据架构**（业务单据 → 库存三物理桶与移动加权成本 → 不可变总账凭证与子账血缘 ER）、**L7 技术架构**（切账期锁/红字冲销/幂等收件箱/乐观锁与多币种汇兑） | `docs/wiki/erp-architecture-panorama.md` | 4 层架构图表与不变量齐备 | `EV-W08-S01` |
| `WP-W08-S02` | **补齐缺失的 4 篇客户与供应链资产深度机制篇（中文源）**：① `erp-crm-pipeline-and-security.md`（CRM 销售管道状态机、线索转化、6 层安全防线与数据架构）；② `erp-srm-lifecycle-and-portal-saga.md`（SRM 供应商生命周期、门户入驻邀请码+幂等 Saga、评估/风险与子表继承 DataScope）；③ `erp-procurement-p2p-boundaries.md`（物料→请购审批→询报价→PO→收货 P2P 闭环、聚合格数据权限与零 Flowable 边界）；④ `erp-asset-lifecycle-and-occupancy.md`（收货双幂等建卡、原子占位防并发调拨/处置、折旧与财务联动）；每篇均显式覆盖 L2~L7 | `docs/wiki/erp-{crm,srm,procurement,asset}-*.md`、`docs/scripts/prepare-site.mjs`、`docs/docs-manifest.yaml` | 4 篇均通过 7 层结构审查 | `EV-W08-S02` |
| `WP-W08-S03` | **扩充既有 7 篇 ERP 核心业财深挖文（中文源）**：为 `erp-sales-o2c-credit`、`erp-inventory-valuation`、`erp-manufacturing-mrp-wip`、`erp-auto-posting-closing`、`erp-finance-apar-treasury`、`erp-project-profitability`、`erp-hr-privacy-payroll` 统一补齐各域的 **业务架构边界、核心实体/表 ER（L6）与关键技术防线（L7）**，消除此前每篇仅 44~79 行的过薄短板 | `docs/wiki/erp-{sales,inventory,manufacturing,auto-posting,finance,project,hr}-*.md` | 7 篇均具备显式 L4~L7 章节与 Mermaid 图 | `EV-W08-S03` |
| `WP-W08-S04` | 3 路并发完成专题 11 全部 12 篇新增/扩充文档的四语翻译、`locales/*.json` 同步与 5 维度审校证据刷新 | `docs/wiki/erp-*.{en,jp,kr}.md`、`docs/.vitepress/locales/*.json`、`docs/reference/reviews/*` | `docs:i18n:check` 0 漂移 | `EV-W08-S04` |
| `WP-W08-S05` | **WP-W08 集成门与单版本替换**：全套门禁 + `vitepress build` + `omni-frontend` 单版本替换 | `omni-frontend`、`handoff.md` | 全门禁绿 + Image ID 一致 | `EV-W08-S05` |

---

## WP-W09：专题 12（航空货运专题 `WIKI-17`）四层架构补齐与 87 表运价 v2 对齐（4 Steps）

| Step | 精确交付内容 | 涉及文件 | Step 退出门禁 | 证据编号 |
|---|---|---|---|---|
| `WP-W09-S01` | **新增《航空货运全域四层架构全景》**（`docs/wiki/cargo-four-layer-architecture.md`，中文源）：系统补齐 **L4 业务架构**（运力排班 / 企业级运价与收益 / 吨控批舱与分票 / 地面预配与拉货 / 代理生态 5 大能力域）、**L5 应用架构**（`omni-flight` + `omni-pricing` + `omni-booking` + `omni-crm` + `omni-workflow` 同步/异步/XXL-JOB 协同拓扑）、**L6 数据架构**（**87 张业务表** `flt_*` 7 表 + `prc_*` 52 表 + `bkg_*` 28 表 核心聚合根 ER 与 7 阶段状态机）、**L7 技术架构**（12 步管线、双层防击穿熔断缓存、并发抢舱锁、`REQUIRES_NEW` 独立留痕、租户 6 开关与 91 权限边界） | `docs/wiki/cargo-four-layer-architecture.md`、`docs/scripts/prepare-site.mjs`、`docs/docs-manifest.yaml` | 7 层覆盖 7/7、87 表口径与 `docs/cargo-booking.md` 100% 一致 | `EV-W09-S01` |
| `WP-W09-S02` | **升级既有 5 篇航空货运引擎深挖文（中文源）**：更新 `cargo-architecture-three-services.md`（42 表 → **87 表**含运价增强 45 表与双工作流模型），并在 `cargo-validation-and-pricing-engine.md`、`cargo-approval-allocation-and-change.md`、`cargo-cba-fbl-and-pull-goods.md`、`cargo-portal-openapi-and-flags.md` 中补齐显式 **核心表 ER（L6）与高并发/异常自愈/安全边界（L7）** | `docs/wiki/cargo-*.md`（5 篇） | 全部 5 篇与真实代码/87 表基线 100% 一致 | `EV-W09-S02` |
| `WP-W09-S03` | 3 路并发完成专题 12 全部新增/升级文档的四语翻译、`locales/*.json` 同步与 5 维度审校证据刷新 | `docs/wiki/cargo-*.{en,jp,kr}.md`、`docs/.vitepress/locales/*.json`、`docs/reference/reviews/*` | `docs:i18n:check` 0 漂移 | `EV-W09-S03` |
| `WP-W09-S04` | **WP-W09 集成门与单版本替换**：全套门禁 + `vitepress build` + `omni-frontend` 单版本替换 | `omni-frontend`、`handoff.md` | 全门禁绿 + Image ID 一致 | `EV-W09-S04` |

---

## WP-W10：全站 4 语终态通测、Playwright 浏览器全量巡检与单版本收官（3 Steps）

| Step | 精确交付内容 | 涉及文件 | Step 退出门禁 | 证据编号 |
|---|---|---|---|---|
| `WP-W10-S01` | **全量工具链与跨仓测试终验**：在 Docker 工具容器内依次跑完 `docs npm test`、`cli npm test`、`docs:preset:check`、`docs:i18n:check`、`docs:screenshots:check`、`docs:quality`、`test:quality-gates`（核验 0 待复核、0 死链、0 敏感信息、0 截图缺口）、`vitepress build` | Docker `documentation` & `cli` 工具容器 | 全部命令退出码 0 | `EV-W10-S01` |
| `WP-W10-S02` | **Docker Playwright 四语全站浏览器端到端巡检**：运行 `docs/scripts/browser-check.mjs` 遍历全部 4 语（`zh-CN`/`en-US`/`ja-JP`/`ko-KR`）站点路由，强制断言：14 项顶层侧边栏顺序严格等于用户指定顺序、顶栏导航 >= 5、0 404/断锚点/水平溢出/截断 Mermaid/裸源码链接、全站 4 语截图均 200 加载 | Docker Playwright + `docs/scripts/browser-check.mjs` | 4 语全量页面 0 错误 | `EV-W10-S02` |
| `WP-W10-S03` | **终态单版本镜像替换与收官交接**：单版本重建并就地替换 `omni-frontend:latest`，校验运行容器 Image ID == 最新镜像 ID 且 `dangling_images = 0`；在线探活 `http://localhost:3000/wiki/` 四语首页与 14 项菜单抽样页均返回 200；更新 `handoff.md` 至 `ALL DONE` | `omni-frontend` Docker 容器、`docs/plans/wiki-ia-and-topic-overhaul/handoff.md` | 终态核验 100% 通过 | `EV-W10-S03` |
