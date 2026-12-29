# 8. 人力资源：账号解耦、隐私收窄与三阶段三指纹薪酬

人力资源服务（omni-hr，端口 8114）承载着员工身份、直属汇报关系、假期审批与薪酬发放等敏感数据。若将员工表和系统登录账号 sys_user 合二为一，或允许部门经理默认查看整棵组织树的薪资明细，就容易引发越权访问与审计隐患。本文拆解 omni-hr 的显式账号解耦、服务层直属下属硬收窄、Flowable 专用请假审批，以及三阶段三 SHA-256 指纹防篡改薪酬链路。

## 一、员工档案与登录账号解耦及分级隐私隔离

### 1. 显式 hr_account_mapping 职责分离
- hr_employee 只记录人事主档（工号、姓名、法人实体、岗位、入职日期、直属主管等），通过独立的 hr_account_mapping 表与平台登录账号 sys_user 建立显式绑定；
- 这样既允许尚未开通系统账号的一线车间员工先建人事档案，也支持离职停用登录账号而不破坏历史考勤与薪酬审计链；
- 当前范围边界：员工档案当前提供建档与查询功能（列表不展示账号映射列），编辑、调岗与离职流转暂未开放独立 API。

![新建员工档案弹窗实景：独立维护员工工号、法人、岗位、直属主管与系统账号映射](../images/zh-CN/hr-employee-create-dialog.png)

### 2. 三层行级隐私收窄与工资三表 ALL/TENANT 硬约束
omni-hr 启用 HrDataPermissionHandler 与 @HrAnyDataScope（支持多权限码并集解析），并叠加了两条关键的纵深防御红线：
- 服务层 DEPT_LEADER 硬收窄：在 HrServiceImpl 中，非 HR 管理员角色（包括部门主管 DEPT_LEADER）对员工档案、考勤与休假的可见范围被硬性收窄为 “本人 + 直属下属（按 manager_user_id 判定）”，而不会自动放开整棵部门树；
- 敏感字段与工资三表强隔离：手机号、身份证号、基本薪资等敏感字段仅对 HR_ADMIN 或持 hr:employee:sensitive 权限者返回；工资三表（hr_payroll_input_batch、hr_payroll_batch、hr_payroll_handoff）的数据范围硬性限定为 ALL 或 TENANT，防止局部范围误算或漏算全法人薪资。

## 二、Flowable 专用请假审批与异步回调

omni-hr 全库零 sys_mq_message（不发 Outbox），仅作为消费者订阅 workflow-domain-event 接收请假审批回执：

- 发布态前置守卫：员工发起请假前，强制要求 erp-hr-leave-approval 专用受控流程模型已处于 PUBLISHED 状态（DRAFT 模型不会自动发起，页面留存重试启动入口）；
- 主管优先 + 自动回避兜底：审批节点优先分派给具备 ERP_LEAVE_MANAGER 角色的有效直属主管；若主管缺位、本人申请或代提交命中职责回避规则，则自动路由给同组织 ERP_LEAVE_HR 授权人；
- 异步幂等回写：审批通过后经 workflow-domain-event 自动更新请假单状态并扣减该员工对应年度的假期余额。

![员工休假申请发起弹窗实景：选择假期类型、起止日期与事由触发 erp-hr-leave-approval 审批流](../images/zh-CN/hr-leave-apply-dialog.png)

## 三、三阶段三 SHA-256 指纹薪酬防篡改链路

为了在考勤休假统计、外部算薪引擎计算个税社保与财务计提银行发放之间建立端到端可验证的防篡改链条，omni-hr 不允许一步直出付款，而是严格执行三阶段三指纹交接协议：

```mermaid
flowchart LR
    ATT["考勤打卡 + 已批准休假"] --> S1["阶段一：输入封存<br/>hr_payroll_input_batch<br/>生成 sourceSha256"]
    S1 -- "导出标准输入 JSON" --> EXT["外部算薪引擎<br/>算个税 / 社保 / 实发"]
    EXT --> S2["阶段二：导入结果并批准<br/>hr_payroll_batch<br/>校验并固化 contentSha256"]
    S2 --> S3["阶段三：交接财务计提<br/>hr_payroll_handoff<br/>携带 requestSha256 同步调 omni-finance"]
    S3 --> FIN["财务生成应付职工薪酬计提凭证<br/>finance:payroll-payment 审批出款"]
```

1. 阶段一 · 计薪输入封存（sourceSha256）：按法人（如 LE-PILOT-01）与薪资期间（如 2026-11）预览考勤工时与已批准休假天数汇总，录入审批凭据后冻结为不可变输入批次 hr_payroll_input_batch，固化 sourceSha256；
2. 阶段二 · 外部算薪结果导入与批准（contentSha256）：将外部算薪结果按批次导入 hr_payroll_batch，绑定上游 inputBatchKey 与 inputSourceSha256，计算全量明细摘要 contentSha256 并执行内部批准；
3. 阶段三 · 交接财务计提与银行付款（requestSha256）：携带幂等摘要 requestSha256 同步交接至 omni-finance 生成应付职工薪酬计提凭证，随后由财务出纳在「往来与结算 → 薪酬付款（finance:payroll-payment）」完成银行出款审批与支付凭证过账。

![薪酬三阶段链路实景：上方展开阶段一考勤休假汇总预览与冻结，下方追踪批次交接与付款状态](../images/zh-CN/hr-payroll-three-stage-handoff.png)

![财务薪酬付款页实景：承接人力三阶段交接批次完成付款审批、银行出款与总账凭证关联](../images/zh-CN/finance-payroll-payment.png)

## 延伸阅读

- 同章节上一篇：[7. 项目核算：WBS、管理口径工时与 HMAC 四层盈利裁剪](erp-project-profitability.md)
- 返回同章节总览：[1. ERP 全景地图与七服务协作边界](erp-architecture-panorama.md)
- 配对图文实操：[人力资源图文教程](usage-hr.md) · 工程事实：[人力资源服务事实](../hr.md)
