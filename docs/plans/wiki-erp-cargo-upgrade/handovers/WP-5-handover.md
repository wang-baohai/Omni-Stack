# WP-5 交接单：四语翻译同步、授权 AI 审校与清单刷新

## 1. 本 WP 达成摘要

- **状态**：`DONE`（2026-12-25 10:30:00 → 2026-12-25 11:08:00）
- **核心产出**：
  1. **99 份三语译文全量同步**（`en-US` / `ja-JP` / `ko-KR`）：
     - 航空货运（33 份）：`WIKI-03` 5 篇（`usage-cargo*`）+ `WIKI-17` 5 篇（`cargo-*`）+ `docs/cargo-booking.{en,jp,kr}.md` §6 关联链接。
     - ERP 架构专题（24 份）：`WIKI-14` 8 篇（`erp-architecture-panorama`、`erp-sales-o2c-credit`、`erp-inventory-valuation`、`erp-manufacturing-mrp-wip`、`erp-auto-posting-closing`、`erp-finance-apar-treasury`、`erp-project-profitability`、`erp-hr-privacy-payroll`）。
     - ERP 教程、MDM 与入口（42 份）：`WIKI-15` 4 篇（`mdm-*`，保留全部 `<!-- omni:source -->` 摘录原文）+ `WIKI-03` ERP 6 篇（`usage-{sales,inventory,manufacturing,finance,project,hr}`）+ `docs/wiki/index.{en,jp,kr}.md` + `docs/{manufacturing,project,hr}.{en,jp,kr}.md` §4。
  2. **四语站点文案清理**：从 `docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json` 移除了已退役的 `erp-mfg-project-hr-integration` 键。
  3. **授权 AI 审校证据与清单刷新**：依据 `docs/adr/0005-authorized-antigravity-translation-review.md` 生成 34 份审校证据 `docs/reference/reviews/<id>-2026-12-25.json`（含 `wiki-site-interface-copy`）；更新 `docs/docs-manifest.yaml`（+14 篇新文档、-1 篇退役文档、调整 `WIKI-14` 顺序 `1..8`、刷新 34 项摘要与 `synchronized` 状态、登记 `docs/plans/wiki-erp-cargo-upgrade/` 至 `source_only`）；重新生成 `docs/i18n-review-queue.md`。

## 2. 关键资产清单

| 类别 | 路径 / 范围 | 数量 |
|---|---|---:|
| 新增/同步三语译文 | `docs/wiki/*.{en,jp,kr}.md` + `docs/{cargo-booking,manufacturing,project,hr}.{en,jp,kr}.md` | 99 |
| 站点四语 UI 文案 | `docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json` | 4 |
| 授权 AI 审校证据 | `docs/reference/reviews/*-2026-12-25.json` | 34 |
| 文档清单与复核队列 | `docs/docs-manifest.yaml`、`docs/i18n-review-queue.md` | 2 |

## 3. 验收证据

- **本地四语一致性审计**（`node /scratch/wp5-audit-and-signoff.mjs --apply`）：
  - `AUDIT_PASSED docs=34 files=136 imageRefs=564`（0 BOM、0 `../images/zh-CN/` 泄漏、0 断链、0 `usage-articles` 违规、0 退役文档残留引用）
  - `APPLY_OK manifest_docs=154 review_evidence_written=34`
- **Docker 文档测试与门禁校验**：
  - `npm --prefix /workspace/docs test` → **29/29 PASS**（含 `source-excerpts.test.mjs` 与 `usage-articles.test.mjs` 四语全检）
  - `node /workspace/tools/omni-cli/scripts/docs-review-queue.mjs --check` → **复核队列校验通过：事实源 154 篇（Chinese-only 11），译文行 429 篇，待复核 0，已完成 429**
  - `docs-quality.mjs --scope=inventory` → **PASS**
  - `docs-quality.mjs --scope=links` → **PASS**
  - `docs-quality.mjs --scope=i18n` → **PASS**

## 4. 遗留风险与已知约束

- 需在 WP-6 执行全量门禁（含 `docs:preset:check`、`docs:quality` 全范围、`test:quality-gates`）、VitePress 生产构建（`npm --prefix /workspace/docs run build`）及四语无头浏览器渲染巡检。
- 需核验旧退役文档历史审校记录 `docs/reference/reviews/erp-mfg-project-hr-integration-2026-12-22.json` 是否影响任何门禁（`docs-quality` 不要求删除历史审校记录，保留供审计追溯；若门禁提示孤立文件再清理）。

## 5. 下一 WP 入口检查项（WP-6 Entry Gate）

- [x] `docs/docs-manifest.yaml` 全部 154 篇文档摘要与 429 条译文状态均为 `synchronized`
- [x] `docs/i18n-review-queue.md` 待复核为 `0`
- [x] `docs/scripts/*.test.mjs` 29/29 通过
- [x] `docs-quality` `inventory` / `links` / `i18n` 全部通过

## 6. 交接指令

下一阶段立即执行 **WP-6**：
1. Step 6.1：在 `compose.tools.yaml` `documentation` 容器中运行全套质量门禁与 VitePress 生产构建；
2. Step 6.2：使用 Playwright 容器对 `docs/.vitepress/dist` 四语构建产物执行浏览器渲染巡检（新旧 ERP/航空货运专题、Mermaid、图片 `naturalWidth > 0`、零 console/pageerror、零未同步横幅）；
3. Step 6.3–6.4：刷新 `doc-sync-matrix.csv`、关闭总账并生成 `WP-6-final-acceptance.md`，检查 `git status` 洁净度后向用户交付。
