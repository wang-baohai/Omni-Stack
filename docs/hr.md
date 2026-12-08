# 人力资源服务（omni-hr）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-hr` / HTTP `8114`（内部治理 `19914`） |
| Java 包 / API 前缀 | `com.omni.hr` / `/api/hr` |
| 数据库 / 租户表前缀 | `omni_hr` / `hr_`（`sys_mq_message` 不受租户拦截） |
| 所属工作台业务域 | `hr-org`（人力与组织） |
| 必选依赖 / 可选模块 | `platform`, `auth`, `base`, `workflow` / 可选 `finance` |
| MQ 能力 | 消费 `workflow-domain-event` 处理请假审批完成回调 |
| 审计与安全 | `@PreAuthorize` + `@OperLog` + `HrDataPermissionHandler` 行级数据权限；接入 `XssConfigProvider` SPI |

## 2. 核心领域模型与边界

- **员工档案与账号显式映射**：`hr_employee` 与平台账号 `sys_user` 通过显式关联表 `hr_account_mapping` 绑定，职责分离（员工人事生命周期独立于系统登录账号）。
- **分级行级数据权限**：按角色实行最小权限与行级隔离——`EMPLOYEE` 仅访问本人考勤/休假，`DEPT_LEADER` 可见本部门员工档案与考勤休假，`HR_ADMIN` 拥有租户内全量 HR 菜单与数据。
- **请假与 Flowable 审批**：请假申请接入 `erp-hr-leave-approval` 流程模型（含直属主管审批与回避规则），审批结果经 `workflow-domain-event` 异步回写请假单与假期额度。
- **考勤与薪酬交接**：维护考勤汇总与外部计薪输入批次确认，确认后交接至 `omni-finance` 的薪酬付款流程（`finance:payroll-payment`）完成审批支付与总账过账。

## 3. 权限与前端入口

- 权限根：`hr`。
- 前端独立路由页：`hr:overview`（人事概览）、`hr:employee`（员工档案）、`hr:attendance`（考勤管理）、`hr:leave`（休假与额度）、`hr:payroll`（薪酬与计薪输入）。

## 4. 关联文档

- 审批流程引擎见 [工作流引擎](workflow.md)；薪酬付款与财务过账见 [财务服务](finance.md)。
