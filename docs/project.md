# 项目管理服务（omni-project）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-project` / HTTP `8113`（内部治理 `19913`） |
| Java 包 / API 前缀 | `com.omni.project` / `/api/project` |
| 数据库 / 租户表前缀 | `omni_project` / `prj_`（**零 `sys_mq_message`**，不依赖 MQ Outbox） |
| 必选依赖 | `platform`, `auth`, `base`（与 `finance`、`procurement`、`sales` 通过同步内部 API 松耦合联动） |
| 审计与安全 | 写端点声明 `@PreAuthorize`；接入 `XssConfigProvider` SPI；启用 `TenantLine`（`prj_*`）与 **`ProjectDataPermissionHandler` 行级数据权限**（结合项目成员表过滤）；**当前未引入 `omni-common-operlog`（零 `@OperLog`）** |

## 2. 核心领域模型与业财衔接

- **项目台账、任务分解与成员/预算边界**：维护项目立项、起止周期与 WBS 任务拆解；**项目成员维护与预算管理当前仅提供后端 API**，前端任务列表页采用“上方项目列表 + 下方选中项目任务表”的上下布局。
- **项目工时为管理成本（不自动生成总账凭证）**：成员登记工时并在确认（`confirmTimesheet`）时，系统将当期费率固化至 **`prj_rate_snapshot`** 快照表以核算项目人工管理成本；**工时确认不向 `omni-finance` 推送自动记账，其 `voucherId` 恒为 `null`**。
- **跨服务 HMAC 盈利委托与四层权限裁剪**：
  - 采购订单行、销售订单行与财务项目借支/报销付款（`finance:project-finance`）均可关联 `projectId`；
  - 项目盈利视图通过 `omni-common-service` 提供的 HMAC 签名委托机制 **`ProjectProfitDelegation`** 跨服务调用财务盈利归集接口；后端严格按调用方拥有的权限（`finance:project-profit:read` / 明细权限 / `voucher:list` 等四层）对返回字段与凭证列表执行裁剪；
  - 前端项目利润页支持选择项目与输入会计期间（默认 `2026-11`）触发查询，区分总账依据的收入/费用凭证与管理口径的工时成本。

## 3. 权限与前端入口

- 权限根：`project`（含 `project:create`、`project:task:create`、`project:timesheet:*` 等）。
- 前端独立路由页：`project:overview`（项目与工时）、`project:list`（项目台账与任务）、`project:timesheet`（项目工时）、`project:profit`（项目利润）。

## 4. 关联文档

- 业财协同与双口径盈利见 [制造、项目与人力业财协同](wiki/erp-mfg-project-hr-integration.md)；财务项目费控付款见 [财务服务](finance.md)；日常界面操作见 [项目管理使用教程](wiki/usage-project.md)。
