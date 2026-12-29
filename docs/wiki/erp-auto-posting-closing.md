# 5. 财务总账：自动过账、不可变凭证、期初切账与月结锁期

传统财务在月底集中加班对账，根源往往在于业务单据和总账凭证相互脱节：仓库发了货财务不知情、事后直接改凭证破坏审计线索，或者月结出表后仍有迟到单据改写历史利润。Omni-Stack 的财务服务（omni-finance，端口 8110）围绕总账核算建立了五重会计内控：由业务单据驱动自动过账，过账后凭证不可变且禁止对 7 类受控子账凭证直接冲销，异常单据进入队列支持按原键幂等重放，四维期初切账激活后以 HTTP 423 锁定水位，月结前强制完成子账与总账对账再锁期出表。

## 一、单据驱动自动过账引擎全景

绝大多数总账凭证不需要人工手工敲录，而是由采购、库存、制造、项目、人力等上游事件或受控同步调用携带唯一幂等键 sourceActionId，进入 LedgerPostingServiceImpl 过账规则引擎自动“生长”出来：

```mermaid
flowchart LR
    EV["业务单据事件 / 同步触发<br/>唯一幂等键 sourceActionId"] --> RULE["LedgerPostingServiceImpl<br/>校验规则版本、期初切账态与期间"]
    RULE -- "期间开放且借贷平衡" --> POST["落盘不可变凭证<br/>fin_voucher (POSTED)"]
    RULE -- "缺科目 / 缺汇率 / 锁期" --> EX["写入过账异常队列<br/>fin_posting_exception"]
    EX -- "补齐配置后原键重放" --> RULE
    POST -- "手工凭证纠错" --> REV["红字冲销<br/>7 类受控子账禁总账直冲"]
    POST --> CLOSE["月结前子账总账对账<br/>阻塞项清零 → 试算锁期出表"]
```

## 二、五大总账核心内控机制

### 1. 不可变凭证与 7 类受控子账凭证禁直冲规则
- 凭证一旦进入 POSTED 状态，强制满足 totalDebit == totalCredit，且严禁任何 UPDATE 或物理删除；
- 普通手工凭证纠错通过 /api/finance/voucher/{id}/reverse 生成反向红字凭证；
- 关键防线（7 类受控子账禁直冲）：由应付发票、应收/收款、盘点暂挂/处置、工资计提/付款、银行对账、税务过账、期初切账这 7 类受控子账流程自动生成的总账凭证，严禁在总账端裸调冲销，必须回到原业务子账执行取消或红冲（如 AR 收款取消），彻底防止“总账冲了、子账还挂着未清余额”的账表撕裂。

![总账凭证管理与红字冲销弹窗实景：按期间与来源域查询不可变凭证并执行受控红冲](../images/zh-CN/finance-voucher-reverse-guard.png)

### 2. 过账异常队列与幂等原键重放
当上游业务单据到达财务时，若恰好缺少映射科目、外币汇率未登记、账簿期初尚未激活或对应会计期间已关账，系统绝不静默丢账，也绝不把上游业务无限回滚卡死，而是将完整载荷、错误码与重试次数隔离写入 fin_posting_exception；财务补齐配置或调整至下一开放期间后，点击「重试」即可按原 sourceActionId 幂等重放生成凭证。

![过账异常队列实景：记录失败来源域、错误原因、重试次数与一键幂等重放入口](../images/zh-CN/finance-posting-exception.png)

### 3. 四维期初开账与切账冻结（HTTP 423）
企业从旧系统切换到 Omni-Stack 上线时，最怕“边跑业务边改期初”导致基准水位漂移。OpeningCutoverController 统一管控四维期初：
1. 库存期初（联动 omni-inventory inv_opening_batch）；
2. 往来期初（客户 AR 与供应商 AP 未清余额）；
3. 固定资产期初（联动 omni-asset 实物资产卡片核对）；
4. 未结采销订单期初（联动 omni-procurement 与 omni-sales）。

四维数据全部录入并执行 verify 试算平衡校验通过后，调用 activate 激活切账并永久锁定该账簿的期初水位——此后任何企图篡改已激活期初的写操作一律返回 HTTP 423（Locked） 硬拒绝。

### 4. 盘点差异两阶段审批重分类
库存盘点确认后仅生成盘点暂挂首证落入 fin_stocktake_pending，财务必须在「盘点差异核算」发起 erp-stocktake-resolution 专用受控流程，经 ERP_STOCKTAKE_APPROVER 审批通过后才生成重分类次证结转损益，把仓储盘亏与财务损益核算严密隔离。

![盘点差异核算实景：承接库存盘点暂挂子账并驱动专用审批流重分类结转](../images/zh-CN/finance-stocktake-accounting.png)

### 5. 月结前“子账总账对账”与锁期快照
月底关账前，系统强制执行阻塞项校验（存在未匹配银行流水、未清过账异常或未决盘点暂挂时拒绝关账）；全部阻塞项清零后执行期末关账，生成不可变试算平衡与三大财务报表快照并锁定期间，任何迟到业务事件均自动落入异常队列转下期处理。

![期末关账与财务报表实景：一站式完成试算平衡、报表出表、子账对账与月结锁期](../images/zh-CN/finance-closing-statements.png)

> 架构范围说明：多账簿（MultiLedgerController）、预算控制（BudgetController）与财务固定资产折旧（FixedAssetController）后端 API 已就绪，当前前端核心聚焦 17 个高频治理与核算页，按需逐步开放独立界面。

## 延伸阅读

- 同章节上一篇：[4. 制造执行：MRP 净缺口、工单流转与 WIP 成本](erp-manufacturing-mrp-wip.md)
- 同章节下一篇：[6. 往来结算、三单零容差匹配、信控资金池与银税对账](erp-finance-apar-treasury.md)
- 配对图文实操：[财务与月结图文教程](usage-finance.md) · 工程事实：[财务服务事实](../finance.md)
