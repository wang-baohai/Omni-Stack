# WP / Step 执行进度总表

> 最新更新：2026-12-05（全计划 WP-UI-01 ~ WP-UI-07 全部完成并签核通过）

| WP | Step | 任务名称 | 状态 | 局部/总体验收摘要 |
| --- | --- | --- | --- | --- |
| **WP-UI-01** | S01 | 初始化交接账本与本机 Docker 运行基线冻结 | `PASSED` | 账本 4 文件就位；基线镜像 `81fae15b4fd3`；`ui:i18n:parity` 3108 键全绿；单测 283/288（记录 5 条存量基线失败待 S04/WP-02 清零） |
| WP-UI-01 | S02 | 重构设计令牌系统与全局组件覆写（`styles/index.scss`） | `PASSED` | L0~L3 令牌与双主题覆写完成；Docker `build` + `lint` 0 警告 |
| WP-UI-01 | S03 | 重构共享顶栏（`ConsoleHeader.vue`）与业务壳层（`layout/index.vue`） | `PASSED` | 52px 三段式顶栏与居中搜索完成；33/33 定向单测 + `build` + `lint` 通过 |
| WP-UI-01 | S04 | 升级全局应用抽屉（`ApplicationDrawer.vue`）视觉与单测回归 | `PASSED` | L2/L3 抽屉样式完成；42/42 壳层单测 + `build` + `lint` + `parity` 通过 |
| **WP-UI-01** | **GATE** | **WP-UI-01 总体验收与原地替换** | `PASSED` | 镜像原地替换为 `eb0580a293dc`、旧镜像已清理；0 报错、42/42 壳层单测通过 |
| **WP-UI-02** | S01 | 工作台业务域分类纯函数与四语词条 | `PASSED` | `workspace-domains.ts` + 4/4 单测 + 四语 3126 键齐平 |
| WP-UI-02 | S02 | 吸顶二级导航条（`WorkspaceSubNav.vue`）与 `workspace/layout.vue` | `PASSED` | 46px 吸顶视角条与品牌胶囊完成 |
| WP-UI-02 | S03 | 升级 `WorkspaceEntryList` 与 `WorkspaceStatsCard` | `PASSED` | L2/L3 Bento 瓦片与 42px 运营指标行完成 |
| WP-UI-02 | S04 | 重构工作台总览驾驶舱（`workspace/index.vue`）与单测更新 | `PASSED` | Bento 驾驶舱完成；292/292 单测全绿 + `build`/`lint`/`parity` 通过 |
| **WP-UI-02** | **GATE** | **WP-UI-02 总体验收与原地替换** | `PASSED` | 292/292 单测全绿；镜像原地替换为 `69c2a2edb6a5`、旧镜像已清理 |
| **WP-UI-03** | S01 | 幂等权限菜单 SQL 与 Liquibase `0044` 变更集 | `PASSED` | 3 二级目录 + 30 独立菜单 + 最小权限授权 SQL 与 `0044` 完成 |
| WP-UI-03 | S02 | 刷新 `manifest.yaml` 与 Docker `omni-db-migrator` 执行校验 | `PASSED` | 71/71 种子断言全绿；`omni-db-migrator:latest` 单版本 `d6c2dfb54f64` |
| WP-UI-03 | S03 | 更新 `menu.ts`、`router/index.ts`、4 语 Locale 与菜单派生单测 | `PASSED` | 33 菜单/图标/四语映射 + `erp-menu-ia.test.ts` 通过 |
| **WP-UI-03** | **GATE** | **WP-UI-03 总体验收** | `PASSED` | 294/294 单测 + 71/71 种子断言 + `build`/`lint`/`parity` 全绿 |
| **WP-UI-04** | S01 | 主数据（`master`）3 新页 + 法人页统一 + 真实概览看板 | `PASSED` | 扩展 `api/master.ts`；新增 `sku`/`partner`/`source-mapping` 独立页，重构 `overview` 看板与 `legal-entity` 页头 |
| WP-UI-04 | S02 | 库存（`inventory`）盘点独立页 + 余额/入库状态页 + 真实概览看板 | `PASSED` | 扩展 `api/inventory.ts`；提升 `stocktake` 独立页并删除旧 `overview/Stocktakes.vue`，新增 `balance`/`receipt-status` 页与 `overview` 看板 |
| WP-UI-04 | S03 | 更新 `inventory` 夹具路由并验证无死引用 | `PASSED` | 更新 `erp-business-stocktake-pending.mjs` 至 `/admin/inventory/stocktake`，`node --check` 通过且 0 残留引用 |
| **WP-UI-04** | **GATE** | **WP-UI-04 总体验收与原地替换** | `PASSED` | 294/294 单测 + `build`/`lint` + 四语 3224 键齐平 + `ui:i18n:check` 0/0；`omni-frontend:latest` 原地替换为 `3925e7b09110`（单版本） |
| **WP-UI-05** | S01 | 财务总账与核算（`finance:gl`）4 独立页 + 审批视图路径联动 | `PASSED` | 新增 `voucher`/`exception`/`closing`/`stocktake` 独立页；迁移 `FinancialStatements`/`StocktakePending`/`StocktakeResolutionDialog`/`ApprovalView`；同步 `workspace/approvals/index.vue:35` 审批路径 |
| WP-UI-05 | S02 | 财务往来与结算（`finance:ap-ar`）5 独立页 | `PASSED` | 新增 `invoice-match`/`supplier-payment`/`ar`/`payroll-payment`/`project-finance` 独立页并迁移全部子组件 |
| WP-UI-05 | S03 | 财务资金与税务（`finance:treasury-tax`）2 独立页 + 财务概览驾驶舱 | `PASSED` | 新增 `bank-statement`/`tax-receipt` 独立页；重构 `finance/overview` 为三分组 Bento 驾驶舱；补充四语词条 |
| WP-UI-05 | S04 | 更新财务相关 Playwright 业务夹具脚本路由 | `PASSED` | 迁移 17 个财务业务夹具脚本路由并全部通过 `node --check` |
| **WP-UI-05** | **GATE** | **WP-UI-05 总体验收与原地替换** | `PASSED` | 294/294 单测 + `build`/`lint` + 四语 3230 键齐平 + `ui:i18n:check` 0/0；`omni-frontend:latest` 原地替换为 `1ea81f9f754f`（单版本） |
| **WP-UI-06** | S01 | 销售管理（`sales`）3 页拆解与概览重构 | `PASSED` | 拆分为 `quote`/`order` 独立页与 `overview` KPI 看板 |
| WP-UI-06 | S02 | 制造执行（`manufacturing`）5 页拆解与概览重构 | `PASSED` | 拆分为 `plan`/`work-order`/`cost`/`rate` 独立页与 `overview` 看板，`work-order` 支持跳转 `cost?workOrderId=` |
| WP-UI-06 | S03 | 项目管理（`project`）4 页拆解与概览重构 | `PASSED` | 拆分为 `list`/`timesheet`/`profit` 独立页与 `overview` 看板 |
| WP-UI-06 | S04 | 人力资源（`hr`）5 页拆解与概览重构 + 4 模块夹具路由更新 | `PASSED` | 拆分为 `employee`/`attendance`/`leave`/`payroll` 独立页与权限门控 `overview`；迁移 `PayrollInputs.vue`；更新 8 个夹具脚本 |
| **WP-UI-06** | **GATE** | **WP-UI-06 总体验收与原地替换** | `PASSED` | 295/295 单测（含 38 页落地与 0 `el-tabs` 架构回归断言）+ 6 项静态门禁全绿 |
| **WP-UI-07** | S01 | 全量 6 项静态门禁、单测与四语审计 | `PASSED` | `test:unit`(295/295)、`build`(2.51s)、`lint`(0 警告)、`ui:i18n:parity`(3252 键 0 缺失)、`ui:i18n:check`(0/0)、`typecheck:e2e` 全绿 |
| WP-UI-07 | S02 | 最终镜像构建、单版本原地替换与 Docker 卫生审计 | `PASSED` | `omni-frontend:latest` = `bdf5cb68d97d`、`omni-db-migrator:latest` = `d6c2dfb54f64` 均单版本；0 悬空镜像；0 宿主机 `dist/`；22 个容器健康运行 |
| WP-UI-07 | S03 | 全流程浏览器 E2E 回归验收（双主题/4 语/多角色/39 新页+老模块） | `PASSED` | 实机认证巡检全部 38 个 ERP 路由 + 3 个老模块 + 工作台 4 视角 + 浅/暗双主题 + 多语切换全绿；首轮捕获的 4 项前端缺陷（工作台统计 Long 字符串解析、31 文件 `menu.*` 键、15 个图标注册、2 处表格细节）已修复并通过全量门禁与实机复验（0 Console Error、0 HTTP 4xx/5xx） |
| WP-UI-07 | S04 | 工程规范文档更新与最终签核归档 | `PASSED` | 已更新 `docs/frontend-patterns.md` 与 `docs/reference/source-map.md`；确认 `docs/wiki/**` 0 改动 |
| **WP-UI-07** | **GATE** | **全流程最终验收签核** | `PASSED` | 296/296 单测 + 6 项静态门禁 + 71/71 种子断言 + Docker 单版本卫生 + 实机浏览器全流程复验全部通过 |
