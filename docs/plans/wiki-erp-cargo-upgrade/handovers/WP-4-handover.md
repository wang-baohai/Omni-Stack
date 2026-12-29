# WP-4 交接单：ERP 中文 Wiki 重构（`WIKI-14` 8 篇 + `WIKI-15` 补图 + `WIKI-03` 6 篇）

- **完成时间**：2026-12-25 10:30:00
- **对应基线快照**：ERP/MDM/首页 19 篇中文文档全部落盘、旧聚合文 `erp-mfg-project-hr-integration.md` 已退役
- **交接去向**：移交至 **WP-5（四语翻译同步、授权 AI 审校与清单刷新）**

## 1. Exit Gate 验收核对（全绿方可交接）
- [x] 本 WP 所有 Step（4.1 / 4.2 / 4.3 / 4.4 / 4.5）在 `ledger.md` 标记 `DONE`
- [x] 核心验收命令执行通过：`node /scratch/check-wp4.mjs` → `WP4_CHECK_OK docs=19 imageRefs=98`（零断链、零 BOM、6 篇 usage 零非 mermaid 代码围栏、零退役文引用）
- [x] `doc-sync-matrix.csv` 中全部 19 篇中文源 `zh_sha256` 已回填并标记 `ZH_DONE`（退役文标记 `ZH_RETIRED`）

## 2. 产出物清单与权威契约
- **`WIKI-14` ERP 跨模块业财闭环（8 篇，order 1–8）**：
  1. `docs/wiki/erp-architecture-panorama.md`（扩写）
  2. `docs/wiki/erp-sales-o2c-credit.md`（新增）
  3. `docs/wiki/erp-inventory-valuation.md`（扩写）
  4. `docs/wiki/erp-manufacturing-mrp-wip.md`（新增）
  5. `docs/wiki/erp-auto-posting-closing.md`（重构聚焦）
  6. `docs/wiki/erp-finance-apar-treasury.md`（新增）
  7. `docs/wiki/erp-project-profitability.md`（新增）
  8. `docs/wiki/erp-hr-privacy-payroll.md`（新增）
  - 退役：`docs/wiki/erp-mfg-project-hr-integration.md`（已删，WP-5 同步清理三语旧文件及 manifest/locales 条目）
- **`WIKI-15` 主数据治理（4 篇补图，保留所有 `<!-- omni:source -->` 原样）**：`mdm-why-hub-and-spoke.md`、`mdm-authority-boundaries.md`、`mdm-event-sync-inbox.md`、`mdm-fallback-and-guardrails.md`
- **`WIKI-03` ERP 教程升级（6 篇补图）**：`usage-sales.md`、`usage-inventory.md`、`usage-manufacturing.md`、`usage-finance.md`、`usage-project.md`、`usage-hr.md`
- **首页与工程事实更新**：`docs/wiki/index.md`、`docs/manufacturing.md`、`docs/project.md`、`docs/hr.md`

## 3. 下游 WP-5 接手必读与约束
- 必须并行完成全部受影响文档（航空货运 10 + `cargo-booking` + ERP/MDM 18 + `index` + `manufacturing/project/hr`）的 `en-US` / `ja-JP` / `ko-KR` 译文；
- 所有外语文档中图片路径**必须**精准对应本语种目录（`../images/en-US/`、`../images/ja-JP/`、`../images/ko-KR/`），严禁混用 `../images/zh-CN/`；
- 所有外语内部链接必须指向同语种文件后缀（`.en.md` / `.jp.md` / `.kr.md`）；
- `mdm-event-sync-inbox.{en,jp,kr}.md` 与 `mdm-fallback-and-guardrails.{en,jp,kr}.md` 中的 `<!-- omni:source -->` 代码块严禁改动任何字符；
- 全部 11 篇 `WIKI-03` 教程三语译文严禁出现非 `mermaid` 代码围栏。

## 4. 遗留风险 / 延后事项
- `docs-manifest.yaml` 新增 14 篇文档（9 航空货运 + 5 ERP）、移除 1 篇退役文档（`erp-mfg-project-hr-integration`），并在 WP-5 Step 5.4 统一生成 `docs/reference/reviews/*.json` 与刷新全量哈希。

## 5. 回滚边界
- 按 `git checkout` 还原修改的既有 `.md` 文件并删除 5 篇新增 `erp-*.md` 文件即可回退至 WP-3 结束态。
