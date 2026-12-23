# 人力资源服务（omni-hr）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-hr` / HTTP `8114`（内部治理 `19914`） |
| Java 包 / API 前缀 | `com.omni.hr` / `/api/hr` |
| 数据库 / 租户表前缀 | `omni_hr` / `hr_`（**零 `sys_mq_message`**，仅作为 MQ 消费者，不发 Outbox） |
| 所属工作台业务域 | `hr-org`（人力与组织） |
| 必选依赖 / 可选模块 | `platform`, `auth`, `base`, `workflow` / 可选 `finance` |
| MQ 能力 | 仅消费 `workflow-domain-event` 处理请假审批完成回调 |
| 审计与安全 | `@PreAuthorize` + `HrDataPermissionHandler` + `@HrAnyDataScope` 行级数据权限；接入 `XssConfigProvider` SPI；**当前未引入 `omni-common-operlog`（零 `@OperLog`）** |

## 2. 核心领域模型与边界

- **员工档案与账号显式映射（范围边界）**：`hr_employee` 与平台账号 `sys_user` 通过显式关联表 `hr_account_mapping` 绑定，职责分离。需要注意：**当前员工管理仅支持建档与查询，尚未提供员工编辑、调岗或离职 API，且员工列表页不展示账号映射列**。
- **分级行级数据权限与 `DEPT_LEADER` 收窄规则**：
  - 通过 `@HrAnyDataScope` 支持多权限码并集解析，且**工资三表（`hr_payroll_input_batch`、`hr_payroll_batch`、`hr_payroll_handoff`）的数据范围硬性限制为 `ALL` / `TENANT`**；
  - 在服务层 `HrServiceImpl` 中，非 HR 管理员角色（包括 `DEPT_LEADER`）的员工与考勤/休假可见范围被硬性收窄为**本人 + 直属下属（按 `manager_user_id` 判定）**，而非自动放开整个部门；敏感薪酬/身份字段仅对 `HR_ADMIN` 或持有 `hr:employee:sensitive` 权限者返回。
- **请假与 Flowable 专用审批**：请假申请接入 `erp-hr-leave-approval` 专用受控流程模型，发起前要求该模型已处于 `PUBLISHED` 状态（`DRAFT` 模型无法自动启动）；审批按 `ERP_LEAVE_MANAGER`（有效直属主管且非本人/代提交人）优先分派，缺位或回避时转 `ERP_LEAVE_HR` 同组织授权人，结果经 `workflow-domain-event` 异步回写请假单与假期额度。
- **薪酬三阶段与三指纹防篡改链路**：薪酬处理并非冻结输入后直交付款，而是严格走三阶段并由三组 SHA-256 指纹串接防篡改：
  1. **输入封存（`hr_payroll_input_batch`）**：汇总考勤与请假数据封存为不可变输入批次，计算 `sourceSha256`；
  2. **外部算薪结果导入与批准（`hr_payroll_batch`）**：导入外部算薪引擎生成的应发/扣款/实发结果，计算 `contentSha256` 并执行内部批准；
  3. **交接财务计提（`hr_payroll_handoff`）**：携带 `requestSha256` 同步交接至 `omni-finance` 生成应付职工薪酬计提凭证，随后由财务侧 `finance:payroll-payment` 发起薪酬付款审批与支付过账凭证。

## 3. 权限与前端入口

- 权限根：`hr`（含 `hr:employee:sensitive`、`hr:leave:self`、`hr:leave:balance:manage`、`hr:payroll:*` 等）。
- 前端独立路由页：`hr:overview`（员工与考勤）、`hr:employee`（员工档案）、`hr:attendance`（考勤管理）、`hr:leave`（休假与额度）、`hr:payroll`（薪酬与计薪输入）。

## 4. 关联文档

- 审批流程引擎见 [工作流引擎](workflow.md#62-erp-专用休假模型)；薪酬三阶段与财务过账见 [制造、项目与人力业财协同](wiki/erp-mfg-project-hr-integration.md) 与 [财务服务](finance.md)；日常界面操作见 [人力资源使用教程](wiki/usage-hr.md)。
