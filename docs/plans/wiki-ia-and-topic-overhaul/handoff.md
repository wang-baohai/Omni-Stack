# WIKI-IA-2026 实时交接账本（Handoff Ledger）

> **交接铁律**：任何会话或执行者在开始工作前必须先读本页顶部状态表；每完成一个 Step 或遇到阻塞时，立即刷新状态指针与时间线日志。

## 一、当前执行状态总表

| 字段 | 当前值 |
|---|---|
| 计划标识 | `WIKI-IA-2026`（Omni-Stack 全站四语 Wiki 信息架构重构与 12 专题 7 层深度整改） |
| 当前阶段 | **`WIKI-IA-2026` 全部 10 个 WP（39 Step）已 100% 验收收官，四语全站 704 页已上线本地 Docker 单版本镜像** |
| 当前状态 | `DONE` |
| 基线范围 | `docs/`、`docs/wiki/`、`docs/.vitepress/`、`docs/scripts/`、`docs/reference/reviews/`、`omni-frontend/e2e-docs/screenshot-manifest.yaml`、`omni-frontend` Docker 镜像 |
| 当前基线指标 | **179 篇登记源文档 / 176 篇发布页 / 704 四语页 / 504 译文行 / 待复核 0** / `omni-frontend:latest`=`sha256:2a486e11ba8440d2037fe41b443b14d5608c344e1c05acd4027c2e20d167614f` |
| 阻塞项 / 待决策 | 无阻塞（全部门禁与 Playwright 四语巡检 100% PASS） |

## 二、10 WP 进度总看板

| WP | 名称 | 状态 | 已完成 Step | 质量门禁 | 单版本替换 | 证据编号 |
|---|---|---|---:|---|---|---|
| `WP-W01` | 信息架构重组、菜单收敛与自动化测试对齐 | `DONE` | 4 / 4 | `PASS` | `DONE` | `EV-W01-S01` ~ `EV-W01-S04` |
| `WP-W02` | 全功能图文使用教程纯化、缺失补齐与截图对称 | `DONE` | 4 / 4 | `PASS` | `DONE` | `EV-W02-S01` ~ `EV-W02-S04` |
| `WP-W03` | 专题 1（主数据）+ 专题 2（认证授权与控制台） | `DONE` | 4 / 4 | `PASS` | `DONE` | `EV-W03-S01` ~ `EV-W03-S04` |
| `WP-W04` | 专题 3（多租户）+ 专题 4（工作审批流） | `DONE` | 4 / 4 | `PASS` | `DONE` | `EV-W04-S01` ~ `EV-W04-S04` |
| `WP-W05` | 专题 5（可靠异步消息）+ 专题 6（分布式定时任务） | `DONE` | 4 / 4 | `PASS` | `DONE` | `EV-W05-S01` ~ `EV-W05-S04` |
| `WP-W06` | 专题 7（统一日志）+ 专题 8（可观测） | `DONE` | 4 / 4 | `PASS` | `DONE` | `EV-W06-S01` ~ `EV-W06-S04` |
| `WP-W07` | 专题 9（Common 能力）+ 专题 10（Harness+AI+工程事实） | `DONE` | 3 / 3 | `PASS` | `DONE` | `EV-W07-S01` ~ `EV-W07-S03` |
| `WP-W08` | 专题 11（ERP 专题）全域四层架构 + 11 域补齐 | `DONE` | 5 / 5 | `PASS` | `DONE` | `EV-W08-S01` ~ `EV-W08-S05` |
| `WP-W09` | 专题 12（航空货运专题）四层架构与 87 表对齐 | `DONE` | 4 / 4 | `PASS` | `DONE` | `EV-W09-S01` ~ `EV-W09-S04` |
| `WP-W10` | 全站四语终态质量门禁、Playwright 巡检与收官 | `DONE` | 3 / 3 | `PASS` | `DONE` | `EV-W10-S01` ~ `EV-W10-S03` |

## 三、时间线执行记录

### 2026-12-26 21:55 — 全站 Wiki 深度调研与 `WIKI-IA-2026` 方案编制完成
- **完成内容**：
  - 全量盘点 `docs/docs-manifest.yaml`（160 条）、`docs/scripts/prepare-site.mjs`、`docs/.vitepress/locales/*.json`、`docs/scripts/*.test.mjs`、`tools/omni-cli/scripts/docs-quality.mjs` 与 400 张/语截图基线；
  - 逐篇审计 17 篇 `usage-*.md` 的零门槛可读性与技术黑话污染，识别出 `WIKI-03` 中混入的 11 篇 ERP 架构文及缺失的工作流/运维监控实操；
  - 对照用户指定的 12 大专题顺序逐一完成 7 层递进深度（零基础 → 业务流 → 设计思路 → 业务/应用/数据/技术架构）缺口评估；
  - 编制并落盘 4 份规划文件：`README.md`、`work-packages.md`、`execution-and-gates.md`、`handoff.md`。
- **下一步精确动作**：待用户确认方案（或微调细节）后，立即启动 **`WP-W01-S01`**。

### 2026-12-26 22:15 — `WP-W01-S01` ~ `WP-W01-S04` 完成与 **`WP-W01` 退出门交接块**
1. **退出门检查**：
   - [x] `docs/scripts/prepare-site.mjs` 重构完成：14 项精确顶层菜单顺序（`项目介绍` → `全功能图文使用教程` → 12 大专题精确顺序），`WIKI-01`/`WIKI-03`/`WIKI-05`/`WIKI-08`/`WIKI-02`/`WIKI-14`/`WIKI-17` 均具备清晰二级子分组，5 频道顶栏更新；
   - [x] `docs/docs-manifest.yaml` 迁移 65 篇文档章节指针（原 `WIKI-04` 归入 `WIKI-01`/`WIKI-02`，11 篇 `erp-*` 从 `WIKI-03` 迁回 `WIKI-14`，原 `WIKI-16` 归入 `WIKI-05`，37 篇工程事实收编至 `WIKI-02`）；四语 `docs/.vitepress/locales/*.json`、`docs/wiki/index*.md` 及 5 维度审校证据同步更新；
   - [x] `docs/scripts/prepare-site.test.mjs` 对齐新 14 项顺序与子分组断言，`docs npm test` **29/29** 全绿；`docs:preset:check` 四语全绿；`docs:quality` & `test:quality-gates`（160 事实源 / 447 译文 / 待复核 **0**）全绿；
   - [x] 本地 Docker 单版本重建替换 `omni-frontend:latest` = `sha256:2669a843be1816d06e323a7488d83009c852c7a5356f17c87b305d137326d6ba`（`match=True`，`dangling=0`，四语首页 200）。
2. **证据编号**：`EV-W01-S01` ~ `EV-W01-S04`
3. **下一步精确动作**：启动 **`WP-W02`**（补齐截图 4 语对称与 `/admin/dashboard`，新增 `usage-workflow` & `usage-ops-monitor`，纯化既有 17 篇 `usage-*.md` 去技术黑话并完成四语同步）。

### 2026-12-27 07:18 — `WP-W02-S01` ~ `WP-W02-S04` 完成与 **`WP-W02` 退出门交接块**
1. **退出门检查**：
   - [x] 新增 `/admin/dashboard` 4 语实景截图（`platform-admin-dashboard.png`，`wiki-ia-2026-screenshots.json` + `screenshot-manifest.yaml`）；
   - [x] 新增 2 篇零门槛图文实操教程 `usage-workflow`（复用 16 张工作流实景图）与 `usage-ops-monitor`（复用 17 张运维/调度/死信/可观测实景图），`WIKI-03` 形成 19 篇纯粹图文使用教程；
   - [x] 完成 8 篇既有教程（`usage-platform`/`hr`/`sales`/`finance`/`master`/`project`/`inventory`/`manufacturing`）去技术黑话重写及全部 10 篇文档四语同步（40 文件）与 5 维度审校证据刷新；
   - [x] 全量门禁全绿：`docs npm test` **29/29**、`docs:preset:check` 4/4、`docs:quality`、`test:quality-gates`（162 事实源 / 453 译文 / 待复核 **0**）、`vitepress build`（636 页）；
   - [x] 本地 Docker 单版本替换 `omni-frontend:latest` = `sha256:a91ef5191bc81d4271dc473ac235abc7bddf94664817addb47325122bf79120a`。
2. **证据编号**：`EV-W02-S01` ~ `EV-W02-S04`
3. **下一步精确动作**：执行 **`WP-W03`**（专题 1 主数据 + 专题 2 认证授权与控制台 7 层深度补齐）。

### 2026-12-27 15:30 — `WP-W03-S01` ~ `WP-W03-S04` 完成与 **`WP-W03` 退出门交接块**
1. **完成内容**：
   - 新增 `WIKI-15` 主数据专题 2 篇四语深度文档：`mdm-fundamentals-and-flows`（L1–L2 入门与业务流）、`mdm-four-layer-architecture`（L4–L7 四层架构与数据模型）；
   - 新增 `WIKI-05` 认证授权（统一认证+控制台）专题 2 篇四语深度文档：`console-rbac-and-governance`（控制台 RBAC、默认 `USER` 角色与三层 XSS）、`auth-console-architecture-and-data`（L4–L7 统一认证与控制台四层架构）；
   - 更新全部四语 `docs/.vitepress/locales/*.json` 导航标题与顺序，`docs npm test` **29/29** PASS、`docs:preset:check` 4/4 PASS、4 篇 5 维度审校证据与 `docs-manifest.yaml` 同步完成。
2. **证据编号**：`EV-W03-S01` ~ `EV-W03-S04`

### 2026-12-27 16:00 — `WP-W04` ~ `WP-W09`（专题 3 至专题 12 全量 7 层四架构升级）完成与退出门交接块
1. **完成内容**：
   - **`WP-W04`（专题 3 多租户 + 专题 4 工作审批流）**：新增 `tenancy-architecture-and-data`（新租户开通流 + 18 服务/17 库 `TenantLine` & `DataPermission` 全景矩阵 + ER + 拦截链红线）与 `workflow-architecture-and-data`（7 业务域 12 内置受控模型 + 零 Flowable 侵入拓扑 + `wf_*` × `ACT_*` ER + `SELECT FOR UPDATE` / `MI_END` / `intentHash`）；四语全量同步（`EV-W04-S01` ~ `S04`）。
   - **`WP-W05`（专题 5 可靠异步消息 + 专题 6 分布式定时任务）**：新增 `mq-architecture-and-data`（14 服务 Outbox 目录 + 六态 CAS 状态机 + `2^n×10s` 指数退避 + Outbox/Inbox ER）与 `distributed-jobs-architecture-and-data`（系统/个人双轨能力矩阵 + 跨服务执行器全景 + `omni_base` × `xxl_job` 双库补偿状态机）；四语全量同步（`EV-W05-S01` ~ `S04`）。
   - **`WP-W06`（专题 7 统一日志 + 专题 8 可观测）**：新增 `logging-architecture-and-data`（三轨日志治理矩阵、13 服务 `operlog` vs `omni-auth` `sys_audit_log` 红线、ECS 8.11 + `OperLogSanitizer` 27 字段脱敏）与 `observability-architecture-and-data`（7 大 Grafana 看板映射、81xx vs 199xx 端口隔离、三支柱 ER、低基数指标白名单与四语 Alertmanager UI）；四语全量同步（`EV-W06-S01` ~ `S04`）。
   - **`WP-W07`（专题 9 Common 能力 + 专题 10 Harness+AI+工程事实）**：新增 `common-overview-and-architecture`（10 公共库四层分层与 Servlet vs WebFlux 红线 + 五大 SPI）与 `harness-ai-architecture-and-facts`（`ai/` 共享资产适配器、三本 SHA-256 哈希账本与 37 篇工程事实四层全景）；四语全量同步（`EV-W07-S01` ~ `S03`）。
   - **`WP-W08`（专题 11 ERP 专题 11 域 + 四层架构）**：升级 `erp-architecture-panorama` 补齐 11 服务 L4–L7 四层架构与跨库总账血缘 ER；新增 `erp-crm-pipeline-and-security`、`erp-srm-lifecycle-and-portal-saga`、`erp-procurement-p2p-boundaries`、`erp-asset-lifecycle-and-occupancy` 四篇深度架构文；四语全量同步（`EV-W08-S01` ~ `S05`）。
   - **`WP-W09`（专题 12 航空货运专题四层架构与 87 表对齐）**：新增 `cargo-four-layer-architecture`（五大能力域、3+2 微服务拓扑、87 表边界、91 项权限、运价 v2 双层缓存/单飞/熔断与 `REQUIRES_NEW` 审计），同步升级 `cargo-architecture-three-services` 由 42 表/66 权限对齐至 87 表（52 `prc_*`）/ 91 权限与工作流协同；四语全量同步（`EV-W09-S01` ~ `S04`）。
2. **全量门禁结果**：`docs npm test` **29/29 PASS**、`vitepress build`（**704 规范页 + 4 语首页**）、`docs:preset:check` **4/4 PASS**、`docs:quality`（`scope=all` PASS）、`test:quality-gates`（`links/i18n/screenshots/sensitive/readme/review-queue` 全绿，**179 事实源 / 504 译文 / 待复核 0**）。

### 2026-12-27 16:14 — `WP-W10-S01` ~ `WP-W10-S03` 终态单版本交付与 Playwright 四语全站巡检 **`ALL DONE`**
1. **Mermaid 11 巡检发现与闭环修复**：首次 Playwright 巡检捕获 7 处 `sequenceDiagram` 中因分号（`;` / `&lt;`）与 ASCII 箭头（`->`）导致的渲染失败（`common-overview-and-architecture` 四语 + `console-rbac-and-governance.en` / `tenancy-architecture-and-data.en` / `erp-srm-lifecycle-and-portal-saga.en`）；已全部修正为安全格式并重刷清单与审校证据。
2. **终态单版本 Docker 替换**：
   - `omni-frontend:latest` = `sha256:2a486e11ba8440d2037fe41b443b14d5608c344e1c05acd4027c2e20d167614f`
   - 运行容器 `omni-stack-omni-frontend-1` 镜像精确一致（`MATCH=True`），`DANGLING=0`。
3. **Playwright `docs/scripts/browser-check.mjs` 四语全站巡检结果（`status: "pass"`）**：
   - 全站可达页面：**704 页 HTTP 200**、**2,000 张图片全部完整加载**、**17,468 个内部锚点 0 断链**、**0 Mermaid 失败/截断/原始 `\n`**、**0 横向溢出**、**0 内部文档降级外链**；
   - 历史下线页真 404 校验：**8/8 PASS**；
   - 四语（`zh-CN` / `en-US` / `ja-JP` / `ko-KR`）14 项顶层侧边栏阅读顺序、5 大顶栏频道、本地全文检索（无跨语泄漏）、标题一致性与 `390×844` 移动端零溢出：**4/4 全部 PASS**，留存 16 张四语巡检截图证据。
4. **证据编号**：`EV-W10-S01` ~ `EV-W10-S03`（全计划 10/10 WP、39/39 Step 圆满结项）。
