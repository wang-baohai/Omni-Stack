# WP-0 交接单：基线准备、台账初始化与站点框架前置

- **完成时间**：2026-12-25 09:59:00
- **对应基线快照**：WP-0 站点骨架与采图公共库前置完成（本地工作区，未提交）
- **交接去向**：移交至 **WP-1（航空货运真实数据铺设与四语全量截图采集）**

## 1. Exit Gate 验收核对（全绿方可交接）
- [x] 本 WP 所有 Step（0.1 / 0.2 / 0.3）在 `ledger.md` 标记 `DONE`
- [x] 核心验收命令执行通过：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm documentation sh -c "npm --prefix /workspace/docs test"` → **29 passed / 0 failed**
- [x] 对应明细账（`screenshot-matrix.csv` / `doc-sync-matrix.csv`）已初始化落盘

## 2. 产出物清单与权威契约
- **追踪台账**：`docs/plans/wiki-erp-cargo-upgrade/{ledger.md,screenshot-matrix.csv,doc-sync-matrix.csv}`
- **采图公共库**：`scripts/fixtures/erp-wiki-capture-lib.mjs`（已扩展 `RAW_I18N_KEY_RE` 覆盖 `cargo`、`master`、`sales`、`finance*`、`partnerMdm`、`payrollInputs` 等命名空间）
- **站点框架与测试**：
  - `docs/scripts/prepare-site.mjs`（`WIKI_SECTIONS` 与 `WIKI_DISPLAY_ORDER` 新增 `WIKI-17`；`USAGE_SUBGROUPS.cargoOps` 扩展为 5 篇 ID）
  - `docs/scripts/prepare-site.test.mjs`（验证 `WIKI-17` 合法、非法边界改为 `WIKI-18`、侧边栏索引同步）
  - `docs/.vitepress/locales/{zh-CN,en-US,ja-JP,ko-KR}.json`（四语 `chapters["WIKI-17"]` 与全部新页面 `navTitles`）

## 3. 环境与演示数据快照
- **容器状态**：`omni-stack` 全栈 25 容器全部 `Up & Healthy`（含 `omni-flight:8115`、`omni-pricing:8116`、`omni-booking:8117`、7 大 ERP 服务、`omni-gateway:8102`、`omni-frontend:3000`），网络名 `omni-stack_default`。
- **受控身份令牌**：已由官方 `Wp008TokenFixture` 签发短期令牌至仓库外 scratch 目录，含 `adminToken`（`admin` / `SUPER_ADMIN`）与 `cargoAgentToken`（`cargo_agent_e2e` / `CARGO_AGENT`，绑定 `AGT001` / `SH0001`）。
- **现有航空货运真实业务基线**：
  - 航段 `126`、运价 `8`、舱位池 `95`、订舱单 `5`（`RES-495BB9F4-C`、`RES-873AA5FA-1`、`RES-2451E988-2`、`SUB-4CFA4851-C`、`SUB-A3EC2492-D`）
  - 改单 `2`（`CHG-8CB882C6-5` `AGREED`、`CHG-7C1D393D-0` `APPLYING`）
  - CBA 预配 `1`（`CK221 / 2026-12-27 v1`，`112 件 / 1350.000 kg`，载运率 `1.32%`）
  - 拉货补班 `1`（`PULL-D153572F`，`112-10254462` 从 `2026-12-27` 补至 `2026-12-28`，`5400.0000 CNY`）、ULD `1`、代理通知 `12`

## 4. 下游 WP-1 接手必读与约束
- `booking/approve` 与 `booking/cba` 页面默认查询 `MU 587 / 当日`，采图 `prepare()` 必须切换为 `CK / 221 / 2026-12-27`（拉货收益看板切 `2026-12-28`）后点击查询按钮。
- `agent-portal` 采图必须使用 `tokenKey: 'cargoAgentToken'`、`username: 'cargo_agent_e2e'`、`role: 'cargo_agent'`。
- 只读型 POST 端点需通过 `allowPostPaths` 显式放行（如 `/api/booking/allocate/pre-check`、`/api/booking/cba/1/resend-fbl`、`/api/booking/portal/rates/simulate`），其余写操作继续由公共库拦截以保护演示数据。

## 5. 遗留风险 / 延后事项
- `Wp008TokenFixture` 令牌 TTL 为 1200 秒（20 分钟）；WP-1 与 WP-3 若跨窗口运行需重新签发。

## 6. 回滚边界
- 回滚本 WP 只需还原 `scripts/fixtures/erp-wiki-capture-lib.mjs`、`docs/scripts/prepare-site.{mjs,test.mjs}`、`docs/.vitepress/locales/*.json` 及删除 `docs/plans/wiki-erp-cargo-upgrade/`。
