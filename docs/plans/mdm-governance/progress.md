# 主数据治理实施进度账本（MDM-GOV-2026）

> **计划文档**：[plan.md](plan.md)  
> **交接记录**：[handoff.md](handoff.md)  
> **状态取值**：`PENDING` / `IN_PROGRESS` / `PASSED` / `BLOCKED`

| ID | 名称 | 状态 | 更新时间 | 简要结论 |
| --- | --- | --- | --- | --- |
| WP-MDM-01 | 治理规范建账 + 脚手架目录修复 + CLI 防漂移门禁 | PASSED | 2026-12-07 | catalog/presets 15/15、前端导航 19/19 全绿 |
| WP-MDM-01-S01 | 初始化治理规范文档与交接账本 | PASSED | 2026-12-07 | `MDM_01_S01_OK`，三份文档落盘 |
| WP-MDM-01-S02 | 修复 `modules.yaml` 依赖与 7 个 ERP 模块前端 globs + `erp-full` 预设 | PASSED | 2026-12-07 | 12/12 CLI catalog/presets 测试全绿 |
| WP-MDM-01-S03 | 在 CLI 测试中固化 Feign 依赖与前端目录防漂移门禁 | PASSED | 2026-12-07 | 10/10 防漂移单测全绿 |
| WP-MDM-02 | IA 归属重整 + 品类/单位受控字典收敛 | PASSED | 2026-12-07 | 前端 5 门禁 313/313 全绿，双服务单版本替换 |
| WP-MDM-02-S01 | 工作台业务域重整（`master` 入平台域）与 `base` 改名「字典与编码」 | PASSED | 2026-12-07 | domains 4/4 + i18n parity/check 全绿 |
| WP-MDM-02-S02 | 资产台账 `categoryCode` 收敛至 `asset_category` 字典下拉 | PASSED | 2026-12-07 | `vue-tsc` 0 错误，9/9 单测通过 |
| WP-MDM-02-S03 | 主数据 SKU 单位/品类字典受控 + 后端格式校验 | PASSED | 2026-12-07 | `omni-master` 6/6 PASS + `vue-tsc` 0 错误 |
| WP-MDM-02-S04 | 执行字典迁移并原地替换 `omni-master` 与 `omni-frontend` | PASSED | 2026-12-07 | 71/71 种子通过，双服务单版本原地替换 |
| WP-MDM-03 | 来源映射前端导入闭环 + 销售 409 可恢复引导 + 制造未映射显式告警 | PASSED | 2026-12-07 | 前端 5 门禁 315/315 全绿，3 服务单版本替换 |
| WP-MDM-03-S01 | 前端接入 `/api/master/source-mappings/import` 并补齐导入 UI | PASSED | 2026-12-07 | `vue-tsc` 0 错误、2/2 单测、i18n 全绿 |
| WP-MDM-03-S02 | 销售下单 409 结构化提示与前端一键跳转补建映射 | PASSED | 2026-12-07 | `omni-sales` 单测 + 前端类型/i18n 全绿 |
| WP-MDM-03-S03 | 制造 MRP 显式告警与 `unmappedSupplyWarnings` | PASSED | 2026-12-07 | `omni-manufacturing` 单测 + 前端类型/i18n 全绿 |
| WP-MDM-03-S04 | 原地构建替换 `omni-sales`、`omni-manufacturing`、`omni-frontend` | PASSED | 2026-12-07 | 3 服务单版本原地替换 + 旧镜像清理 |
| WP-MDM-04 | RocketMQ 事件驱动主数据自动收敛 | PASSED | 2026-12-07 | 4 服务单测全绿 + 迁移与单版本原地替换 |
| WP-MDM-04-S01 | `omni-master` 新增 `md_sync_inbox` 与内部同步服务 | PASSED | 2026-12-07 | `MasterSourceSyncServiceTest` 2/2 PASS |
| WP-MDM-04-S02 | 采购物料补发领域事件并统一 CRM/SRM/Procurement 事件契约 | PASSED | 2026-12-07 | CRM/SRM/Procurement(218/218) 全绿 |
| WP-MDM-04-S03 | `omni-master` 实现 `MasterSourceSyncConsumer` 与 RocketMQ 绑定 | PASSED | 2026-12-07 | `omni-master` 11/11 PASS |
| WP-MDM-04-S04 | 执行 `md_sync_inbox` 迁移并原地替换受影响后端服务 | PASSED | 2026-12-07 | 4 服务 + migrator 单版本原地替换 |
| WP-MDM-05 | 补齐 5 类参照数据治理接口与前端菜单 | PASSED | 2026-12-07 | 4 个新治理菜单与 5 类参照数据闭环交付，前端 315/315 全绿 |
| WP-MDM-05-S01 | 后端补齐仓库/库位与会计科目控制器 | PASSED | 2026-12-07 | `omni-inventory` + `omni-finance` 单测全绿 |
| WP-MDM-05-S02 | 新增前向权限迁移 `0046`、种子/manifest、路由与四语词条 | PASSED | 2026-12-07 | 71/71 种子断言、18/18 导航单测与 3287 键四语齐备 |
| WP-MDM-05-S03 | 开发 4 个参照数据独立治理页面与 API 客户端 | PASSED | 2026-12-07 | `vue-tsc`/lint/i18n(3364 键, 0/0) 全绿 |
| WP-MDM-05-S04 | 原地替换 `omni-inventory`、`omni-finance`、`omni-frontend` | PASSED | 2026-12-07 | 3 服务单版本原地替换 + 旧镜像清理 |
| WP-MDM-06 | 全局端到端总验收（L3）与归档 | PASSED | 2026-12-07 | 全量构建/单测/防漂移/浏览器实景走查/Docker 单版本审计/D7/D8 全绿 |
| WP-MDM-06-S01 | 全量构建与全量自动化测试门禁（后端 + 前端 + CLI） | PASSED | 2026-12-07 | 27/27 Maven Reactor、前端 6 门禁（315/315）、CLI 15/15 全绿 |
| WP-MDM-06-S02 | 跨模块业务闭环实景走查 + Docker 单版本卫生审计 + D7/D8 终检 | PASSED | 2026-12-07 | 浏览器全链路 0 报错、9 服务单版本一致、0 悬空镜像、`docs/wiki` 0 改动 |
