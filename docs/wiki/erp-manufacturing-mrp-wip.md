# 4. 制造执行：MRP 净缺口、工单流转与 WIP 成本

制造执行服务（omni-manufacturing，端口 8112）负责衔接销售需求、采购在途、车间库存消耗与财务在制品（WIP）成本。为了保证领料不超扣、完工入库不重复核算、报工计提人工费不丢账，omni-manufacturing 全部 17 张业务表统一使用 `manufacturing_*` 前缀，不启用 MQ、Outbox 或 @OperLog，所有跨服务协作均走确定性的同步 OpenFeign 调用。

## 一、从工作中心费率到 MRP 物料需求计划

```mermaid
flowchart LR
    RATE["1. 工作中心费率<br/>manufacturing_work_center_rate<br/>小时费率 + 审批凭据"] --> MRP["2. MRP 净需求运算<br/>销售需求 - 可用库存 - 采购在途"]
    MRP -- "在途料缺 SKU 映射" --> FALL["退化按 (materialCode, unit) 兜底<br/>返回非持久化黄色告警"]
    MRP --> WO["3. 生产工单全生命周期<br/>下达 → 领料 → 分钟报工 → 独立质检 → 完工"]
    WO -- "同步 Feign 领料/完工" --> INV["omni-inventory<br/>存货收发与成本凭证"]
    WO -- "同步 Feign 报工/报废" --> FIN["omni-finance<br/>回写 OPERATION/SCRAP voucherId"]
```

### 1. 基础工程数据与前后端边界
- 后端完整维护多版本物料清单（BOM）、工艺路线与工作中心人工/制造费率（manufacturing_work_center_rate，记录 ratePerHour 与 rateApprovalRef，修改费率仅影响新报工，绝不倒算历史已完工工单）；
- 界面边界说明：当前前端提供制造概览、工作中心费率、生产计划（MRP）、生产工单与工单成本与追溯 5 个管理页；BOM 维护与工单退料当前以受控后端 API 形式提供。

### 2. MRP 净缺口运算与未映射物料兜底告警
运行 MRP 计划时，ManufacturingPlanServiceImpl 汇总目标需求窗口内的销售订单需求、现存可用库存与采购在途供给（调用 omni-procurement InternalOpenSupplyController），输出自制工单建议（MAKE）与采购补货建议（BUY）：
- 不中断全厂排产的兜底哲学：若某条在途采购订单里的物料尚未在 omni-master 建立 SKU 映射，系统不会跳过该条在途供给（以免误判缺料重复采购），而是退化按 (materialCode, unit) 兜底匹配，同时打 log.warn 并在当次响应返回 unmappedSupplyWarnings 清单供前端顶部黄色告警提示（该告警不落库，补齐映射后重跑即消除）。

![MRP 计划建议展开与运行参数弹窗实景：按法人、仓库与需求窗口运算自制与补货建议](../images/zh-CN/manufacturing-mrp-unmapped-warning.png)

## 二、生产工单执行、分钟报工与独立质检职责分离

生产工单从下达（RELEASE）开始，依次经历领料（ISSUE）、工序报工（CONFIRM_OPERATION）和质检判定（QC），最终办理完工入库（COMPLETE）：

1. 领料出库：同步调用 omni-inventory 扣减原料库存，按出库当刻的移动加权平均单价归集工单材料成本，并记录原料批次号供后续质量追溯；

![生产工单领料出库弹窗实景：指定仓库、业务日期、组件 SKU、领料量与原料批次](../images/zh-CN/manufacturing-wo-issue-dialog.png)

2. 工序报工（工时单位为分钟）：车间按分钟录入工序实作工时（confirmedMinutes），后端自动按工作中心生效小时费率折算计提人工与制造费用，并同步过账至 omni-finance；

![生产工单工序报工弹窗实景：按分钟录入实作工时计提人工与制造费用](../images/zh-CN/manufacturing-wo-report-minutes-dialog.png)

3. 独立制造质检（SoD 职责分离）：支持通过环境变量 OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID 开启试点租户的独立质检守卫——开启后强制校验质检判定人与工单操作人分离，同人自审（same_actor）或身份未核实（actor_unverified）直接拒绝，并上报指标 omni_manufacturing_quality_decisions_total；
4. 成品完工入库与批次血缘追溯：质检合格后同步调用 omni-inventory 办理成品入库，建立“成品批次 ← 原料 SKU 与批次”的完整血缘记录，便于召回与质量复盘。

![生产工单批次血缘追溯弹窗实景：反查成品批次 FG-TRACE2 所消耗的原料 SKU 与组件批次](../images/zh-CN/manufacturing-wo-trace-dialog.png)

## 三、WIP 双口径归集与 voucherId 精确适用范围

理解制造工单成本与财务总账对账时，务必分清 4 类成本事件的过账主体与 voucherId 回写口径：

| 成本事件类型 | 业务动作 | 财务总账过账主体 | 工单成本表 voucherId |
|---|---|---|---|
| MATERIAL | 工单发料/领料 | 由 omni-inventory 经库存移动 Outbox 过账 | 恒为 null（见库存凭证） |
| OPERATION | 工序分钟报工 | 由 omni-manufacturing 同步调 omni-finance 过账 | 实时回写总账凭证号 |
| SCRAP | 生产报废核销 | 由 omni-manufacturing 同步调 omni-finance 过账 | 实时回写总账凭证号 |
| COMPLETION | 成品完工入库 | 由 omni-inventory 经库存移动 Outbox 过账 | 恒为 null（见库存凭证） |

- 当 OPERATION 或 SCRAP 财务同步过账失败时，系统阻塞当前状态推进并留痕待恢复，绝不产生“工单已完工但人工/报废费用未入账”的悬空账；
- 前端「工单成本与追溯」页中的 voucherId 以纯文本展示供总账检索对账，不提供直接点击跳转。

![工单成本与 WIP 追溯页实景：展示材料/人工归集明细、已分配成本、期末在制与凭证号](../images/zh-CN/manufacturing-cost.png)

## 延伸阅读

- 同章节上一篇：[3. 库存流水账本、三物理桶与移动加权计价](erp-inventory-valuation.md)
- 同章节下一篇：[5. 财务总账：自动过账、不可变凭证、期初切账与月结锁期](erp-auto-posting-closing.md)
- 配对图文实操：[制造执行图文教程](usage-manufacturing.md) · 工程事实：[制造服务事实](../manufacturing.md)
