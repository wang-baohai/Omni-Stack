# WP-1 交接单：全站实证截图缺口盘点、既有图复用与缺口四语/非 UI 补采

## 1. 本 WP 达成摘要

- **状态**：`DONE`（2026-12-25 13:44:00 → 2026-12-25 13:57:00）
- **核心产出**：
  1. **既有四语图库盘点确认**：核实 `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/` 已有 376 组四语对齐真机图（含 `auth`、`platform`、`system`、`workflow` 28 组、`scheduling` 11 组、`monitor` 10 组、`mq` 8 组、航空货运 28 组、ERP 交互 22 组等），可直接挂接至原 0 图的认证/多租户/工作流/工作台 IA/观测/日志/MQ/调度章节。
  2. **航空货运增补实景 UI 采图（4 场景 × 4 语 = 16 张）**：通过 `scripts/fixtures/capture-cargo-extra-ops.mjs` 在 Docker Playwright 实采 `cargo-tariff-calculate-detail.png`、`booking-reservation-detail-drawer.png`（安排补运弹窗）、`booking-pull-goods-dialog.png`（模拟拉货弹窗）、`cargo-agent-portal-detail.png`（代理门户运价试算页签），并目视复核清零错误提示条。
  3. **非 UI 引用材料高清实证截图（12 场景 × 4 语 = 48 张）**：通过 `scripts/fixtures/capture-wiki-reference-evidence.mjs` 读取实时 `docker compose ps`（25 容器）与仓库真实源码/配置（`scaffold/presets/*.yaml`、`omni-backend/pom.xml`、`MyBatisPlusConfig.java`、`omni-common-redis*`、`ReliableMessageRelay.java` + `0001-mq-schema.yaml`、`OperLogAspect.java`、`AuthFilter.java` + `application.yml`、`compose.tools.yaml`、`booking.sql` 6 开关、`MigrationTargetCatalog.java`、`observability/prometheus/alerts.yml` + `alloy/config.alloy`），渲染为统一清雅阅读风格的高清 PNG 证据图。
  4. **统一登记与门禁验真**：通过 `scripts/fixtures/register-wiki-v2-screenshots.mjs` 完成 64 张新图入库、`screenshot-manifest.yaml` 同步、`docs/reference/evidence/wiki-readability-evidence-2026.json` 与 `evidence-gap-matrix.csv` 输出。

## 2. 关键资产清单

| 类别 | 路径 | 数量 |
|---|---|---:|
| 航空货运增补四语真机图 | `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/{cargo-tariff-calculate-detail,booking-reservation-detail-drawer,booking-pull-goods-dialog,cargo-agent-portal-detail}.png` | 16 |
| 非 UI 终端/源码/配置实证图 | `docs/images/{zh-CN,en-US,ja-JP,ko-KR}/evidence-*.png` | 48 |
| 采图与注册脚本 | `scripts/fixtures/{capture-cargo-extra-ops,capture-wiki-reference-evidence,register-wiki-v2-screenshots}.mjs` | 3 |
| 证据清单与缺口台账 | `docs/reference/evidence/wiki-readability-evidence-2026.json`、`docs/plans/wiki-readability-ia-overhaul/evidence-gap-matrix.csv` | 2 |

## 3. 验收证据

- `CAPTURE_OK suite=cargo-extra-ops images=16`（0 `pageerror`、0 裸 i18n 键、目视复核无报错弹窗）
- `EVIDENCE_CARDS_OK total=48`（目视复核排版清晰无截断）
- `REGISTER_V2_OK total=64`（同语种跨场景零同字节重复）
- `npm --prefix /workspace/tools/omni-cli run docs:screenshots:check` → **`文档质量检查通过：scope=screenshots`**

## 4. 遗留风险与已知约束

- `scheduling-ui-cron-origin-proof.png` 仅存在于 `zh-CN`，挂接 `WIKI-13` 时优先选用四语齐全的 `scheduling-ui-*` 与 `scheduling-job-type.png`，避免外语缺图。

## 5. 下一 WP 入口检查项（WP-2 Entry Gate）

- [x] 全站可复用 376 组 + 新增 16 组（64 张）四语截图全部就绪且通过 `docs:screenshots:check`
- [x] `docs/.vitepress/theme/custom.css` 已生效
- [x] `docs/plans/wiki-readability-ia-overhaul/evidence-gap-matrix.csv` 已落盘

## 6. 交接指令

下一阶段立即执行 **WP-2 ~ WP-5**：
1. 先对全站 153 篇中文文档执行受控的去加粗/去冗余反引号基线清洗（保护代码块、`<!-- omni:source -->` 与 `<!-- omni:preset-table -->` 受控区）；
2. WP-2 重写 `README.md`、`docs/wiki/index.md` 及航空货运 10 篇并嵌入新采截图；
3. WP-3、WP-4、WP-5 并行分域深度改写与全量挂接真实截图（ERP+MDM、平台专题 48 篇、预设/底座/Harness/工程事实 69 篇）。
