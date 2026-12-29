# 7. 项目核算：WBS、管理口径工时与 HMAC 四层盈利裁剪

项目型企业做 ERP 集成时，常见误区是把成员填报的工时直接推送给财务生成总账凭证——而员工工资在月底薪酬批次里已经计提过一次，若工时再入总账就会导致人工成本重复记账。Omni-Stack 的项目管理服务（omni-project，端口 8113）保持零 MQ 与零 Outbox 边界，通过轻量 projectId 归集跨模块收支、以管理口径工时快照衡量人力投入，并借助 HMAC 跨服务四层权限裁剪聚合盈利视图，既算清单个项目的真实毛利，又不污染财务法定总账。

## 一、模块边界与行级成员隔离

- 自治数据边界：全表采用 `prj_*` 前缀（数据库 omni_project），不依赖 MQ Outbox，也不引入 @OperLog；
- 行级成员数据权限：启用 ProjectDataPermissionHandler，结合项目成员表自动过滤非授权项目，普通成员仅见参与项目；
- 前后端能力边界：前端提供「项目与工时（概览）」「项目台账与任务」「项目工时」「项目利润」4 个页面；项目成员维护与项目预算管理当前以受控后端 API 形式提供。

![项目台账与 WBS 任务新增弹窗实景：上方维护项目主档，下方拆解选中项目的计划工时任务](../images/zh-CN/project-task-create-dialog.png)

## 二、工时核算的核心设计：管理成本口径（prj_rate_snapshot），绝不污染总账

```mermaid
flowchart LR
    TS["成员填报工时<br/>project / task / workDate / hours"] --> CONFIRM["项目经理确认工时<br/>confirmTimesheet(ratePerHour)"]
    CONFIRM --> SNAP["固化费率快照<br/>prj_rate_snapshot<br/>(voucherId 恒为 null)"]
    PO["采购订单行 / 销售订单行<br/>携带轻量 projectId"] --> FIN["omni-finance<br/>总账收入与费用凭证"]
    EXP["财务项目借支与报销付款<br/>finance:project-finance"] --> FIN
    SNAP --> VIEW["项目盈利看板<br/>管理口径工时 + 总账收支双口径并行"]
    FIN -- "HMAC ProjectProfitDelegation<br/>按 4 层权限裁剪返回" --> VIEW
```

1. 为什么工时确认不自动写总账？ 企业员工的法定人工成本已通过 HR 薪酬三阶段统一计入应付职工薪酬总账科目；项目工时按小时费率核算的是管理会计口径的人力投入成本，用于衡量单个项目毛利与资源利用率。因此 confirmTimesheet 仅在 prj_rate_snapshot 固化当刻费率快照并计算管理成本，不调用财务过账，工时记录的 voucherId 恒为 null；
2. 退回修正闭环：经理核对发现工时错报时可点击退回并附原因，成员修正后重新提交，所有确认与退回动作均携带幂等 actionId。

![项目工时填报弹窗实景：关联项目、WBS 任务、工作日期与实作工时提交经理审核](../images/zh-CN/project-timesheet-confirm-dialog.png)

## 三、跨服务 HMAC 盈利委托（ProjectProfitDelegation）与四层权限裁剪

项目收入与外部成本天然分散在销售、采购与财务服务中，如何在不建跨库外键、又不把财务敏感总账凭证越权泄露给普通项目成员的前提下，一屏看清项目盈亏？

1. 轻量 projectId 归集：采购订单行、销售订单行与财务「项目费控与付款（finance:project-finance）」仅记录轻量外键 projectId，保持各自领域独立演进；
2. HMAC 签名安全委托：查询项目盈利时，omni-project 通过 omni-common-service 提供的 ProjectProfitDelegation 构造带 HMAC 签名的内部委托请求，将当前用户的真实权限集安全透传给 omni-finance 盈利聚合接口；
3. 四层动态权限裁剪：财务侧按调用方实际持有的权限等级（finance:project-profit:read 基础汇总、成本明细权限、voucher:list 总账凭证下钻权限等四层）动态裁剪返回字段与关联总账凭证列表——项目经理可看到毛利汇总与管理口径工时，具备财务明细/凭证权限的核算人员则可进一步下钻核对每一张总账凭证，并在看板显著位置区分“有总账凭证依据的收支”与“尚未过账至总账的管理口径工时成本”。

![项目盈利看板与总账凭证明细下钻实景：按项目与会计期间呈现双口径成本拆解与凭证明细](../images/zh-CN/project-profit-voucher-drilldown.png)

## 延伸阅读

- 同章节上一篇：[6. 往来结算、三单零容差匹配、信控资金池与银税对账](erp-finance-apar-treasury.md)
- 同章节下一篇：[8. 人力资源：账号解耦、隐私收窄与三阶段三指纹薪酬](erp-hr-privacy-payroll.md)
- 配对图文实操：[项目管理图文教程](usage-project.md) · 工程事实：[项目服务事实](../project.md)
