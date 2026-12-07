# 逐 Step 交接与验收证据账本

> 所有 WP 与 Step 必须严格执行「启动前读前序交接 → 完成后局部验收 → 写入本文件」闭环。

---

### [WP-UI-01-S01] 初始化交接账本与本机 Docker 运行基线冻结 — PASSED
- **读取前序基线**：
  - Git 分支：`feat-erp-v1-and-wiki-review`，初始 HEAD：`b7a7d07`，工作区修改项：`0`。
  - Liquibase Auth 最高已应用编号：`0043-finance-opening-cutover-permission.yaml`。
  - Docker `omni-frontend:latest` 镜像 ID：`sha256:81fae15b4fd301a4374fbb5cacc5f8a855cae652d91cbf55e612984dfd398cec`（`omni-stack-omni-frontend-1` 运行中，单版本无冗余镜像）。
- **本次变更清单**：
  - 新增 `docs/plans/erp-ui-ia/README.md`
  - 新增 `docs/plans/erp-ui-ia/execution.md`
  - 新增 `docs/plans/erp-ui-ia/progress.md`
  - 新增 `docs/plans/erp-ui-ia/handoff.md`
- **局部验收证据**：
  - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:parity` -> 退出码 `0`（四语言各 3108 键，0 缺失，0 placeholder 不一致）。
  - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run test:unit` -> 283/288 通过，记录 5 条**存量基线失败**（均为本次重构将触达的 `ApplicationDrawer.vue` 与 `workspace-overview.test.ts` 的历史 CRLF/样式漂移：`application-drawer.test.ts:120`、`workspace-overview.test.ts:76,114,146,207`），纳入 `WP-UI-01-S04` 与 `WP-UI-02-S04` 清零。
- **遗留注意点与接口约定**：
  - Windows 宿主机文件为 CRLF，单测中凡用源码正则匹配跨行内容时需兼容 `\r?\n` 或采用统一 LF 规范。
  - `WP-UI-01` 结束替换镜像时须以 `sha256:81fae15b4fd301a4374fbb5cacc5f8a855cae652d91cbf55e612984dfd398cec` 为待清理旧镜像 ID。
- **下一步入口条件**：进入 `WP-UI-01-S02`，完整阅读 `omni-frontend/src/styles/index.scss`（含 800-861 行尾部）后再改造 L0/L1/L2/L3 令牌与全局组件覆写。

---

### [WP-UI-01-S02] 重构设计令牌系统与全局组件覆写（`styles/index.scss`） — PASSED
- **读取前序基线**：读取 `WP-UI-01-S01` 交接段及 `omni-frontend/src/styles/index.scss` 全部 861 行。
- **本次变更清单**：
  - 修改 `omni-frontend/src/styles/index.scss`：
    - 建立 Omni Enterprise Cloud L0/L1/L2/L3 令牌：`--omni-bg-canvas`、`--omni-bg-base`、`--omni-bg-surface`、`--omni-bg-subtle`、`--omni-bg-tile`、`--omni-border-subtle`、`--omni-accent-blue`（浅 `#1668ff` / 暗 `#4c8dff`）、`--omni-accent-soft`、`--omni-radius-card: 14px`、`--omni-radius-panel: 10px`。
    - 移除旧 `body::before` 赛博霓虹漂移动画，改为静态淡冰蓝/深石板蓝大气画布。
    - 统一 `.sidebar`（实底 + `52px` Logo + 柔和胶囊激活态）、`.header`（`52px` 紧凑实底）、`.el-card`、`.el-table`（保留 D4 固定列防透明修复与窄屏适配）、`.el-button`、`.el-dialog`、`bpmn-js` 暗色适配。
    - 新增 `.omni-page-header`、`.omni-bento-card`、`.omni-bento-group`、`.omni-bento-tile`、`.omni-num` 通用类。
- **局部验收证据**：
  - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npm run build && npm run lint"` -> 退出码 `0`（`vite build` 2.46s，`eslint --max-warnings 0` 0 错误 0 警告）。
- **遗留注意点与接口约定**：
  - 全局 `.header` 高度已由 `64px` 升级为 `52px`，`S03` 中需同步更新 `tests/navigation/responsive-layout.test.ts` 的高度基线断言。
- **下一步入口条件**：进入 `WP-UI-01-S03`，重构 `ConsoleHeader.vue` 三段式居中搜索顶栏与 `layout/index.vue` 业务壳层。

---

### [WP-UI-01-S03] 重构共享顶栏（`ConsoleHeader.vue`）与业务壳层（`layout/index.vue`） — PASSED
- **读取前序基线**：读取 `WP-UI-01-S02` Token 契约表及 `console-header.test.ts`、`responsive-layout.test.ts`。
- **本次变更清单**：
  - 修改 `omni-frontend/src/components/ConsoleHeader.vue`：升级为三段式 `52px` 紧凑企业级顶栏（左：应用抽屉触发器 + `#leading`/`#brand` 插槽；中：`.header-center` 居中宽幅搜索框 `width: min(460px, 100%)` 带搜索图标前缀；右：语言切换 + 主题切换 + 首字头像账户入口），完整保留 `moduleOnly` 权限隔离、焦点归还与窄屏不隐藏核心操作契约。
  - 修改 `omni-frontend/src/layout/index.vue`：移除霓虹 `.logo-accent` 细条，对齐 `52px` 侧栏 Logo 高度，优化面包屑主次文字层级。
  - 修改 `omni-frontend/tests/navigation/responsive-layout.test.ts`：同步 F1 顶栏高度断言为 `52px`。
- **局部验收证据**：
  - `console-header.test.ts` + `menu-search-scope.test.ts` + `responsive-layout.test.ts` + `module-sidebar.test.ts` -> **33/33 通过**。
  - Docker `npm run build`（2.22s）+ `npm run lint`（0 错误 0 警告）通过。
- **遗留注意点与接口约定**：
  - 顶栏采用 `position: sticky; top: 0; z-index: 100`，`WP-UI-02` 的 `WorkspaceSubNav` 须以 `top: 52px; z-index: 90` 吸顶衔接。
- **下一步入口条件**：进入 `WP-UI-01-S04`，升级 `ApplicationDrawer.vue` L2/L3 分组视觉并清零 `application-drawer.test.ts` CRLF 基线失败。

---

### [WP-UI-01-S04] 升级全局应用抽屉（`ApplicationDrawer.vue`）视觉与单测回归 — PASSED
- **读取前序基线**：读取 `WP-UI-01-S03` 交接段与 `tests/navigation/application-drawer.test.ts`。
- **本次变更清单**：
  - 修改 `omni-frontend/src/components/ApplicationDrawer.vue`：将收藏区与各应用分类块升级为 L2 浅冷灰 Bento 分组容器 + L3 白色条目行 + 浅蓝圆角计数胶囊，保留全部安全派生与 `min(420px, 100%)` 尺寸契约。
  - 修改 `omni-frontend/tests/navigation/application-drawer.test.ts`：第 132 行跨行正则兼容 `\r?\n`，清零 Windows CRLF 基线失败。
- **局部验收证据**：
  - 5 个壳层/导航测试文件共 **42/42 通过**；Docker `npm run build`（2.32s）、`npm run lint`（0 警告）、`npm run ui:i18n:parity`（3108 键全绿）全部通过。
- **下一步入口条件**：进入 `WP-UI-01 GATE`，原地重建替换 `omni-frontend:latest` 并清理旧镜像 `81fae15b4fd3`，随后浏览器实测壳层浅/暗双主题。

---

### [WP-UI-01 GATE] WP-UI-01 总体验收与原地替换 — PASSED
- **门禁验证**：
  - Docker `omni-stack-tools`：`build`、`lint`、`ui:i18n:parity`（3108 键全绿）、壳层 42/42 单测全部通过。
  - Docker `omni-stack` 原地替换：`omni-frontend:latest` 更新为 `sha256:eb0580a293dcbb3c18eb20e31c2dd5821fed0a54974f6824b4c22ef4e60b9c91`，`omni-stack-omni-frontend-1` 容器镜像 ID 严格匹配，旧镜像 `81fae15b4fd3` 已清理，单版本无残留。
  - 浏览器公开态/登录页检查：0 Console Error、0 失败请求、Omni Enterprise Cloud 浅/暗双主题令牌生效（注：未登录重定向至 `/login` 含验证码未代解，已登录工作台/后台视觉验收随 `WP-UI-02`/`WP-UI-07` 补齐）。
- **下一步入口条件**：进入 `WP-UI-02`，先读取 `workspace-overview.test.ts`、`workspace-regression.test.ts`、`workspace-stats.test.ts` 与四语 `workspace` 词条，开始工作台 Bento 驾驶舱重构。

---

### [WP-UI-02-S01] 工作台业务域分类纯函数与四语词条 — PASSED
- **读取前序基线**：读取 `WP-UI-01 GATE` 总结、`workspace-overview.test.ts`、`workspace-regression.test.ts`、`workspace-stats.test.ts` 及四语 `workspace` 词条区块。
- **本次变更清单**：
  - 新增 `omni-frontend/src/utils/workspace-domains.ts`（定义 5 大业务域 + `other` 兜底及 `groupWorkspaceModulesByDomain` 纯函数，自动剔除空域）。
  - 新增 `omni-frontend/tests/navigation/workspace-domains.test.ts`（4 条单测）。
  - 修改 `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`：在 `workspace` 下新增 `tabs.*`、`domains.*`、`catalog.*` 共 18 个四语本地化词条（无新增顶层键）。
- **局部验收证据**：
  - `workspace-domains.test.ts` -> **4/4 通过**；`npm run ui:i18n:parity` -> 四语言各 **3126 键**、0 缺失、0 placeholder 不一致。
- **下一步入口条件**：进入 `WP-UI-02-S02` 与 `S03`，落地 `WorkspaceSubNav.vue`、更新 `workspace/layout.vue`，并将 `WorkspaceEntryList.vue` 与 `WorkspaceStatsCard.vue` 升级为 L2/L3 Bento 风格。

---

### [WP-UI-02-S02 & S03] 吸顶二级导航条与 EntryList / StatsCard L2/L3 升级 — PASSED
- **读取前序基线**：读取 `WP-UI-02-S01` 交接段及 `WorkspaceEntryList.vue`、`WorkspaceStatsCard.vue`、`views/workspace/layout.vue`。
- **本次变更清单**：
  - 新增 `omni-frontend/src/components/workspace/WorkspaceSubNav.vue`（46px 吸顶视角切换条，支持 `overview`/`apps`/`approvals`/`jobs`，右侧展示真实授权待办数胶囊）。
  - 修改 `omni-frontend/src/views/workspace/layout.vue`（品牌区采用 Logo + 柔和 `工作台` 胶囊，主画布透出 L0 淡冰蓝/深石板蓝背景）。
  - 修改 `omni-frontend/src/components/workspace/WorkspaceEntryList.vue`（新增 `variant: 'list' | 'recent' | 'bento'` 三种云控制台视觉形态，保留全部原生新标签链接与禁用态契约）。
  - 修改 `omni-frontend/src/components/workspace/WorkspaceStatsCard.vue`（重构为 L1 白卡 + L2 灰底分块 + L3 42px 白色指标行 + `tabular-nums`，保留独立六态机与单卡重试）。
- **下一步入口条件**：进入 `WP-UI-02-S04`，完成 `views/workspace/index.vue` Bento 驾驶舱集成与全量 292 条前端单测验证。

---

### [WP-UI-02-S04] 重构工作台总览驾驶舱（`workspace/index.vue`）与单测更新 — PASSED
- **读取前序基线**：读取 `WP-UI-02-S02 & S03` 交接段、`workspace-overview.test.ts`、`workspace-regression.test.ts`、`workspace-stats.test.ts`。
- **本次变更清单**：
  - 修改 `omni-frontend/src/views/workspace/index.vue`：集成吸顶 `<WorkspaceSubNav>`、68%/32% 非对称 Bento 驾驶舱、最近访问紧凑横排、应用目录三态分段切换器（`按业务域 / 全部模块 / 我的收藏`）+ 业务域计数胶囊条 + 本地筛选 + L2/L3 域分组瓦片、右栏账户/待办/统计/收藏信息轨，以及切入审批/任务视角时的全宽清爽面板。
  - 修改 `omni-frontend/tests/navigation/workspace-overview.test.ts`：同步非对称栅格断言并兼容 Windows CRLF 正则，清零全部存量基线失败。
- **局部验收证据**：
  - `npm run test:unit` -> **292/292 全绿（0 失败）**；`npm run build`（2.34s）、`npm run lint`（0 警告）、`npm run ui:i18n:parity`（3126 键全绿）全部通过。
- **下一步入口条件**：执行 `WP-UI-02 GATE` 原地构建并替换 `omni-frontend:latest`，清理旧镜像 `eb0580a293dc`。

---

### [WP-UI-02 GATE] WP-UI-02 总体验收与原地替换 — PASSED
- **门禁验证**：
  - Docker `omni-stack-tools`：`npm run test:unit` **292/292 全绿**（含 5 条存量基线失败彻底清零）、`npm run build`、`npm run lint`（0 警告）、`npm run ui:i18n:parity`（3126 键全绿）。
  - Docker `omni-stack` 原地替换：`omni-frontend:latest` 更新为 `sha256:69c2a2edb6a58485c3e55960d312ed313ae490728f67b4b96d19a6b506f526f0`，`omni-stack-omni-frontend-1` 镜像 ID 严格匹配，旧镜像 `eb0580a293dc` 已清理，单版本无残留。
- **下一步入口条件**：进入 `WP-UI-03`，编写 `0044-erp-menu-ia-normalization.yaml` 与幂等 SQL、刷新 `manifest.yaml` 并执行 `omni-db-migrator`，随后注册 `menu.ts`/`router/index.ts`/四语词条。

---

### [WP-UI-03 S01~S03 & GATE] ERP 7 大模块菜单树、RBAC 授权与动态路由基座 — PASSED
- **读取前序基线**：读取 `WP-UI-02 GATE` 交接结论、`db.changelog-auth.yaml`（`0043`）、`database/seed/manifest.yaml` 与 `scaffold/catalog/modules.yaml`。
- **本次变更清单**：
  - 新增 `scripts/sql/seed/erp-menu-ia-normalization.sql`（SHA-256：`1fd6c1a13106ebff3519b8590247948de3c2addafae0208f8f68ab8478826ca2`）：幂等新增 3 个财务二级分组 `DIRECTORY`（`finance:gl`/`finance:ap-ar`/`finance:treasury-tax`）与 30 个独立 `MENU` 叶子，按最小权限授予 `SUPER_ADMIN`、HR 分级角色与财务专岗角色。
  - 新增 `database/changelog/auth/0044-erp-menu-ia-normalization.yaml`，纳入 `database/changelog/auth/db.changelog-auth.yaml`。
  - 更新 `database/seed/manifest.yaml` 与 `scaffold/catalog/modules.yaml`（登记 `auth-erp-menu-ia-normalization` 种子与断言，刷新 13 条既有权限目录/角色断言精确行数与 SHA-256）。
  - 更新 `omni-frontend/src/constants/menu.ts`、`omni-frontend/src/router/index.ts`、`omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`（33 个新增目录/菜单映射与图标，并修正原脚手架遗留的中英混杂标题）。
  - 新增 `omni-frontend/tests/navigation/erp-menu-ia.test.ts`。
- **验收证据**：
  - Docker `omni-db-migrator:latest`（单版本镜像 `d6c2dfb54f64`，旧镜像已清理）：36/36 契约单测通过，`0044` 迁移成功且幂等，**71/71 种子断言 0 覆盖全绿**。
  - Docker `omni-stack-tools`：`npm run test:unit` **294/294 通过**，`npm run ui:i18n:parity`（3159 键全绿），`npm run build`（2.66s），`npm run lint`（0 警告）。
- **下一步入口条件**：进入 `WP-UI-04`，读取 `omni-master` 与 `omni-inventory` 控制器契约，实现 `master`（5 页）与 `inventory`（4 页）。


---

### [WP-UI-04 S01~S03 & GATE] Master（5 页）与 Inventory（4 页）独立菜单页与概览重构 — PASSED
- **读取前序基线**：读取 `WP-UI-03 GATE` 结论、`omni-master`（`SkuController`/`PartnerController`/`SourceMappingController`）与 `omni-inventory`（`InventoryController`）后端接口契约及 `scripts/fixtures/erp-business-stocktake-pending.mjs`。
- **本次变更清单**：
  - 扩展 `omni-frontend/src/api/master.ts` 与 `omni-frontend/src/api/inventory.ts`：补全 SKU、单位换算、客商与角色、来源映射复核与解析、实时库存余额、收货行入库过账状态 API。
  - 重构/新增 `master` 5 页：`views/master/overview/index.vue`（按权限门控并发聚合 KPI + 快捷入口）、`views/master/sku/index.vue`、`views/master/partner/index.vue`、`views/master/source-mapping/index.vue`，统一 `views/master/legal-entity/index.vue` 页头。
  - 重构/新增 `inventory` 4 页：`views/inventory/overview/index.vue`（实时余额速查 + 盘点统计 + 快捷入口）、`views/inventory/balance/index.vue`、`views/inventory/stocktake/index.vue`（从 `overview/Stocktakes.vue` 独立提升并删除旧组件）、`views/inventory/receipt-status/index.vue`。
  - 同步补充四语 Locale（`zh-CN`/`en-US`/`ja-JP`/`ko-KR`），修正 `ja-JP` `master.skuName` 重复中文项为 `SKU 名`。
  - 更新 `scripts/fixtures/erp-business-stocktake-pending.mjs` 库存盘点访问路径至 `/admin/inventory/stocktake` 并授予 `inventory:stocktake` 菜单权。
- **验收证据**：
  - Docker `omni-stack-tools`：`npm run test:unit` **294/294 通过**，`npm run build`（2.60s）、`npm run lint`（0 错误 0 警告）、`npm run ui:i18n:parity`（四语 **3224 键** 0 缺失 0 冲突）、`npm run ui:i18n:check`（**0/0** 硬编码）、`node --check` 全部通过。
  - Docker `omni-stack` 原地替换：`omni-frontend:latest` 更新为 `sha256:3925e7b0911046d6c71fb2071ca07191ffae091a1aea12c3072a6ca45eebc800`，`omni-stack-omni-frontend-1` 镜像 ID 严格匹配，单版本无冗余镜像。
- **遗留注意点与接口约定**：
  - `erp-business-stocktake-pending.mjs` 第 229 行财务盘点待处理跳转将在 `WP-UI-05-S04` 中同步迁移至 `/admin/finance/stocktake`。
- **下一步入口条件**：进入 `WP-UI-05`，拆解财务模块 11 个 Tab 为 3 个二级分组下的 11 个独立菜单页 + 1 个财务概览驾驶舱，并同步更新 `views/workspace/approvals/index.vue:35` 的 `ERP_STOCKTAKE_RESOLUTION` 路径与全部财务夹具脚本。


---

### [WP-UI-05 S01~S04 & GATE] Finance 11 独立菜单页拆分、三分组概览驾驶舱与审批路径联动 — PASSED
- **读取前序基线**：读取 `WP-UI-04 GATE` 结论、`views/finance/overview/*`、`views/workspace/approvals/index.vue:35` 及全部 17 个财务 Playwright 业务夹具脚本。
- **本次变更清单**：
  - **总账与核算（4 页）**：新增 `views/finance/{voucher,exception,closing,stocktake}/index.vue`；将 `FinancialStatements.vue`、`StocktakePending.vue`、`StocktakeResolutionDialog.vue`、`ApprovalView.vue` 迁移至对应目录；`closing`「查看期末明细」改为路由跳转 `/admin/finance/stocktake?period=...`；**同步更新 `views/workspace/approvals/index.vue:35` `ERP_STOCKTAKE_RESOLUTION` 路径为 `/src/views/finance/stocktake/ApprovalView.vue`**。
  - **往来与结算（5 页）**：新增 `views/finance/{invoice-match,supplier-payment,ar,payroll-payment,project-finance}/index.vue`，迁移对应子组件并补齐 `project-finance` 期间输入框。
  - **资金与税务（2 页）+ 概览驾驶舱**：新增 `views/finance/{bank-statement,tax-receipt}/index.vue`，迁移银行与税务子组件；重构 `views/finance/overview/index.vue` 为按权限聚合 KPI + 三分组 Bento 快捷入口；同步更新四语 `finance.*` 词条。
  - **夹具路由迁移**：更新 17 个财务夹具脚本（`erp-business-{bank-statement,closing-recovery,closing-snapshot,financial-statements,invoice-rematch,paid-purchase-credit,payroll-payment,project-payment,purchase-credit-settlement,purchase-return-credit,stocktake-pending,stocktake-resolution,supplier-payment,tax-posting,tax-receipts,tax-reconciliation}.mjs` 及 `erp-repair-browser.mjs`）指向新独立路由。
- **验收证据**：
  - Docker `omni-stack-tools`：`npm run test:unit` **294/294 通过**，`npm run build`（2.58s，原 101 kB 巨型 overview 拆分为按需独立 chunk）、`npm run lint`（0 警告）、`npm run ui:i18n:parity`（四语 **3230 键** 0 缺失）、`npm run ui:i18n:check`（**0/0**）、全部 `scripts/fixtures/erp-*.mjs` `node --check` 通过。
  - Docker `omni-stack` 原地替换：`omni-frontend:latest` 更新为 `sha256:1ea81f9f754fefccf0548e7dcf3d8fb3584aa4bb7aa87fc35335841ec0946f84`，单版本无残留镜像。
- **下一步入口条件**：进入 `WP-UI-06`，拆解 `sales`（3 页）、`manufacturing`（5 页）、`project`（4 页）、`hr`（5 页）为真实概览 + 独立菜单页，迁移 `PayrollInputs.vue` 至 `views/hr/payroll/`，并更新剩余 4 模块 Playwright 夹具脚本。


---

### [WP-UI-06 S01~S04 & GATE + WP-UI-07-S01] Sales/Manufacturing/Project/HR 17 页拆解与全量 6 项静态门禁 — PASSED
- **读取前序基线**：读取 `WP-UI-05 GATE` 结论及 `sales`/`manufacturing`/`project`/`hr` 原巨型概览页与 8 个业务夹具脚本。
- **本次变更清单**：
  - **销售管理（3 页）**：重构 `views/sales/overview/index.vue` 为真实概览看板，拆出 `views/sales/{quote,order}/index.vue`。
  - **制造执行（5 页）**：重构 `views/manufacturing/overview/index.vue` 为真实概览看板，拆出 `views/manufacturing/{plan,work-order,cost,rate}/index.vue`，工单页「成本」按钮钻取至 `/admin/manufacturing/cost?workOrderId=`。
  - **项目管理（4 页）**：重构 `views/project/overview/index.vue` 为真实概览看板，拆出 `views/project/{list,timesheet,profit}/index.vue`。
  - **人力资源（5 页）**：重构 `views/hr/overview/index.vue` 为按权限门控的真实概览看板，拆出 `views/hr/{employee,attendance,leave,payroll}/index.vue`，将 `PayrollInputs.vue` 迁移至 `views/hr/payroll/PayrollInputs.vue`。
  - **四语词条与回归单测**：补齐 4 模块概览四语词条（四语共 3252 键）；在 `tests/navigation/erp-menu-ia.test.ts` 新增断言校验全部 38 个 ERP 菜单叶子 `index.vue` 均存在且 7 个概览页零 `<el-tabs`。
  - **夹具路由迁移**：更新 `erp-business-{hr-leave,manufacturing-completion,manufacturing-operation,order-projects,payroll-input,payroll-payment,project-profit}.mjs` 与 `erp-repair-browser.mjs`。
- **全量 6 项门禁验收证据（Docker `omni-stack-tools`）**：
  - `npm run test:unit` -> **295/295 通过（0 失败）**
  - `npm run build` -> 退出码 `0`（2.51s）
  - `npm run lint` -> 退出码 `0`（0 错误 0 警告）
  - `npm run ui:i18n:parity` -> 四语言各 **3252 键**，0 缺失，0 placeholder 不一致
  - `npm run ui:i18n:check` -> **0/0 项**硬编码
  - `npm run typecheck:e2e` -> 退出码 `0`
  - 全部 `scripts/fixtures/erp-*.mjs` -> `node --check` 全绿
- **下一步入口条件**：进入 `WP-UI-07-S02~S04`，更新工程文档（`docs/frontend-patterns.md`、`docs/reference/source-map.md`，不动 `docs/wiki/**`），执行最终单版本镜像重建与 Docker 卫生审计，随后进行全流程浏览器 E2E 回归验收与最终签核。


---

### [WP-UI-07 S02~S04 & GATE] 全流程最终验收、实机修复闭环与签核归档 — PASSED
- **实机浏览器首轮验收捕获并修复的 4 项真实缺陷**：
  1. `omni-frontend/src/stores/workspace.ts`：`readCount()` 兼容后端 Jackson 将 `Long` 序列化为十进制数字字符串（如 `"1"`、`"465"`、`"0"`），修复工作台「任务统计 / 流程统计」误报 `请求失败`，并在 `tests/navigation/workspace-stats.test.ts` 新增回归断言。
  2. 31 个新建/重构 ERP 视图文件：将悬空的 `menu.*` 键全部修正为 `constants/menu.ts` 已登记的四语 `common.*` 键，并在 `tests/navigation/erp-menu-ia.test.ts` 新增零 `menu.*` 回归断言。
  3. `omni-frontend/src/plugins/element-plus.ts`：补齐显式注册 15 个新增图标（`Checked`、`Clock`、`Connection`、`CreditCard`、`DocumentCopy`、`Finished`、`Folder`、`FolderChecked`、`FolderOpened`、`Goods`、`Money`、`Notebook`、`Sell`、`Stamp`、`Wallet`），并在 `tests/navigation/erp-menu-ia.test.ts` 新增全量图标注册校验。
  4. `views/master/source-mapping/index.vue` 与 `views/sales/order/index.vue`：优化表格列宽、满宽拉伸与单行订单号防断行。
- **最终静态与单测全量 6 项门禁（Docker `omni-stack-tools`）**：
  - `npm run test:unit`：**296/296 通过（0 失败）**
  - `npm run build`：通过（2.69s）
  - `npm run lint`：**0 错误 0 警告**
  - `npm run ui:i18n:parity`：四语各 **3252 键**，0 缺失，0 placeholder 不一致
  - `npm run ui:i18n:check`：**0/0 项**硬编码
  - `npm run typecheck:e2e`：通过
- **最终 Docker 单版本与运行卫生审计**：
  - `omni-frontend:latest` = `sha256:bdf5cb68d97d88bb0cb02fd85eb3d19b39fbab5c3f55c106993a4eea76bdbdc7`（容器 `omni-stack-omni-frontend-1` 严格匹配，仅存 1 个版本）
  - `omni-db-migrator:latest` = `d6c2dfb54f64`（仅存 1 个版本，`0044` 已执行，71/71 种子断言全绿）
  - 悬空镜像：`0`；宿主机 `omni-frontend/dist`：`False`；全栈 22 个容器全部健康运行。
- **实机浏览器全流程复验结论（`http://localhost:3000`，已认证 `admin` 会话）**：
  - 工作台 `/workspace/overview`：52px 顶栏 + 居中宽幅搜索、46px 吸顶视角条、68%/32% Bento 驾驶舱、5 大业务域筛选、浅/暗双主题、任务统计（`1 / 465 / 0`）与流程统计（`0 / 0 / 5`）真实数值、16/16 模块 SVG 图标零空白全部通过。
  - 7 大 ERP 模块 38 个独立菜单页 + 财务 3 个可折叠二级分组（`总账与核算`/`往来与结算`/`资金与税务`）+ 3 个老模块（CRM / Procurement / System）：38/38 + 3/3 路由加载正常，7 个概览页零 `<el-tabs>`，15/15 财务侧栏与全部业务页 SVG 图标零空白，中/英/日多语零原始键。
  - Console Errors：**0**；HTTP 4xx/5xx 失败请求：**0**。
- **文档更新与边界审计**：
  - 已更新 `docs/frontend-patterns.md`、`docs/reference/source-map.md`、`docs/plans/erp-ui-ia/{README,execution,progress,handoff}.md`。
  - `git status --short docs/wiki`：**0 改动**。
- **签核结论**：**ERP-UI-IA-2026（WP-UI-01 ~ WP-UI-07）全部验收通过，可交付。**
