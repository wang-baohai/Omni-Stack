# 6. 往来结算、三单零容差匹配、信控资金池与银税对账

总账引擎守住内部账务平衡，往来结算（finance:ap-ar）与资金税务（finance:treasury-tax）则负责承接外部客户、供应商、银行与税务系统的资金流转。本文拆解 omni-finance 的采购零容差三单匹配、三层继承结算规则与客商专属汇率、信控资金池（含方案 A 预收缓冲与 AR 收款取消回滚）、六表行级法人数据权限，以及银企税务对账闭环。

## 一、采购应付：三单零容差匹配与核准重配

企业采购资金流失最常见的漏洞，是供应商发票比实际合格收货量多开几件或单价悄悄上浮，而财务未做比对直接挂账付款。omni-finance 对采购应付发票实施 PO（采购订单）/ GR（合格收货单）/ Invoice（供应商发票）零容差三单匹配：

```mermaid
flowchart LR
    INV["供应商发票录入"] --> MATCH{"三方零容差比对<br/>PO / GR / Invoice 数量与单价"}
    MATCH -- "完全一致" --> AP["冲销收货暂估<br/>生成正式应付 + 总账凭证"]
    MATCH -- "超量或超价" --> EX["打入差异异常队列<br/>fin_invoice_exception (OPEN)"]
    EX -- "填复核依据与原因修正重配" --> MATCH
    AP --> PAY["供应商付款 Flowable 审批<br/>出纳确认支付 → 银行候选流水"]
```

- 触发差异的发票不会静默挂账，而是停留在 fin_invoice_exception 差异队列；财务须填写复核依据编号与更正原因，核对采购行数量与未税单价后执行按原单幂等重配（rematch），匹配通过才清暂估并放行至「供应商付款」走 Flowable 审批出款。

![应付发票三单匹配差异更正与重配弹窗实景：强制录入复核依据、原因并核对采购行数量与单价](../images/zh-CN/finance-invoice-match-rematch-dialog.png)

## 二、客商账期三层继承规则与专属汇率

为了支撑集团化、多法人、多币种精细化结算，omni-finance 在 BP-MDM-2026 中建立了两套结构化参数底座：

1. 三层继承结算规则（fin_partner_settlement_rule）：维护租户级付款条件模板（fin_payment_term，如 NET30、EOM+15），开票计算应收账期与到期日（due_date）时，依次按法人加客商专属规则（PARTNER_ENTITY）、客商默认规则（PARTNER_DEFAULT）到法人或租户默认规则（ENTITY_DEFAULT）三层优先级向下回退；
2. 客商自定义汇率（fin_partner_fx_rate）：为指定法人与客商维护协议汇率，优先于通用多账簿外币汇率（fin_exchange_rate）生效；同时提供客商应收逾期概览，逾期超限直接触发销售 confirmQuote() 的硬拦单防线。

![财务客商与账期汇率页实景：维护付款条件、三层继承结算规则与客商专属汇率](../images/zh-CN/finance-partner-finance.png)

## 三、客商信控资金池、方案 A 预收缓冲与 AR 收款取消回滚

### 1. 资金池结构与 Append-Only 流水
- 专属法人池与集团共享池（`*`）：支持按单个客商或关联客商群组建立资金池（fin_credit_pool），统一管理固定授信额度、押金或担保额度、临时授信额度（走 credit_temp_limit_approval 或 credit_limit 专用审批流）与预收款余额；
- 不可变信控流水（fin_credit_ledger）：所有冻结（SO_FREEZE）、解冻（SO_RETURN_UNFREEZE）、开票占用、核销释放与回滚（RECEIPT_ROLLBACK）均以唯一幂等键 source_action_id Append-Only 落账，绝不覆盖历史快照；
- 双系统定时巡检：配套 XXL-JOB 任务 creditReconciliationJobHandler（跨租户每日信控余额对账与差异记录）和 creditTempLimitExpiryJobHandler（临时额度到期自动回收）。

![客商信控资金池临时额度申请弹窗实景：配置调整类型、增量金额、到期时间与申请原因发起审批](../images/zh-CN/finance-credit-temp-limit-dialog.png)

### 2. 方案 A 预收缓冲口径与收款取消同事务回滚
- 方案 A 口径：prepaid_balance（预收款余额）仅作为信控可用额度缓冲，不直接抵扣 fin_ar_balance.outstanding_amount（应收未清余额）；开票占用时优先冻结/扣减预收并记录 prepaid_occupied，收款核销按比例还原预收，红冲按比例逆向冲正；
- AR 收款取消回滚（POST /api/finance/ar/receipt/{id}/cancel）：误录收款需要作废时，必须在应收往来「收款单」页签发起取消并确认，后端在同一本地事务内完成三件事——回滚应收核销余额、调用 CreditControlService.rollbackOnReceiptCancel 写入 RECEIPT_ROLLBACK 信控流水（预收不足返回 409 阻断）、冲销对应总账凭证。

![应收往来收款单取消与三方回滚确认弹窗实景：同事务回滚 AR 核销、信控占用与总账凭证](../images/zh-CN/finance-ar-receipt-cancel-dialog.png)

### 3. 六表行级与法人数据权限隔离
omni-finance 启用 omni.service.data-scope.enabled: true，由 FinanceDataPermissionHandler + FinanceLegalEntityScopeAspect 对 6 张敏感治理表 实施精细隔离：
- 4 张信控表（fin_credit_pool、fin_credit_ledger、fin_credit_limit_request、fin_credit_reconciliation_log）：按已授权法人加共享池 `*` 过滤（额度申请叠加上报人与组织范围，对账日志经资金池归属继承）；
- 2 张参数表（fin_partner_settlement_rule、fin_partner_fx_rate）：按已授权法人过滤（客商汇率不开放 `*`；账期规则对受限用户只读开放 PARTNER_DEFAULT）；内部开票与过账折算经 FinanceSystemScope 显式切换系统范围并在 finally 恢复快照。

## 四、资金与税务：银行对账单与税务回执闭环

- 银行对账单（BankController）：校验银行账户与客商/法人绑定，导入银行 CSV 对账单批次后与系统收款/付款流水逐笔核对，未匹配项直接作为月结关账阻塞项提示；
- 税务配置与回执（TaxConfigurationController / TaxReceiptController）：已发布税务配置同步至采购与销售只读投影，外部税票回执统一执行核对、批次对账与贷项追回/抵扣过账。

![银行对账单实景：逐笔匹配银行回单流水与系统现金候选流水](../images/zh-CN/finance-bank-statement.png)

## 延伸阅读

- 同章节上一篇：[5. 财务总账：自动过账、不可变凭证、期初切账与月结锁期](erp-auto-posting-closing.md)
- 同章节下一篇：[7. 项目核算：WBS、管理口径工时与 HMAC 四层盈利裁剪](erp-project-profitability.md)
- 配对图文实操：[财务与月结图文教程](usage-finance.md) · 工程事实：[财务服务事实](../finance.md)
