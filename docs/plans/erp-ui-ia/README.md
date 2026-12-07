# ERP 前端菜单与信息架构规范化 + 工作台 UI 重构计划

> 计划编号：`ERP-UI-IA-2026`  
> 实施分支：`feat-erp-v1-and-wiki-review`  
> 范围：工程代码、权限迁移/种子、前端设计系统与工作台/ERP 7 模块 UI、前端单测与回归夹具、受影响工程文档；**不修改 `docs/wiki/**`**。

## 工作包总览

| WP | 名称 | 核心产出 | 状态文件 |
| --- | --- | --- | --- |
| WP-UI-01 | 治理基线、设计令牌系统与控制台壳层重构 | 交接账本、`styles/index.scss` L0~L3 令牌、`ConsoleHeader`、`layout/index.vue`、`ApplicationDrawer` | [progress.md](progress.md) |
| WP-UI-02 | 个人工作台（`/workspace`）云控制台 Bento 驾驶舱重构 | `workspace-domains.ts`、`WorkspaceSubNav.vue`、`WorkspaceEntryList`/`WorkspaceStatsCard`、`workspace/index.vue` | [progress.md](progress.md) |
| WP-UI-03 | ERP 7 大模块菜单树、RBAC 授权与动态路由基座 | `0044-erp-menu-ia-normalization.yaml`、`erp-menu-ia-normalization.sql`、`manifest.yaml`、`menu.ts`、`router/index.ts`、4 语词条 | [progress.md](progress.md) |
| WP-UI-04 | 主数据（`master`）与库存（`inventory`）页面拆分与概览看板 | `master`(5 页) + `inventory`(4 页) + API 补齐 + 夹具路由更新 | [progress.md](progress.md) |
| WP-UI-05 | 财务管理（`finance`）11-Tab 拆解重构与财务概览看板 | `finance` 3 组 12 页 + 审批视图路径联动 + 财务夹具路由更新 | [progress.md](progress.md) |
| WP-UI-06 | 销售、制造、项目、HR 4 大模块拆解与概览重构 | `sales`(3) + `manufacturing`(5) + `project`(4) + `hr`(5) + 夹具路由更新 | [progress.md](progress.md) |
| WP-UI-07 | 全流程端到端回归验收、单版本镜像审计与工程文档收尾 | 6 项静态/单测门禁 + Docker 单版本卫生审计 + 浏览器全流程 E2E + 规范文档更新 | [progress.md](progress.md) |

## 文档索引

- [执行约束与 Docker 单版本命令](execution.md)
- [WP/Step 进度总表](progress.md)
- [逐 Step 交接与验收证据账本](handoff.md)
