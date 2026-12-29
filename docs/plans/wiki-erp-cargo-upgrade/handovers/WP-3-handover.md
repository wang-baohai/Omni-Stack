# WP-3 交接单：ERP 操作态与异常态四语补图采集

- **完成时间**：2026-12-25 10:23:44
- **对应基线快照**：ERP 22 个交互/异常场景 × 4 语 = 88 张 PNG 已入库并完成清单登记（连同既有 ERP 50 场景 + WP-1 航空货运 28 场景，新增总量 200 张 PNG）
- **交接去向**：移交至 **WP-4（ERP 中文 Wiki 重构：`WIKI-14` 8 篇 + `WIKI-15` 补图 + `WIKI-03` 6 篇）**

## 1. Exit Gate 验收核对（全绿方可交接）
- [x] 本 WP 所有 Step（3.1 / 3.2 / 3.3 / 3.4）在 `ledger.md` 标记 `DONE`
- [x] 核心验收命令执行通过：`npm --prefix /workspace/tools/omni-cli run docs:screenshots:check` → `文档质量检查通过：scope=screenshots`
- [x] `screenshot-matrix.csv` 中全部 50 个规划场景（WP-1 28 + WP-3 22）× 4 语 SHA-256 均已回填并标记 `DONE`

## 2. 产出物清单与权威契约
- **采图与注册脚本**：
  - `scripts/fixtures/capture-erp-o2c-inv-mfg-ops.mjs`（12 场景 × 4 语 = 48 张）
  - `scripts/fixtures/capture-erp-fin-prj-hr-ops.mjs`（10 场景 × 4 语 = 40 张）
  - `scripts/fixtures/register-erp-deep-screenshots.mjs`
- **正式截图资产**：88 张 `1440×900` PNG，存放于 `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/`（同语种零同字节重复）
- **脱敏溯源回执与清单**：`docs/reference/evidence/erp-wiki-deep-2026.json`、`omni-frontend/e2e-docs/screenshot-manifest.yaml`（+88 条）

## 3. 22 场景新增图片清单（供 WP-4 与 WP-5 精确引用）
- **销售（5 张）**：`sales-quote-create-dialog.png`、`sales-quote-409-mapping-guide.png`、`sales-order-detail-drawer.png`、`sales-order-fulfill-dialog.png`、`sales-order-return-dialog.png`
- **库存（3 张）**：`inventory-warehouse-create-dialog.png`、`inventory-stocktake-dialog.png`、`inventory-stocktake-result.png`
- **制造（4 张）**：`manufacturing-mrp-unmapped-warning.png`、`manufacturing-wo-issue-dialog.png`、`manufacturing-wo-report-minutes-dialog.png`、`manufacturing-wo-trace-dialog.png`
- **财务（4 张）**：`finance-invoice-match-rematch-dialog.png`、`finance-credit-temp-limit-dialog.png`、`finance-ar-receipt-cancel-dialog.png`、`finance-voucher-reverse-guard.png`
- **项目（3 张）**：`project-task-create-dialog.png`、`project-timesheet-confirm-dialog.png`、`project-profit-voucher-drilldown.png`
- **人力（3 张）**：`hr-employee-create-dialog.png`、`hr-leave-apply-dialog.png`、`hr-payroll-three-stage-handoff.png`

## 4. 下游 WP-4 接手必读与约束
- `WIKI-14` 必须严格拆分为 **8 篇**（order 1–8），并彻底退役旧聚合文 `erp-mfg-project-hr-integration.md` 且替换所有引用（含 `docs/manufacturing.md`、`docs/project.md`、`docs/hr.md` 及 4 篇使用教程）。
- `WIKI-15` 4 篇 MDM 补图时**严禁修改**既有 `<!-- omni:source path="..." -->` 源码摘录块，以免破坏 `source-excerpts.test.mjs`。
- `WIKI-03` 6 篇 ERP 使用教程必须保持 `article_kind: usage` 零非 mermaid 代码围栏边界。

## 5. 遗留风险 / 延后事项
- `sales-quote-409-mapping-guide.png` 中前端拦截器将后端 409 归类为通用冲突错误条（附 W3C traceId），在文档中应客观说明服务端返回 `409 MASTER_MAPPING_MISSING` 码值、前端提示冲突并配合来源映射页补建恢复的真实交互行为。

## 6. 回滚边界
- 删除 22 场景 × 4 语 = 88 张新增 PNG、`docs/reference/evidence/erp-wiki-deep-2026.json`、新增 3 个脚本，并还原 `screenshot-manifest.yaml`。
