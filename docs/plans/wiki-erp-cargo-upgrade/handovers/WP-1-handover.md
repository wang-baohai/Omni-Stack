# WP-1 交接单：航空货运真实数据铺设与四语全量截图采集

- **完成时间**：2026-12-25 10:08:05
- **对应基线快照**：航空货运 28 场景 × 4 语 = 112 张 PNG 已入库并完成清单登记
- **交接去向**：移交至 **WP-2（航空货运中文 Wiki 重构：`WIKI-03` 5 篇 + `WIKI-17` 5 篇）**

## 1. Exit Gate 验收核对（全绿方可交接）
- [x] 本 WP 所有 Step（1.1 / 1.2 / 1.3 / 1.4 / 1.5）在 `ledger.md` 标记 `DONE`
- [x] 核心验收命令执行通过：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "npm --prefix /workspace/tools/omni-cli run docs:screenshots:check"` → `文档质量检查通过：scope=screenshots`
- [x] `screenshot-matrix.csv` 中全部 28 个航空货运场景 × 4 语 SHA-256 已自动回填并标记 `DONE`

## 2. 产出物清单与权威契约
- **采图与注册脚本**：
  - `scripts/fixtures/capture-cargo-capacity-pricing.mjs`（8 场景 × 4 语 = 32 张）
  - `scripts/fixtures/capture-cargo-booking-approve.mjs`（9 场景 × 4 语 = 36 张）
  - `scripts/fixtures/capture-cargo-ops-portal.mjs`（11 场景 × 4 语 = 44 张）
  - `scripts/fixtures/register-cargo-wiki-screenshots.mjs`
- **正式截图资产**：112 张 `1440×900` PNG，存放于 `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/`（同语种零同字节重复）
- **脱敏溯源回执与清单**：
  - `docs/reference/evidence/cargo-wiki-2026.json`
  - `omni-frontend/e2e-docs/screenshot-manifest.yaml`（+112 条）
  - `omni-frontend/e2e-docs/screenshot-coverage.yaml`（新增 `cargo-tutorial` 覆盖定义）

## 3. 28 场景图片清单（供 WP-2 与 WP-5 精确引用）
- **导览与运力运价（8 张）**：`cargo-workspace-catalog.png`、`flight-overview.png`、`flight-airport-route.png`、`flight-schedule.png`、`pricing-overview.png`、`pricing-tariff.png`、`pricing-agreement-quota.png`、`pricing-awb-stock.png`
- **订舱建单、批复与分票（9 张）**：`booking-overview.png`、`booking-space-preset.png`、`booking-reservation-list.png`、`booking-reservation-create.png`、`booking-validation-blocked.png`、`booking-approve-board.png`、`booking-approve-blnuld-block.png`、`booking-approve-transfer.png`、`booking-allocate-120.png`
- **改单、CBA、拉货、ULD 与门户规则（11 张）**：`booking-change-list.png`、`booking-change-review.png`、`booking-cba-publish.png`、`booking-cba-fbl4.png`、`booking-pull-goods.png`、`booking-pull-goods-revenue.png`、`booking-uld-transfer.png`、`booking-approve-rules.png`、`cargo-agent-portal-home.png`、`cargo-agent-portal-booking.png`、`cargo-agent-portal-notify.png`

## 4. 下游 WP-2 接手必读与约束
- `WIKI-03` 5 篇教程（`usage-cargo*.md`）均为 `article_kind: usage`，严禁出现非 `mermaid` 代码围栏、`<!-- omni:source -->` 与 GitHub `/blob/` 链接。
- 菜单与界面命名严格对齐真实 UI：`运力与航班`（运力概览 / 航班动态与排班 / 机场与航线配置）、`产品与运价`（运价概览 / 产品与阶梯运价 / 协议考核量 / 112票证与成本）、`舱位与订舱`（订舱概览 / 订舱申请与管理 / 批舱作业台 / 无转有分配 / 订舱变更审批 / 舱位预设与重建 / 规则与开关配置 / CBA装机计划 / 拉货库存与补运 / 板箱调拨订舱）、`/agent-portal`（航空货运代理人门户：我的订舱 / 站内通知 / 运价试算）。
- 6 项 `bkg_config_flag` 业务开关描述以 `scripts/sql/seed/booking.sql` 真实口径为准（默认全部关闭 `0`）。

## 5. 遗留风险 / 延后事项
- `cargo-agent-portal-home.png` 中代理门户列表显示为当前账号视图，站内通知（12 条实测通知）与运价试算（`26.0000 / 3900.0000`）已全量实景呈现，文档中应客观对应真实界面内容。

## 6. 回滚边界
- 删除 `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/{cargo,flight,pricing,booking}-*.png`、`docs/reference/evidence/cargo-wiki-2026.json`、新增 4 个脚本，并还原 `screenshot-manifest.yaml` 与 `screenshot-coverage.yaml`。
