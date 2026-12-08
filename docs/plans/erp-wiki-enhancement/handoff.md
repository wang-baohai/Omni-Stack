# ERP Wiki 完善与可读性升级交接账本（ERP-WIKI-2026）

> 本文件按 D5 纪律在每个 Step 与每个 WP 完成后追加结构化交接记录，确保上下文可追溯、下一步前置条件清晰。

---

### WP-WIKI-01-S01（PASSED）

- **时间**：2026-12-07
- **结论**：落盘实施计划与进度/交接账本，新增 `ADR-0005`（LF SHA-256 `0ac4a451bf8d8b7a9195d4e95dbfbf61ac97485e0fc806204c50b3fb6700e6b5`）并在 `docs/docs-manifest.yaml` 并列注册 `Antigravity` AI 审校授权，不动既有 Codex / WorkBuddy AI 历史记录。
- **改动文件清单**：
  - 新增 `docs/plans/erp-wiki-enhancement/{plan.md, progress.md, handoff.md}`
  - 新增 `docs/adr/0005-authorized-antigravity-translation-review.md`
  - 修改 `docs/docs-manifest.yaml`
- **验证结果**：
  - Docker CLI `authorized-ai-review.test.js` + `translation-review.test.js` -> **2/2 PASS**。
- **遗留问题**：无。
- **下一步前置条件**：进入 `WP-WIKI-01-S02`，升级 `prepare-site.mjs`、四语 locale JSON、`prepare-site.test.mjs` 与 `browser-check.mjs` 支持 17 组章节。

---

### WP-WIKI-01-S02（PASSED）

- **时间**：2026-12-07
- **结论**：完成 VitePress 站点骨架升级，在 `prepare-site.mjs`、`docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json`、`prepare-site.test.mjs` 与 `browser-check.mjs` 中纳入 `WIKI-14` / `WIKI-15` / `WIKI-16`（共 17 组阅读顺序）。
- **改动文件清单**：
  - 修改 `docs/scripts/prepare-site.mjs`
  - 修改 `docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json`
  - 修改 `docs/scripts/prepare-site.test.mjs`
  - 修改 `docs/scripts/browser-check.mjs`
- **验证结果**：
  - Docker `documentation` `npm test` -> `prepare-site.test.mjs` **13/13 PASS**，`publish-upstream` **3/3 PASS**，`usage-articles` **3/3 PASS**（总 22/23 PASS；发现 1 项既有历史漂移：`docs/wiki/workflow-assignment.en.md` 摘录漂移于 `ProcessInstanceServiceImpl.java`，已记入 `WP-WIKI-06-S03` 统一修复）。
- **遗留问题**：既有 `workflow-assignment` 源码摘录漂移将在 `WP-WIKI-06-S03` 统一修复。
- **下一步前置条件**：进入 `WP-WIKI-01-S03`，升级 7 份顶层 ERP 模块工程事实文档并刷新 6 预设衍生文档。

---

### WP-WIKI-01-S03 & WP-WIKI-01 总体验收（PASSED）

- **时间**：2026-12-07
- **结论**：将 5 份 CLI 占位 ERP 文档（`master`/`inventory`/`finance`/`sales`/`manufacturing`）升级为真实工程事实文档并新增 `docs/project.md` 与 `docs/hr.md`；执行 `npm run docs:preset` 重新生成 6 预设依赖矩阵与四语 README 预设段，更新 `docs/preset-quick-selection.md` 与 `scaffold/catalog/modules.yaml`。
- **改动文件清单**：
  - 重写 `docs/{master,inventory,finance,sales,manufacturing}.md`
  - 新增 `docs/{project,hr}.md`
  - 更新 `docs/preset-quick-selection.md`、`docs/preset-dependency-matrix*.md`、`README*.md`、`scaffold/catalog/modules.yaml`
- **验证结果**：
  - Docker CLI `catalog.test.js` + `presets.test.js` -> **15/15 PASS**；
  - `docs:links:check` -> PASS；`docs:sensitive:check` -> PASS。
- **遗留问题**：无。
- **下一步前置条件**：进入 `WP-WIKI-02`，基于运行中的 `omni-stack` 实跑真实业务数据闭环剧本并采集四语分步截图。

---

### WP-WIKI-02 & WP-WIKI-03（PASSED）

- **时间**：2026-12-07
- **结论**：通过受控夹具 `E2eTokenFixture` 签发测试令牌，实跑 `scripts/fixtures/erp-wiki-story-seed.mjs` 跑通全部 7 个 ERP 业务域真实数据，发现并按 D8 最小修复了 1 项真实前后端数组契约 Bug（`WarehouseController`/`AccountController` 返回 `List` 而前端误按 `PageResult.records` 解析），通过 315/315 单测并单版本原地替换 `omni-frontend:latest`（`sha256:6954f39bc64e...`）。随后在 Docker Playwright (`mcr.microsoft.com/playwright:v1.49.0-jammy`) 完成全部 **50 场景 × 4 语言 = 200 张 `1440×900` 真实截图**采集、视觉抽检、入库 `docs/images/`、生成 `docs/reference/evidence/erp-wiki-part{1,2}.json` 并登记 `screenshot-manifest.yaml`。
- **改动文件清单**：
  - 最小 Bug 修复：`omni-frontend/src/api/{inventory,finance}.ts`、`omni-frontend/src/views/inventory/warehouse/index.vue`、`omni-frontend/src/views/finance/account/index.vue`
  - 新增脚本：`scripts/fixtures/{erp-wiki-story-seed,erp-wiki-capture-lib,capture-workspace-mdm-tutorial,capture-sales-inventory-mfg-tutorial,capture-finance-project-hr-tutorial,register-erp-wiki-screenshots}.mjs`
  - 入库资产：`docs/images/{zh-CN,en-US,ja-JP,ko-KR}/`（更新 12 张旧工作台图 + 新增 188 张 ERP/MDM 图）、`docs/reference/evidence/erp-wiki-part{1,2}.json`、`omni-frontend/e2e-docs/screenshot-manifest.yaml`
- **验证结果**：
  - `erp-wiki-story-seed.mjs` -> `STORY_SEED_OK`（7 域全有真实业务数据：3 仓库含 `WH-WIKI-01` 及 2 库位、41 会计科目、1 汇率、1 税务配置、5 SKU、6 销售订单、5 生产工单、65 财务凭证、2 项目、4 员工）；
  - `docs:screenshots:check` -> `文档质量检查通过：scope=screenshots`。
- **遗留问题**：无。
- **下一步前置条件**：进入 `WP-WIKI-04`，严格遵循可读性 6 条标准与 `usage-articles.test.mjs` 无代码红线，翻新 `usage-platform.md` / `usage-procurement.md` / `usage-asset.md`，并新增 7 篇 ERP 图文使用教程。

---

### WP-WIKI-04（PASSED）

- **时间**：2026-12-07
- **结论**：完成 `WIKI-03` 全功能图文使用教程升级——新增 7 篇 ERP 教程（`usage-master`、`usage-sales`、`usage-inventory`、`usage-manufacturing`、`usage-finance`、`usage-project`、`usage-hr`）并翻新 3 篇既有教程（`usage-platform`、`usage-procurement`、`usage-asset`），全部嵌入本轮真实截图、Mermaid 流程图、VitePress Callout 呼吸块与双向传送门，且文末折叠验证边界。
- **改动文件清单**：
  - 新增 `docs/wiki/{usage-master,usage-sales,usage-inventory,usage-manufacturing,usage-finance,usage-project,usage-hr}.md`
  - 更新 `docs/wiki/{usage-platform,usage-procurement,usage-asset}.md`
- **验证结果**：
  - `node --test scripts/usage-articles.test.mjs` -> **3/3 PASS**（零非 Mermaid 代码块、零 `/blob/` 源码链接）。
- **遗留问题**：无。
- **下一步前置条件**：进入 `WP-WIKI-05`，编写 `WIKI-14` / `WIKI-15` / `WIKI-16` 三大深入浅出的技术原理专栏、`preset-erp-full.md` 与更新 `docs/wiki/index.md`。


---

### WP-WIKI-05（PASSED）

- **时间**：2026-12-07
- **结论**：完成全部 11 篇深入浅出技术原理专栏（`WIKI-14` 4 篇、`WIKI-15` 4 篇、`WIKI-16` 3 篇）、新增 `preset-erp-full.md` 并同步更新 `presets-overview.md`、`preset-full.md`、`preset-supply-chain.md` 与 `docs/wiki/index.md`（17 组导航表、6 预设口径、修正 `origin`=GitHub / `gitee`=Gitee）。
- **改动文件清单**：
  - 新增 `WIKI-14`：`docs/wiki/{erp-architecture-panorama,erp-inventory-valuation,erp-auto-posting-closing,erp-mfg-project-hr-integration}.md`
  - 新增 `WIKI-15`：`docs/wiki/{mdm-why-hub-and-spoke,mdm-authority-boundaries,mdm-event-sync-inbox,mdm-fallback-and-guardrails}.md`
  - 新增 `WIKI-16`：`docs/wiki/{workspace-ia-evolution,workspace-navigation-and-perf,workspace-signal-governance-telemetry}.md`
  - 新增/更新 `WIKI-04` 与首页：`docs/wiki/{preset-erp-full,presets-overview,preset-full,preset-supply-chain,index}.md`
- **验证结果**：
  - `documentation` `source-excerpts.test.mjs` -> 全部新增 `WIKI-14..16` 源码摘录 100% 匹配现行源码（仅剩既有 `workflow-assignment.en.md` 历史漂移待 `WP-WIKI-06-S03` 修复）；
  - `cli` `docs:links:check` -> `文档质量检查通过：scope=links`。
- **遗留问题**：无。
- **下一步前置条件**：进入 `WP-WIKI-06`，通读并优化既有核心 Wiki（`WIKI-02/08/11/12/13/05/06/07/10` 及 `usage-crm`/`usage-srm`），并修复 `workflow-assignment` 源码摘录漂移。


---

### WP-WIKI-06（PASSED）

- **时间**：2026-12-07
- **结论**：完成既有核心 Wiki 可读性系统优化：为 `WIKI-02`（Harness）、`WIKI-11`（统一日志）、`WIKI-12`（统一 MQ）、`WIKI-13`（XXL-JOB）、`usage-crm`、`usage-srm` 补充 Mermaid 架构/流程图与 ERP 衔接提示；同步修复既有 `docs/wiki/workflow-assignment.{md,en.md,jp.md,kr.md}` 中 `ProcessInstanceServiceImpl.java` 源码摘录漂移。
- **改动文件清单**：
  - 修改 `docs/wiki/{harness-what-and-why,harness-secondary-development,logging-principles,mq-principles,distributed-jobs-principles,usage-crm,usage-srm}.md`
  - 修复 `docs/wiki/workflow-assignment.{md,en.md,jp.md,kr.md}`
  - 修正 `docs/wiki/workspace-signal-governance-telemetry.md` 摘录标记为 `<!-- omni:source path="..." -->` + `typescript`
- **验证结果**：
  - Docker `documentation` `npm test` -> **23/23 PASS**；
  - `docs:links:check` -> PASS；`docs:sensitive:check` -> PASS。
- **遗留问题**：无。
- **下一步前置条件**：进入 `WP-WIKI-07`，在 `docs/docs-manifest.yaml` 登记全部新增文档，完成全量四语同步（`.en.md` / `.jp.md` / `.kr.md`）、按 `ADR-0005` 逐篇 5 维审校并使全部 CLI 质量门归零。


---

### WP-WIKI-07（PASSED）

- **时间**：2026-12-07
- **结论**：完成全量四语同步（123 份新增/更新 `.en.md` / `.jp.md` / `.kr.md` 译文 + `source-map.{en,jp,kr}.md`），在 `docs/docs-manifest.yaml` 登记 22 篇新增文档（总量 148 篇事实源、435 篇译文），按 `ADR-0005` 为 47 篇新增/改动文档完成逐篇 5 维审校并生成 `docs/reference/reviews/*-2026-12-07.json`（保留所有历史 Codex / WorkBuddy AI 签核记录），重新生成 `docs/i18n-review-queue.md`（待复核 0 篇）。
- **验证结果**：
  - `npm run test:quality-gates` -> **ALL PASS**（`links`、`i18n`、`screenshots`、`sensitive`、`readme`、`docs-review-queue` 全绿，待复核 `0` / 已完成 `435`）；
  - `npm run docs:i18n:content:check` -> **PASS**；
  - `documentation` `npm test` -> **23/23 PASS**。
- **遗留问题**：无。
- **下一步前置条件**：进入 `WP-WIKI-08`（L3 总验收），执行 VitePress 站点构建、独立站 Playwright 四语全站爬虫验证、单版本原地替换 `omni-frontend:latest` 并完成 Docker 单版本卫生终检。


---

### WP-WIKI-08 & L3 全局总验收（PASSED）

- **时间**：2026-12-07
- **结论**：完成 VitePress 448 页四语站点构建、单版本原位重建并替换 `omni-frontend:latest`（嵌入 `/wiki/`），在 Docker Playwright (`mcr.microsoft.com/playwright:v1.49.0-jammy`) 对实机 `http://omni-frontend:3000/wiki/` 执行官方全站爬虫 `docs/scripts/browser-check.mjs`（并将页面防失控上限从 400 调整为 600 以匹配扩展后的 448 页规模），全部验收一次性通过。
- **验证结果**：
  - `documentation` `npm run build` -> `Prepared 448 canonical pages and 4 language homes`，0 死链；
  - `omni-frontend:latest` 原位构建与容器替换完成，旧镜像已回收，保持严格单版本运行态；
  - 官方 Playwright 全站爬虫 `browser-check.mjs` -> **PASS**：
    - `448` 可达页面全 HTTP 200、0 JS 报错、0 横向溢出、0 未渲染 Mermaid 源码；
    - `876` 张图片全部 `complete && naturalWidth > 0`；
    - `11180` 个站内锚点全部有效；
    - `140` 个已移除历史页面全部返回真实 `404`；
    - `zh-CN` / `en-US` / `ja-JP` / `ko-KR` 四语 17 组侧边栏、17 行首页表、本地搜索与 `390×844` 移动端布局全部通过。
- **最终状态**：`ERP-WIKI-2026` 全部 8 个 WP、30 个 Step 与 L1/L2/L3 三层验收均已 **PASSED**，待用户确认后决定提交与推送时机。
