# Omni-Stack Wiki ERP 与航空货运分章重构全局活体总账（Master Ledger）

> **计划基准**：`implementation_plan.md`（v1.0，2026-12-25）  
> **已锁定决策**：  
> 1. `WIKI-14` 保持单主章节，内部拆分为 8 篇深度专题（与认证 7 篇、工作流 7 篇对齐）；  
> 2. 全部新增与补采场景均在真实 Docker 环境切换四语（`zh-CN` / `en-US` / `ja-JP` / `ko-KR`）分别采图；  
> 3. 执行顺序：**WP-0 基线 → WP-1~2 航空货运 → WP-3~4 ERP → WP-5 四语同步 → WP-6 门禁验收**。

---

## 一、WP 总览看板

| WP | 名称 | 状态 | 启动时间 | 完成时间 | 交接单 |
|---|---|---|---|---|---|
| **WP-0** | 基线准备、台账初始化与站点框架前置 | `DONE` | 2026-12-25 09:49:00 | 2026-12-25 09:59:00 | `handovers/WP-0-handover.md` |
| **WP-1** | 航空货运真实数据铺设与四语全量截图采集 | `DONE` | 2026-12-25 09:59:00 | 2026-12-25 10:08:05 | `handovers/WP-1-handover.md` |
| **WP-2** | 航空货运中文 Wiki 重构（`WIKI-03` 5 篇 + `WIKI-17` 5 篇） | `DONE` | 2026-12-25 10:08:05 | 2026-12-25 10:12:00 | `handovers/WP-2-handover.md` |
| **WP-3** | ERP 操作态与异常态四语补图采集 | `DONE` | 2026-12-25 10:12:00 | 2026-12-25 10:23:44 | `handovers/WP-3-handover.md` |
| **WP-4** | ERP 中文 Wiki 重构（`WIKI-14` 8 篇 + `WIKI-15` 补图 + `WIKI-03` 6 篇） | `DONE` | 2026-12-25 10:23:44 | 2026-12-25 10:30:00 | `handovers/WP-4-handover.md` |
| **WP-5** | 四语翻译同步、授权 AI 审校与清单刷新 | `DONE` | 2026-12-25 10:30:00 | 2026-12-25 11:08:00 | `handovers/WP-5-handover.md` |
| **WP-6** | 全量质量门禁、VitePress 构建、四语浏览器巡检与结项 | `DONE` | 2026-12-25 11:08:00 | 2026-12-25 11:28:00 | `handovers/WP-6-final-acceptance.md` |

---

## 二、量化总指标追踪

| 指标 | 计划值 | 当前实完成 | 达标状态 |
|---|---:|---:|---|
| 航空货运四语截图（PNG） | ~112（28 场景 × 4 语） | 112 | `DONE` |
| ERP 交互态四语补图（PNG） | ~88（22 场景 × 4 语） | 88 | `DONE` |
| 航空货运中文新/改写文档 | 10（`WIKI-03` 5 + `WIKI-17` 5） | 10 | `DONE` |
| ERP & MDM 中文新/改写文档 | 18（`WIKI-14` 8 + `WIKI-15` 4 + `WIKI-03` 6） | 18 | `DONE` |
| 四语译文同步与 AI 审校证据 | 28 主题文档 + 首页（实际覆盖 34 项） | 34/34（99 译文 + 34 审校 JSON） | `DONE` |
| 自动化门禁（`compose.tools.yaml documentation`） | 5/5 绿灯 | 6/6（含 `browser-check.mjs` 604 页四语全巡检） | `DONE` |

---

## 三、Step 执行日志

> 按时间顺序追加；每步记录：编号/状态、输入前置、变更产物、量化指标、验证命令与结果、异常处置、下步衔接。

### Step 0.1 — 初始化追踪台账与交接目录（`DONE` | 2026-12-25 09:50:00）
- **输入前置**：用户批准 `implementation_plan.md`（v1.0）。
- **变更产物**：创建 `docs/plans/wiki-erp-cargo-upgrade/ledger.md`、`screenshot-matrix.csv`、`doc-sync-matrix.csv`。
- **量化核对**：3 份追踪台账文件落盘，预置 50 个采图场景行框架与 30 份文档行框架。
- **验证命令与结果**：文件写入成功（无 BOM）。
- **异常与处置**：无。
- **下步衔接**：进入 Step 0.2 验证全栈 Docker 容器与采图账号令牌，并执行 Step 0.3 站点与采图库前置升级。

### Step 0.2 — 验证 Docker 全栈运行与测试身份（`DONE` | 2026-12-25 09:58:43）
- **输入前置**：Step 0.1 完成。
- **变更产物**：在仓库外临时目录签发短期受控令牌（`adminToken` / `cargoAgentToken`，TTL 1200s）；编译 `omni-auth` test-classes 至 `omni-stack-tools_backend-build`。
- **量化核对**：25/25 Docker 容器 Up & Healthy（含 `omni-flight:8115`/`omni-pricing:8116`/`omni-booking:8117` 与全部 7 个 ERP 服务）；库内已存在 126 航段、95 舱位池、5 订舱单、2 改单、1 CBA、1 拉货、1 ULD、12 通知与活跃代理 `cargo_agent_e2e`（`AGT001`/`SH0001`）。
- **验证命令与结果**：`docker compose ps` 全绿；`Wp008TokenFixture` 返回 `WP008-FIXTURE-OK identities=[adminToken, cargoAgentToken]`。
- **异常与处置**：宿主机无 Node，统一通过 `compose.tools.yaml` `documentation` 与 `mcr.microsoft.com/playwright:v1.61.1-noble` 容器执行。
- **下步衔接**：令牌可直接挂载给 WP-1 采图脚本使用；如超过 20 分钟 TTL 可一键重签。

### Step 0.3 — 采图公共库与站点配置前置（`DONE` | 2026-12-25 09:55:00）
- **输入前置**：Step 0.1 完成。
- **变更产物**：更新 `scripts/fixtures/erp-wiki-capture-lib.mjs`（补全 `cargo`/`master`/`sales`/`finance*`/`partnerMdm` 等 14 个命名空间裸键正则）、`docs/scripts/prepare-site.mjs`（开放 `WIKI-17` 与 `cargoOps` 5 篇子组）、`docs/scripts/prepare-site.test.mjs`、`docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json`。
- **量化核对**：四语配置文件同步新增 1 个章节标题（`WIKI-17`）与 14 个新页面 `navTitles`。
- **验证命令与结果**：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "npm --prefix /workspace/docs test"` → **29/29 PASS (0 fail)**。
- **异常与处置**：无。
- **下步衔接**：WP-0 验收通过，落盘 `handovers/WP-0-handover.md`，进入 WP-1 航空货运四语采图。

### Step 1.1 — 核验与补齐航空货运 7 阶段真实演示数据（`DONE` | 2026-12-25 10:04:10）
- **输入前置**：WP-0 交接单完成，容器健康与 `adminToken`/`cargoAgentToken` 就绪。
- **变更产物**：复用库内全链路验收基线（126 航段、95 舱位池、5 订舱单、2 改单、1 CBA `v1`、1 拉货 `PULL-D153572F`、1 ULD、12 通知），并新增代理门户实测订舱单 `RES-7158F3F1-2`（无单号 `AGT001 / SH0001`、`CK221 / 2026-12-29`、`15 件 / 180.000 kg`）。
- **量化核对**：7 阶段全部有真实数据落库。
- **验证命令与结果**：`POST /api/booking/portal/reservations` → `http=200 code=200 resNo=RES-7158F3F1-2`。
- **异常与处置**：首次以 `112-10254521` 测试触发了票证代理归属越权拦截（`code=403`），改为无单号建单成功，同时验证了票证防线生效。
- **下步衔接**：执行 Step 1.2–1.4 三组四语 Playwright 采图。

### Step 1.2–1.4 — 航空货运三组 28 场景 × 4 语采图（`DONE` | 2026-12-25 10:06:46）
- **输入前置**：Step 1.1 数据就绪。
- **变更产物**：新建 `scripts/fixtures/capture-cargo-capacity-pricing.mjs`（8 场景/32 图）、`capture-cargo-booking-approve.mjs`（9 场景/36 图）、`capture-cargo-ops-portal.mjs`（11 场景/44 图）。
- **量化核对**：`32 + 36 + 44 = 112` 张 `1440×900` 四语 PNG，全部 `0 pageerror`、`0 failed_api_calls`、`0` 裸 i18n 键。
- **验证命令与结果**：3 个容器化 Playwright 任务全部 `CAPTURE_OK`。
- **异常与处置**：视觉抽检发现 `booking-allocate-120` 首次采图因 `el-input-number` 列位偏移导致件数/重量错位，已修正索引并重拍复核通过。
- **下步衔接**：执行 Step 1.5 入库审计与清单同步。

### Step 1.5 — 航空货运截图审计、入库与清单登记（`DONE` | 2026-12-25 10:08:04）
- **输入前置**：112 张四语截图及 3 份子回执完成。
- **变更产物**：新建 `scripts/fixtures/register-cargo-wiki-screenshots.mjs`、生成 `docs/reference/evidence/cargo-wiki-2026.json`、入库 112 张 PNG 至 `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/`、更新 `omni-frontend/e2e-docs/screenshot-manifest.yaml`、`screenshot-coverage.yaml`（新增 `cargo-tutorial`）与 `screenshot-matrix.csv`。
- **量化核对**：`REGISTER_CARGO_OK total=112 updated=0 added=112`，同语种跨场景零同字节重复。
- **验证命令与结果**：`npm --prefix /workspace/tools/omni-cli run docs:screenshots:check` → **`文档质量检查通过：scope=screenshots`**。
- **异常与处置**：无。
- **下步衔接**：WP-1 验收通过，落盘 `handovers/WP-1-handover.md`，进入 WP-2 编写 10 篇航空货运中文 Wiki。

### Step 2.1–2.2 — `WIKI-03` 航空货运 5 篇中文图文使用教程（`DONE` | 2026-12-25 10:10:00）
- **输入前置**：WP-1 交接单及 112 张四语截图就绪。
- **变更产物**：改写 `docs/wiki/usage-cargo.md`（七阶段全景导览），新建 `usage-cargo-capacity-pricing.md`、`usage-cargo-booking-approve.md`、`usage-cargo-change-cba-pull.md`、`usage-cargo-portal-rules.md`。
- **量化核对**：5 篇教程共嵌入 28 张航空货运真机截图，全部严守 `usage-articles` 零代码围栏边界。
- **验证命令与结果**：`check-wp2.mjs` 通过。
- **异常与处置**：无。
- **下步衔接**：继续编写 `WIKI-17` 5 篇架构专题。

### Step 2.3–2.4 — `WIKI-17` 航空货运 5 篇架构专题与入口同步（`DONE` | 2026-12-25 10:12:00）
- **输入前置**：Step 2.1–2.2 完成。
- **变更产物**：新建 `docs/wiki/cargo-architecture-three-services.md`、`cargo-validation-and-pricing-engine.md`、`cargo-approval-allocation-and-change.md`、`cargo-cba-fbl-and-pull-goods.md`、`cargo-portal-openapi-and-flags.md`；更新 `docs/cargo-booking.md` §6 关联文档；刷新 `doc-sync-matrix.csv` 中 10 篇中文 SHA-256。
- **量化核对**：`WP2_CHECK_OK docs=10 imageRefs=43`（零断链、零 BOM、零 usage 违规）。
- **验证命令与结果**：`node /scratch/check-wp2.mjs` → `WP2_CHECK_OK docs=10 imageRefs=43`。
- **异常与处置**：无。
- **下步衔接**：WP-2 验收通过，落盘 `handovers/WP-2-handover.md`，进入 WP-3 ERP 交互与异常态四语补图采集。

### Step 3.1 — ERP 交互与异常态演示数据核验及令牌刷新（`DONE` | 2026-12-25 10:15:00）
- **输入前置**：WP-2 交接单完成。
- **变更产物**：刷新 `adminToken`（TTL 1200s）；核验库内未映射 CRM 商机 5（真实返回 `code=409 MASTER_MAPPING_MISSING:CRM:CUSTOMER:5`）、`WO-TRACE-001` 未确认工序、`WO-TRACE-002` 批次血缘、2 条 `OPEN` 应付三单差异、1 个活跃信控资金池、3 笔 `CONFIRMED` 应收收款与 HR `2026-11` 计薪输入预览数据。
- **量化核对**：6 大 ERP 模块 22 个交互场景均命中真实运行数据。
- **验证命令与结果**：API 探针全部返回预期业务数据；`POST /api/sales/quote`（商机 5）实测返回 `code=409` 且不落库。
- **异常与处置**：无。
- **下步衔接**：执行 Step 3.2–3.3 四语交互采图。

### Step 3.2–3.3 — ERP 22 场景 × 4 语交互与异常态采图（`DONE` | 2026-12-25 10:22:07）
- **输入前置**：Step 3.1 数据与令牌就绪。
- **变更产物**：新建 `scripts/fixtures/capture-erp-o2c-inv-mfg-ops.mjs`（12 场景/48 图）与 `capture-erp-fin-prj-hr-ops.mjs`（10 场景/40 图）。
- **量化核对**：`48 + 40 = 88` 张 `1440×900` 四语 PNG，全部 `0 pageerror`、`0 failed_api_calls`、`0` 裸 i18n 键。
- **验证命令与结果**：两个容器 Playwright 任务均输出 `CAPTURE_OK`。
- **异常与处置**：① 动态读取盘点首行 SKU 过滤避免硬编码；② 项目工时页自动切换含任务项目；③ `sales/quote` 行输入改用 `input[inputmode="numeric/decimal"]` 精确定位并捕获真实 409 冲突提示条。
- **下步衔接**：执行 Step 3.4 入库审计与清单登记。

### Step 3.4 — ERP 交互补图审计、入库与清单登记（`DONE` | 2026-12-25 10:23:44）
- **输入前置**：88 张 ERP 交互四语截图与 2 份子回执完成。
- **变更产物**：新建 `scripts/fixtures/register-erp-deep-screenshots.mjs`、生成 `docs/reference/evidence/erp-wiki-deep-2026.json`、入库 88 张 PNG 至 `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/`、更新 `screenshot-manifest.yaml` 与 `screenshot-matrix.csv`。
- **量化核对**：`REGISTER_ERP_DEEP_OK total=88 updated=0 added=88`，同语种跨场景零同字节重复。
- **验证命令与结果**：`npm --prefix /workspace/tools/omni-cli run docs:screenshots:check` → **`文档质量检查通过：scope=screenshots`**。
- **异常与处置**：无。
- **下步衔接**：WP-3 验收通过，落盘 `handovers/WP-3-handover.md`，进入 WP-4 重构 ERP 中文 Wiki。

### Step 4.1–4.2 — `WIKI-14` ERP 8 篇中文深度专题与旧文退役（`DONE` | 2026-12-25 10:27:00）
- **输入前置**：WP-3 交接单及 88 张 ERP 交互四语截图就绪。
- **变更产物**：扩写 `erp-architecture-panorama.md`、`erp-inventory-valuation.md`、`erp-auto-posting-closing.md`；新建 `erp-sales-o2c-credit.md`、`erp-manufacturing-mrp-wip.md`、`erp-finance-apar-treasury.md`、`erp-project-profitability.md`、`erp-hr-privacy-payroll.md`；退役删除 `erp-mfg-project-hr-integration.md` 并更新 `docs/{manufacturing,project,hr}.md` 关联链接。
- **量化核对**：`WIKI-14` 共 8 篇，篇篇配 Mermaid 架构/时序图与真机截图。
- **验证命令与结果**：`check-wp4.mjs` 通过。
- **异常与处置**：无。
- **下步衔接**：继续完成 `WIKI-15` 补图与 `WIKI-03` 6 篇教程升级。

### Step 4.3–4.5 — `WIKI-15` MDM 补图、`WIKI-03` ERP 6 篇升级与首页同步（`DONE` | 2026-12-25 10:30:00）
- **输入前置**：Step 4.1–4.2 完成。
- **变更产物**：为 `mdm-{why-hub-and-spoke,authority-boundaries,event-sync-inbox,fallback-and-guardrails}.md` 嵌入 9 张真机图（保留全部 `<!-- omni:source -->` 摘录原文）；升级 `usage-{sales,inventory,manufacturing,finance,project,hr}.md` 嵌入全部 22 场景交互/异常图并修正原理传送门；更新 `docs/wiki/index.md`；刷新 `doc-sync-matrix.csv`。
- **量化核对**：`WP4_CHECK_OK docs=19 imageRefs=98`（零断链、零 BOM、零 usage 违规、零退役文档残留引用）。
- **验证命令与结果**：`node /scratch/check-wp4.mjs` → `WP4_CHECK_OK docs=19 imageRefs=98`。
- **异常与处置**：修正 `mdm-fallback-and-guardrails.md` 既有重复章节号（两个 `## 五、` → 末尾改为 `## 六、`）。
- **下步衔接**：WP-4 验收通过，落盘 `handovers/WP-4-handover.md`，进入 WP-5 四语翻译与 AI 审校签核。

### Step 5.1–5.2 — 航空货运 + ERP + MDM + 首页及服务事实三语译文全量同步（`DONE` | 2026-12-25 11:05:17）
- **输入前置**：WP-4 交接单完成，全部 33 篇受影响中文 Markdown 与 200 张四语新截图就绪。
- **变更产物**：并行完成 99 份 `.en.md` / `.jp.md` / `.kr.md` 译文新建与同步（航空货运 10 篇 + `cargo-booking` §6 = 33 份；`WIKI-14` 8 篇 = 24 份；`WIKI-15` 4 篇 + `WIKI-03` ERP 6 篇 + `wiki/index` + `manufacturing`/`project`/`hr` §4 = 42 份）。
- **量化核对**：`AUDIT_PASSED docs=34 files=136 imageRefs=564`（0 BOM、0 `zh-CN` 借图泄漏、0 断链、0 `usage-articles` 违规、0 退役文档残留引用、`<!-- omni:source -->` 逐字节一致）。
- **验证命令与结果**：`node /scratch/wp5-audit-and-signoff.mjs --audit-only` 全通过。
- **异常与处置**：首次审计对 `docs/wiki/index.{en,jp,kr}.md` 顶部的跨语种语言切换链接产生 9 条预期白名单提示，已将其纳入合法语言切换链接白名单后复跑清零。
- **下步衔接**：执行 Step 5.3–5.4 清理退役键、生成 34 份授权 AI 审校证据并刷新清单与复核队列。

### Step 5.3–5.4 — 四语站点文案清理、AI 审校证据签核与清单/复核队列刷新（`DONE` | 2026-12-25 11:08:00）
- **输入前置**：Step 5.1–5.2 全部 99 份译文审计通过。
- **变更产物**：从 `docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json` 清理退役键 `erp-mfg-project-hr-integration`；生成 34 份授权 AI 审校证据 `docs/reference/reviews/<id>-2026-12-25.json`（依据 ADR-0005）；更新 `docs/docs-manifest.yaml`（新增 14 篇、移除 1 篇退役文档、调整 `WIKI-14` `wiki_order` 1..8、刷新 34 项摘要与 `synchronized` 签核、将 `docs/plans/wiki-erp-cargo-upgrade/` 登记至 `source_only`）；重新生成 `docs/i18n-review-queue.md`。
- **量化核对**：事实源 154 篇（Chinese-only 11），译文行 429 篇，**待复核 0 篇，已完成 429 篇**。
- **验证命令与结果**：Docker 内运行 `npm --prefix /workspace/docs test`（29/29 PASS）、`docs-review-queue.mjs --check`（PASS）、`docs-quality.mjs --scope={inventory,links,i18n}`（3/3 PASS）。
- **异常与处置**：无。
- **下步衔接**：WP-5 验收通过，落盘 `handovers/WP-5-handover.md`，进入 WP-6 执行全量质量门禁、VitePress 生产构建与四语浏览器巡检。

### Step 6.1 — 全套 Docker 质量门禁与 VitePress 生产构建（`DONE` | 2026-12-25 11:15:27）
- **输入前置**：WP-5 交接单完成，全部 154 篇文档与 429 条译文签核通过。
- **变更产物**：构建静态站点产物 `docs/.vitepress/dist`（604 个规范页 + 4 个语言首页，未污染 git 追踪）。
- **量化核对**：`docs test` 29/29 PASS；`docs:preset:check` 4/4 语 PASS；`docs:quality` (`scope=all`) PASS；`test:quality-gates`（`links` / `i18n` / `screenshots` / `sensitive` / `readme` / `docs-review-queue`）全绿；`vitepress build` 耗时 `211.73s` 零报错。
- **验证命令与结果**：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "npm --prefix /workspace/docs test && npm --prefix /workspace/tools/omni-cli run docs:preset:check && npm --prefix /workspace/tools/omni-cli run docs:quality && npm --prefix /workspace/tools/omni-cli run test:quality-gates && npm --prefix /workspace/docs run build"` → `exit 0`。
- **异常与处置**：无。
- **下步衔接**：执行 Step 6.2 对构建产物做 Playwright 四语浏览器全量渲染巡检。

### Step 6.2 — 四语 VitePress 全量浏览器巡检与视觉复核（`DONE` | 2026-12-25 11:25:02）
- **输入前置**：Step 6.1 生成 `docs/.vitepress/dist`。
- **变更产物**：将 `docs/scripts/browser-check.mjs` 的防死循环上限由 `600` 调整为 `1000`（因全站新增 13 篇净发布文档 × 4 语 = +52 页，合法规范页已增至 `604` 页）；在仓外临时目录产出 16 张浏览器巡检截图与 `wiki-browser-evidence.json`。
- **量化核对**：巡检覆盖 **604 个规范页、1,092 张渲染图片（全部 `naturalWidth > 0`）、15,284 个锚点、8 个退役/未发布旧页 404 验证、四语侧边栏章序（含 `WIKI-17`）、站内搜索不跨语种泄漏、Mermaid 零报错零裁剪、桌面 1440×900 与移动 390×844 零横向溢出、0 `pageerror`**。
- **验证命令与结果**：`mcr.microsoft.com/playwright:v1.61.1-noble` 容器运行 `browser-check.mjs` → `{"status":"pass"}` (`exit 0`)；人工目视复核 `wiki-index-zh-CN.png` 与 `wiki-index-en-US.png` 侧边栏与排版正常。
- **异常与处置**：因全站规范页数由 ~552 增至 604，提前放宽 `browser-check.mjs` 无限循环保护阈值 `600 → 1000`。
- **下步衔接**：执行 Step 6.3–6.4 刷新台账矩阵、核对 git 洁净度并出具最终结项报告。

### Step 6.3–6.4 — 台账收口、工作区洁净度核验与最终结项（`DONE` | 2026-12-25 11:28:00）
- **输入前置**：Step 6.1–6.2 全量门禁与浏览器巡检 100% 通过。
- **变更产物**：刷新 `doc-sync-matrix.csv`（35 行全量终态摘要与审校路径）、更新 `ledger.md` 至全绿、出具 `handovers/WP-6-final-acceptance.md`。
- **量化核对**：`screenshot-matrix.csv` 50/50 场景（200 张四语新图）`DONE`；`doc-sync-matrix.csv` 34 篇同步 + 1 篇退役全闭环；`git status` 核验无临时令牌、无构建缓存污染、无多余调试文件残留。
- **验证命令与结果**：容器内 `git status --short` 洁净度核对完成。
- **异常与处置**：无。
- **下步衔接**：全计划（WP-0 ~ WP-6）正式结项，交付最终验收总结。
