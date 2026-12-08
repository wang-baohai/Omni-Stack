# 项目管理服务（omni-project）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-project` / HTTP `8113`（内部治理 `19913`） |
| Java 包 / API 前缀 | `com.omni.project` / `/api/project` |
| 数据库 / 租户表前缀 | `omni_project` / `prj_`（`sys_mq_message` 不受租户拦截） |
| 必选依赖 | `platform`, `auth`, `base`（与 `finance`、`procurement`、`sales` 松耦合联动） |
| 审计与安全 | 写端点声明 `@PreAuthorize` + `@OperLog`；接入 `XssConfigProvider` SPI；租户隔离 |

## 2. 核心领域模型与业财衔接

- **项目台账与任务分解**：维护项目立项信息、预算基线、起止周期与任务拆解（WBS）。
- **项目工时填报与审批**：支持项目成员登记工时记录、提交审批并作为项目人工成本核算依据。
- **跨模块成本/收入归集与盈利分析**：采购订单行、销售订单行与财务项目借支/报销付款（`finance:project-finance`）均可关联 `projectId`；项目利润视图汇总收入、工时成本、费用报销、采购/库存成本，并支持下钻核对财务总账凭证，口径披露清晰无虚构数据。

## 3. 权限与前端入口

- 权限根：`project`。
- 前端独立路由页：`project:overview`（项目概览）、`project:list`（项目台账与任务）、`project:timesheet`（项目工时）、`project:profit`（项目利润）。

## 4. 关联文档

- 财务项目费控付款见 [财务服务](finance.md)；通用开发规范见 [后端模式](backend-patterns.md) 与 [API 契约](api-contract.md)。
