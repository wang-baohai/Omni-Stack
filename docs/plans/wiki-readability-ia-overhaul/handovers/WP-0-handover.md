# WP-0 交接单：台账初始化、样式统一与导航架构改造

## 1. 本 WP 达成摘要

- **状态**：`DONE`（2026-12-25 13:40:00 → 2026-12-25 13:44:00）
- **核心产出**：
  1. **持久化治理体系**：创建 `docs/plans/wiki-readability-ia-overhaul/` 并初始化 `ledger.md`、`style-audit-matrix.csv`（全站 153 篇中文基线数据）与 `doc-sync-matrix.csv`，登记至 `docs/docs-manifest.yaml` 的 `source_only`。
  2. **全局排版视觉统一**：升级 `docs/.vitepress/theme/custom.css`，彻底取消正文行内 `code` 的异色蓝底胶囊与异字体，正文段落/列表/单元格/引用块中的 `strong`/`b` 统一 `font-weight: 400`，仅保留标题层级与表头结构。
  3. **导航结构重构**：
     - 取消顶层独立章节 `ERP 跨模块业财闭环（WIKI-14）`，在 `docs/docs-manifest.yaml` 与 `docs/scripts/prepare-site.mjs` 中将原 8 篇 `erp-*` 文档迁入 `WIKI-03 全功能图文使用教程`（`article_kind: usage`、`wiki_order: 18..25`），按业务域穿插编排在 `erpCore` 与 `projectHr` 二级子菜单中；
     - 为 `WIKI-17 航空货运订舱架构与引擎` 新增 3 个四语二级子菜单（`foundationPricing`、`approvalFulfillment`、`ecosystemGovernance`）。
  4. **单测兼容演进**：更新 `prepare-site.test.mjs` 与 `architecture-facts.test.mjs`，支持去加粗、去表格反引号与 `WIKI-17` 多子菜单。

## 2. 关键资产清单

| 文件 | 变更说明 |
|---|---|
| `docs/.vitepress/theme/custom.css` | 正文同色同字体不加粗、去行内 `code` 胶囊、统一图片边框 |
| `docs/scripts/prepare-site.mjs` | `USAGE_SUBGROUPS` 融入 8 篇 ERP；新增 `CARGO_ARCH_SUBGROUPS`（3 子菜单） |
| `docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json` | 新增 `subgroups.cargoArch`；去除 8 篇 `erp-*` 标题数字前缀 |
| `docs/docs-manifest.yaml` | 8 篇 `erp-*` 迁入 `WIKI-03` 并标 `article_kind: usage`；登记新计划目录至 `source_only` |
| `docs/scripts/prepare-site.test.mjs` / `architecture-facts.test.mjs` | 同步导航与文本匹配断言 |
| `docs/plans/wiki-readability-ia-overhaul/*` | 初始化总账与全站 153 篇风格/同步矩阵 |

## 3. 验收证据

- `node /scratch/wp0-v2-init.mjs` → `WP0_INIT_OK folded_erp=8 style_rows=153`
- `npm --prefix /workspace/docs test` → **29/29 PASS**（含 `usage-articles.test.mjs` 验证 `WIKI-03` 全部 25 篇四语零代码块违规）

## 4. 遗留风险与已知约束

- 四语 `docs/.vitepress/locales/*.json` 已修改，`wiki-site-interface-copy` 审校证据与摘要将在 WP-6 与全站译文统一刷新。
- `omni-frontend` 容器尚未重建，待 WP-7 全量构建后统一重建上线。

## 5. 下一 WP 入口检查项（WP-1 Entry Gate）

- [x] `style-audit-matrix.csv` 全站 153 篇基线已落盘
- [x] `custom.css` 与 `prepare-site.mjs` 通过全部 29 项文档单测
- [x] `docs-manifest.yaml` 已完成 `WIKI-14 → WIKI-03` 合流

## 6. 交接指令

下一阶段立即执行 **WP-1**：
1. 盘点 `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/` 既有 367 组四语截图清单并生成 `evidence-gap-matrix.csv`；
2. 刷新短期测试令牌，在 Docker Playwright 补采航空货运增量交互细节（四语）与平台核心缺失 UI 场景（工作台 IA、认证/OAuth2/设备码、多租户与数据范围、工作流 BPMN 候选人面板、MQ 死信/日志脱敏等，四语）；
3. 在容器内采集真实终端输出与源码核心片段，渲染为统一清雅阅读风格的高清 PNG 证据图；
4. 统一登记至 `screenshot-manifest.yaml` 并跑通 `docs:screenshots:check`。
