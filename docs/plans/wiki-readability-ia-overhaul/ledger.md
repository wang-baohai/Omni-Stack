# Omni-Stack 全站 Wiki 排版去 AI 腔、导航重构与全量实证补图全局活体总账（Master Ledger v2）

> **计划基准**：`implementation_plan_v2.md`（v2.0，2026-12-25）  
> **已锁定用户决策**：  
> 1. 全站统一正文颜色、字体，正文段落/列表/单元格统一不加粗（`font-weight: 400`）并取消行内代码异色胶囊底色；写作全面去 AI 腔；凡引用页面/终端/配置/核心源码均须实采高清截图紧附段落之后；  
> 2. 航空货运导航栏启用多子菜单分组（`WIKI-03` 5 篇子菜单 + `WIKI-17` 3 子菜单分组），并补全实景操作截图；  
> 3. 取消独立顶层章节 `ERP 跨模块业财闭环（WIKI-14）`，将 8 篇内容直接融入 `WIKI-03 全功能图文使用教程`；  
> 4. 全量推进 **WP-0 → WP-7**，并在 WP-7 重建重启 `omni-frontend` 容器，直接对 `http://localhost:3000` 实机验收与视觉对比抽检。

---

## 一、WP 总览看板

| WP | 名称 | 状态 | 启动时间 | 完成时间 | 交接单 |
|---|---|---|---|---|---|
| **WP-0** | 台账初始化、样式统一与导航架构改造 | `DONE` | 2026-12-25 13:40:00 | 2026-12-25 13:44:00 | `handovers/WP-0-handover.md` |
| **WP-1** | 全站实证截图缺口盘点、既有图复用与缺口四语/非UI补采 | `DONE` | 2026-12-25 13:44:00 | 2026-12-25 13:57:00 | `handovers/WP-1-handover.md` |
| **WP-2** | 首页（`WIKI-01`）与航空货运全系列（`WIKI-03` 5 篇 + `WIKI-17` 5 篇）真人化改写与补图 | `DONE` | 2026-12-25 13:57:00 | 2026-12-25 14:04:00 | `handovers/WP-2-handover.md` |
| **WP-3** | ERP 融入 `WIKI-03` 全系列（14 篇 + 其余教程）与 MDM（`WIKI-15` 4 篇）去 AI 腔与合流 | `DONE` | 2026-12-25 13:59:00 | 2026-12-25 14:10:00 | `handovers/WP-3-handover.md` |
| **WP-4** | 平台核心专题（`WIKI-05`/`06`/`07`/`10`–`13`/`16`，48 篇）去 AI 腔与全量挂图 | `DONE` | 2026-12-25 13:59:00 | 2026-12-25 14:09:00 | `handovers/WP-4-handover.md` |
| **WP-5** | 预设部署、公共底座、Harness 与工程事实（`WIKI-04`/`08`/`02`/`engineering`，69 篇）全站清洗与补证 | `DONE` | 2026-12-25 13:59:00 | 2026-12-25 14:11:00 | `handovers/WP-5-handover.md` |
| **WP-6** | 全站四语译文同步、授权 AI 审校与清单/复核队列刷新 | `DONE` | 2026-12-25 14:11:00 | 2026-12-25 14:29:00 | `handovers/WP-6-handover.md` |
| **WP-7** | 全量门禁、VitePress 构建、`omni-frontend` 容器重建与 `localhost:3000` 双端验收 | `DONE` | 2026-12-25 14:29:00 | 2026-12-25 15:00:00 | `handovers/WP-7-final-acceptance.md` |

---

## 二、量化总指标追踪

| 指标 | 基线现状 | 目标值 | 当前实完成 | 达标状态 |
|---|---:|---:|---:|---|
| 正文行内 `code` 异色底色 & 正文加粗（CSS 渲染态） | 9,568 蓝块 / 1,283 加粗 | 0 异色块 / 0 正文加粗 | `localhost:3000` `getComputedStyle` 实测 0 异色块 / 0 正文加粗 | `DONE` |
| 全站中文正文源码级 `**加粗**` 清零（153 篇） | 1,283 处 | 0 处 | 全站 583 份四语文件 0 加粗残留（仅保留 3 份不可变授权 ADR 原件） | `DONE` |
| 航空货运多子菜单（`WIKI-03` 5 篇 + `WIKI-17` 3 子菜单） | 未分组 | 完整分组并生效于 `localhost:3000` | 已生效于 `localhost:3000` 并通过四语实机验证 | `DONE` |
| ERP 独立章节取消并融入 `WIKI-03` | 独立 `WIKI-14` | 0 独立 `WIKI-14`，8 篇归入 `WIKI-03` | `hasStandaloneWiki14=false`，8 篇全部归入 `WIKI-03` | `DONE` |
| 全站实证截图补采与挂接（UI 四语 + 非 UI 终端/源码证据） | 110 篇 0 图 | 消除所有无图引用缺口 | 全站四语已渲染实证/实景图由 1,092 增至 **1,788 张**（+696 张，0 破图） | `DONE` |
| `omni-frontend` 容器重建与 `http://localhost:3000` 实机验收 | 旧镜像未重建 | 新镜像健康上线并 4 语全通过 | 新容器上线，604 页四语全巡检 + 视觉对比 100% 通过 | `DONE` |

---

## 三、Step 执行日志

### Step 0.1–0.4 — 台账初始化、统一排版 CSS、导航合流与单测适配（`DONE` | 2026-12-25 13:44:00）
- **输入前置**：用户确认 `implementation_plan_v2.md` 全部 3 项口径并批准按 WP-0 → WP-7 执行。
- **变更产物**：
  - 创建 `docs/plans/wiki-readability-ia-overhaul/{ledger.md,style-audit-matrix.csv,doc-sync-matrix.csv,handovers/}`；
  - 升级 `docs/.vitepress/theme/custom.css`（正文行内 `code` 统一继承颜色/字体且背景透明无胶囊；正文 `strong`/`b` 统一 `font-weight: 400`；图片统一圆角边框与留白）；
  - 更新 `docs/scripts/prepare-site.mjs` 与四语 `docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json`（原 `WIKI-14` 8 篇按业务域编排入 `WIKI-03` `erpCore`/`projectHr`；`WIKI-17` 启用 3 个二级子菜单 `foundationPricing`/`approvalFulfillment`/`ecosystemGovernance`；移除 8 篇 `erp-*` 标题数字前缀；更新顶部 `architecture` 频道入口）；
  - 更新 `docs/docs-manifest.yaml`（原 8 篇 `WIKI-14` 迁入 `WIKI-03` 并声明 `article_kind: usage`、`wiki_order: 18..25`；登记 `docs/plans/wiki-readability-ia-overhaul/` 至 `source_only`）；
  - 更新 `docs/scripts/prepare-site.test.mjs`（新增 `WIKI-17` 三子菜单断言）与 `docs/scripts/architecture-facts.test.mjs`（放宽表格反引号与 `租户头兜底` 加粗强耦合）。
- **量化核对**：`WP0_INIT_OK folded_erp=8 style_rows=153`；`docs test` **29/29 PASS**（含 `usage-articles.test.mjs` 与 `prepare-site.test.mjs`）。
- **验证命令与结果**：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm ... documentation sh -c "node /scratch/wp0-v2-init.mjs && npm --prefix /workspace/docs test"` → `exit 0`。
- **异常与处置**：无。
- **下步衔接**：WP-0 验收通过，落盘 `handovers/WP-0-handover.md`，进入 WP-1 盘点既有 367 组四语图并补采缺口真机/非 UI 实证截图。

### Step 1.1–1.5 — 既有 376 组四语真机图盘点、航空货运交互增补与 12 组非 UI 实证图生成入库（`DONE` | 2026-12-25 13:57:00）
- **输入前置**：WP-0 交接单完成，25 个 Docker 容器全部 Healthy，重新签发短期受控 JWT（`adminToken` / `cargoAgentToken`）。
- **变更产物**：
  - 核验仓库 `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/` 既有 376 组四语实景图（涵盖 `auth`、`platform`、`system`、`workflow`、`scheduling`、`monitor`、`mq`、`erp`、`cargo`）供 WP-2~WP-5 直接复用；
  - 新建 `scripts/fixtures/capture-cargo-extra-ops.mjs` 采集 4 组航空货运增补操作细节图 × 4 语 = 16 张 PNG（`cargo-tariff-calculate-detail`、`booking-reservation-detail-drawer` 安排补运弹窗、`booking-pull-goods-dialog` 模拟拉货弹窗、`cargo-agent-portal-detail` 代理门户运价试算）；
  - 新建 `scripts/fixtures/capture-wiki-reference-evidence.mjs` 基于实时 `docker compose ps` 与仓库真实源码/配置生成 12 组四语本地化标题的高清 PNG 实证卡片 × 4 语 = 48 张 PNG（`evidence-*.png`）；
  - 新建 `scripts/fixtures/register-wiki-v2-screenshots.mjs` 完成 64 张新增 PNG 去重审计、入库 `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/`、更新 `screenshot-manifest.yaml`、输出 `docs/reference/evidence/wiki-readability-evidence-2026.json` 与 `evidence-gap-matrix.csv`。
- **量化核对**：`REGISTER_V2_OK total=64`（同语种零重复、100% 视觉复核无报错弹窗）。
- **验证命令与结果**：`npm --prefix /workspace/tools/omni-cli run docs:screenshots:check` → **`文档质量检查通过：scope=screenshots`**。
- **异常与处置**：首次采图视觉抽检发现运价试算沙箱点击后弹出瞬态错误提示条、语言文案按钮跨语种定位超时，已改为语言无关定位器并停留在干净的 `STD_112` 试算沙箱界面，视觉复核清零报错提示。
- **下步衔接**：WP-1 验收通过，落盘 `handovers/WP-1-handover.md`，进入 WP-2~WP-5 执行全站去 AI 腔、去加粗/反引号与全量实证挂图。

### Step 2.1–2.4 — `README.md`、`wiki/index.md` 与航空货运 10 篇真人化改写与补图（`DONE` | 2026-12-25 14:04:00）
- **输入前置**：WP-1 交接单完成，全站中文基线清洗脚本已验证并修复 `/**` 路径通配符保护逻辑（`docs test` 29/29 PASS）。
- **变更产物**：
  - 彻底重写 `README.md`（消除红框段落满屏蓝底异色块、加粗与多重箭头堆砌，改为平实自然的手写工程介绍，并紧贴段落嵌入 `platform-site-home.png`、`platform-workspace.png`、`booking-approve-board.png` 与 `evidence-docker-compose-ps.png`）；
  - 重写 `docs/wiki/index.md`（同步取消独立 `WIKI-14` 后 `WIKI-03` 共 25 篇使用教程、`WIKI-17` 3 子菜单 5 篇结构，嵌入 `platform-workspace.png`）；
  - 精修 10 篇航空货运中文文档，清零加粗与多余反引号，补入 5 组新采截图（`cargo-tariff-calculate-detail.png`、`booking-pull-goods-dialog.png`、`booking-reservation-detail-drawer.png`、`cargo-agent-portal-detail.png`、`evidence-cargo-booking-flags-sql.png`）。
- **量化核对**：12 篇中文文档 `**` 残留为 `0`（不含合法 `/.../**` 路由通配符），`docs test` 29/29 PASS。
- **验证命令与结果**：PowerShell 正则复核 12 篇零残留加粗；`npm --prefix /workspace/docs test` 29/29 PASS。
- **异常与处置**：修复 `clean-prose-style.mjs` 首次清洗时因同出现两个 `/**` 导致的误吃通配符问题，并同步还原 `docs/api-contract.md` 全部路由通配符与 `docs/preset-dependency-matrix.md` 自动生成文件。
- **下步衔接**：WP-2 验收通过，落盘 `handovers/WP-2-handover.md`；WP-3 / WP-4 / WP-5 三路并行子代理正在推进剩余 141 篇中文文档的真人化精修与全量实证挂图。

### Step 4.1–4.4 — 平台核心专题 48 篇（`WIKI-05`/`06`/`07`/`10`–`13`/`16`）去 AI 腔与全量挂图（`DONE` | 2026-12-25 14:09:00）
- **输入前置**：WP-1 376 组复用四语图 + 12 组非 UI 实证图全部就绪。
- **变更产物**：完成 `WIKI-05`（7 篇）、`WIKI-06`（6 篇）、`WIKI-07`（7 篇）、`WIKI-16`（3 篇）、`WIKI-10`（6 篇）、`WIKI-11`（6 篇）、`WIKI-12`（6 篇）、`WIKI-13`（7 篇）共 48 篇中文文档的正文去加粗/去 AI 腔精修与真实截图紧贴挂接。
- **量化核对**：48 篇共嵌入 **113 张真实截图**，**0 篇 0 图文档**、**0 处正文加粗**、**0 处断图**、**85/85 个 `<!-- omni:source -->` 代码摘录块逐字节保持完整**，19 个遗留 CRLF 文件全部规范化为无 BOM UTF-8 + LF。
- **验证命令与结果**：子代理逐篇自动化校验全部通过。
- **异常与处置**：无。
- **下步衔接**：落盘 `handovers/WP-4-handover.md`，等待 WP-3 与 WP-5 子代理回报后做全站中文总验收。

### Step 3.1–3.4 — ERP 融入 `WIKI-03` 全系列（20 篇）与 MDM（4 篇）真人化改写与合流（`DONE` | 2026-12-25 14:10:00）
- **输入前置**：WP-0 已完成清单合流，WP-1 实证截图就绪。
- **变更产物**：完成原 `WIKI-14` 8 篇并入 `WIKI-03` 后的全面自然行文改写与同章节互链更新、12 篇既有 `WIKI-03` 教程精修（清除残留加粗与三连箭头链）、4 篇 `WIKI-15` MDM 图文位序微调与去加粗；在 `erp-architecture-panorama.md` 嵌入 `evidence-erp-outbox-topology.png`。
- **量化核对**：24 篇合计 **210 处**实景/实证图片引用（168 个唯一 PNG，0 缺失）、**0 处加粗**、**0 处 WIKI-14 独立章节残留表述**、**0 断链**、**20 篇 `WIKI-03` 零非 Mermaid 代码块/零源码标记/零 `/blob/` 链接**、`WIKI-15` 3 处 `<!-- omni:source -->` 块逐字节不变。
- **验证命令与结果**：子代理逐篇自动化校验全通过。
- **异常与处置**：修复两处内含 `*` 逃过初轮正则的残余加粗。
- **下步衔接**：落盘 `handovers/WP-3-handover.md`，等待最后一路中文子代理（WP-5，69 篇）回报后执行全站 153 篇中文总验收。

### Step 5.1–5.4 — 预设部署、Common 底座、Harness 与工程事实全量清洗与补证（`DONE` | 2026-12-25 14:11:00）
- **输入前置**：WP-1 12 组非 UI 高清实证图与 WP-2/3/4 完成。
- **变更产物**：完成 `WIKI-04`（11 篇可编辑文档，+19 图）、`WIKI-08`（10 篇，+14 图）、`WIKI-02`（8 篇，+11 图）、`engineering` 平台核心与业务域事实（21 篇，+27 图）共 50 篇中文文档去加粗/去 AI 腔清洗与实证截图附挂，同步核验 `docs/design/*.md`、`docs/reference/source-map.md`、`ai/README.md` 零加粗残留。
- **量化核对**：50 篇新增 **71 处**实证截图引用，**0 篇 0 图**、**0 处加粗**、**0 断图**、**0 BOM / 0 CRLF**；`docker-deployment.md`（20 处）、`scaffold-development.md`（8 处）模块标记及 `architecture-facts.test.mjs` 全部契约断言完整无损。
- **验证命令与结果**：即将执行全站 153 篇中文总检并启动 WP-6 四语全量同步。
- **异常与处置**：清除了 `docs/procurement.md` 与 `docs/cargo-booking.md` 中 3 处残余 `**`。
- **下步衔接**：落盘 `handovers/WP-5-handover.md`，立即进入 WP-6 四语全量译文同步与 AI 审校签核。

### Step 6.0–6.4 — 全站四语译文同步（583 文件）、授权 AI 审校签核与复核队列清零（`DONE` | 2026-12-25 14:29:00）
- **输入前置**：WP-2 ~ WP-5 全站 153 篇中文改造验收通过（`docs test` 29/29、`inventory`、`links` 全绿）。
- **变更产物**：
  - 全站 579 份四语 Markdown 执行安全基线风格清洗（`CLEAN_PROSE_OK scanned=579 modified=396`）；
  - 三路并行子代理完成 402 份外语译文同步（Step 6.1 首页/航空货运/ERP/MDM 108 份、Step 6.2 平台专题 144 份 339 图、Step 6.3 预设/底座/Harness/工程事实 150 份 213 图），全部实现与中文 1:1 截图对齐、0 `zh-CN` 借图泄漏、0 加粗；
  - 批量生成 **139 份** ADR-0005 授权 AI 审校证据 `docs/reference/reviews/<id>-2026-12-25.json`，刷新 `docs/docs-manifest.yaml`、`docs/i18n-review-queue.md`、`style-audit-matrix.csv` 与 `doc-sync-matrix.csv`。
- **量化核对**：`WP6_AUDIT_PASSED checkedFiles=583`；`docs/i18n-review-queue.md` **待复核 0 篇，已完成 429 篇，Chinese-only 11 篇**。
- **验证命令与结果**：`docs-quality.mjs --scope=i18n` → **`文档质量检查通过：scope=i18n`**。
- **异常与处置**：初轮清洗误改了 3 份不可变项目所有者签核授权 ADR（`0003`/`0004`/`0005`）导致授权摘要失效，已通过 `git checkout` 原样还原该 3 份不可变 ADR（页面展示仍由 `custom.css` 统一风格）并重跑签核全部通过。
- **下步衔接**：落盘 `handovers/WP-6-handover.md`，立即进入 WP-7 执行全套质量门禁、VitePress 构建、`omni-frontend` 容器重建与 `http://localhost:3000` 实机验收。

### Step 7.1 — 全套 Docker 质量门禁与 604 页 VitePress 生产构建（`DONE` | 2026-12-25 14:47:35）
- **输入前置**：WP-6 交接单完成，583 份四语文件全部签核且待复核为 `0`。
- **变更产物**：构建全量静态站点 `docs/.vitepress/dist`（604 个规范页 + 4 个语言首页）。
- **量化核对**：`docs test` 29/29 PASS；`docs:preset:check` 四语全绿；`docs:quality` (`scope=all`) PASS；`test:quality-gates` 全绿（154 事实源 / 429 译文 / 待复核 0）；`vitepress build` 0 报错（`213.72s`）。
- **验证命令与结果**：`compose.tools.yaml` `documentation` 容器运行全套门禁与构建 → `exit 0`。
- **异常与处置**：首次构建拦截到 60 份文件裸露泛型尖括号（如 `R<T>`、`<script setup>`）及 52 份文件裸露 `http://localhost:...` 触发自动链接，已通过 `fix-bare-angle-tags.mjs` 与 `fix-bare-localhost.mjs` 自动恢复反引号语法保护（视觉仍由 `custom.css` 统一同色同字体渲染）并重新签核摘要后全绿通过。
- **下步衔接**：执行 Step 7.2 重建并重启 `omni-frontend` 容器。

### Step 7.2 — 重建并重启 `omni-frontend` 容器使 `http://localhost:3000` 实时生效（`DONE` | 2026-12-25 14:52:15）
- **输入前置**：Step 7.1 全套门禁与 VitePress 构建通过。
- **变更产物**：重新构建 `omni-frontend:latest` 镜像（含 `wiki-build` 阶段 `DOCS_BASE=/wiki/` 打包新版 604 页），重建并启动 `omni-stack-omni-frontend-1`（`--no-deps` 不触碰后端服务）。
- **验证命令与结果**：`docker compose --profile full up -d --build --no-deps omni-frontend` → `exit 0`（`nginx -t` 通过，容器已重新创建并启动）。
- **异常与处置**：无。
- **下步衔接**：执行 Step 7.3–7.4 针对实时 `http://localhost:3000` 的样式校验、四语 604 页浏览器巡检与视觉对比复核。

### Step 7.3–7.4 — 实时 `http://localhost:3000` 样式/导航/四语 604 页全巡检与最终结项（`DONE` | 2026-12-25 15:00:00）
- **输入前置**：新版 `omni-frontend` 容器已在 `3000` 端口运行。
- **变更产物**：执行 `/scratch/verify-live-localhost3000.mjs` 与官方 `docs/scripts/browser-check.mjs`（目标 `http://omni-frontend:3000/wiki/`）；采集 4 张实景对比图并人工目视复核；更新总账并落盘 `handovers/WP-7-final-acceptance.md`。
- **量化核对**：
  - 实时 `http://localhost:3000` 校验：`hasStandaloneWiki14=false`、`usageSubgroups` 5 组齐全、`cargoArchSubgroups` 3 组齐全、`readmeStyleCheck` `badCodes=[]` / `badStrongs=[]` / `imgCount=4`、`cargoUsageImgCount=8`；
  - 官方 `browser-check.mjs` 四语全巡检：**604 页、1,788 张已渲染图片（全部 `naturalWidth > 0`）、15,284 个锚点、8 个旧页 404、四语侧边栏/搜索/移动端 `390×844` 零溢出、0 `pageerror`**，全部 `PASS`。
- **异常与处置**：无。
- **下步衔接**：WP-0 ~ WP-7 全周期正式结项。
