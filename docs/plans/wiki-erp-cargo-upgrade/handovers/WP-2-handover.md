# WP-2 交接单：航空货运中文 Wiki 重构（`WIKI-03` 5 篇 + `WIKI-17` 5 篇）

- **完成时间**：2026-12-25 10:12:00
- **对应基线快照**：航空货运 10 篇中文 Wiki 正文全部落盘并通过边界校验
- **交接去向**：移交至 **WP-3（ERP 操作态与异常态四语补图采集）**，同时全部 10 篇中文源已就绪待 **WP-5** 四语翻译与签核

## 1. Exit Gate 验收核对（全绿方可交接）
- [x] 本 WP 所有 Step（2.1 / 2.2 / 2.3 / 2.4）在 `ledger.md` 标记 `DONE`
- [x] 核心验收命令执行通过：`node /scratch/check-wp2.mjs` → `WP2_CHECK_OK docs=10 imageRefs=43`（零断链、零 BOM、5 篇 usage 零非 mermaid 代码围栏）
- [x] `doc-sync-matrix.csv` 中 10 篇航空货运中文源 `zh_sha256` 已全部回填并标记 `ZH_DONE`

## 2. 产出物清单与权威契约
- **`WIKI-03` 航空货运图文教程（5 篇，`article_kind: usage`）**：
  - `docs/wiki/usage-cargo.md`（order 13：总览与七阶段全景导航）
  - `docs/wiki/usage-cargo-capacity-pricing.md`（order 14：航班运力与运价配额准备）
  - `docs/wiki/usage-cargo-booking-approve.md`（order 15：订舱建单、5 面板批复与 120% 配舱分票）
  - `docs/wiki/usage-cargo-change-cba-pull.md`（order 16：改单审核、CBA 预配与拉货补班）
  - `docs/wiki/usage-cargo-portal-rules.md`（order 17：代理人门户与审批特征规则）
- **`WIKI-17` 航空货运订舱架构与引擎专题（5 篇）**：
  - `docs/wiki/cargo-architecture-three-services.md`（order 1）
  - `docs/wiki/cargo-validation-and-pricing-engine.md`（order 2）
  - `docs/wiki/cargo-approval-allocation-and-change.md`（order 3）
  - `docs/wiki/cargo-cba-fbl-and-pull-goods.md`（order 4）
  - `docs/wiki/cargo-portal-openapi-and-flags.md`（order 5）
- **关联工程事实更新**：`docs/cargo-booking.md` §6 已补全全部 10 篇分章传送门。

## 3. 固定引用的业务单号与数据口径（供 WP-5 四语翻译原样保留）
- 航段/舱位：`126` 航段、`95` 舱位池、`400` 政策开关、`9` 种子机场、`2` RFS（`PVG→HGH` 3h / `PVG→NKG` 4h）、`4` PVG 联程 MCT、`7` 机型模板（`B77F` `102000.000 kg / 612.000 m³`）
- 运价与配额：`TF-PVG-LAX-N/Q45/Q300/Q1000/BSA`、`AGM-PVG-LAX-2026`（`50000.000 kg` / `5000.000 kg`）、`112-1000000~1099999`
- 主线单据：`RES-873AA5FA-1`（`112-10254462`、`5400.0000 CNY`）、`RES-2451E988-2`（`2(PMC)`、`14250.0000 CNY`）、`SUB-4CFA4851-C`（`550.000 kg` `SS`）、`SUB-A3EC2492-D`（`200.000 kg` `NN`）、`CHG-8CB882C6-5`（`AGREED`）、`CHG-7C1D393D-0`（`APPLYING`）、`CK221 / 2026-12-27 v1`（`112 件 / 1350.000 kg`、`1.32%`）、`PULL-D153572F`（补班 `2026-12-28` `pullGoodsFee=5400.0000 CNY`）、`AGT001 (SH0001)`

## 4. 下游 WP-3 / WP-5 接手必读
- WP-3 立即转入 ERP 操作态与异常态四语补图（~22 场景 × 4 语 = ~88 PNG）；
- WP-5 翻译上述 10 篇文档时必须同步刷新 `docs/cargo-booking.{en,jp,kr}.md` 的 §6 关联文档段，并确保图片目录按语种精准替换（`../images/en-US/`、`../images/ja-JP/`、`../images/ko-KR/`）。

## 5. 遗留风险 / 延后事项
- `docs/wiki/index.md` 将在 WP-4 Step 4.5 与 ERP 新章节一次性更新，避免重复改写四语首页。

## 6. 回滚边界
- 删除 9 篇新增航空货运 `.md` 文件并还原 `docs/wiki/usage-cargo.md` 与 `docs/cargo-booking.md`。
