# 2. 销售履约（O2C）、下单四重防线与客商信控联动

在全栈 ERP 中，销售服务（omni-sales，端口 8111）处在客户商机（CRM）、主数据中心（Master）、仓储库存（Inventory）与财务信控应收（Finance）四方交汇的位置。如果防线设计不严，就容易出现向黑名单客户发货、超授信放货、负库存出库或应收账找不到归属客商等问题。本文拆解 omni-sales 的零 Outbox 同步协同边界、创建报价阶段的 409 映射前置校验、确认下单四重防线，以及信控冻结、回滚补偿与销退解冻机制。

## 一、为什么 omni-sales 选择“零 Outbox 发送 + 全同步守卫”

与库存服务不同，omni-sales 不向 MQ 发送任何业务 Outbox 事件（仅消费 3 类上游只读投影，如税务配置快照 erp_tax_configuration_projection）。原因在于销售生命周期的每一个关键动作都需要当场获得确定性的放行或拒绝结果：

```mermaid
sequenceDiagram
    participant UI as 销售内勤 / 经理
    participant SAL as omni-sales (8111)
    participant MDM as omni-master (8108)
    participant FIN as omni-finance (8110)
    participant INV as omni-inventory (8109)

    UI->>SAL: 1. createQuote() 新建含税报价
    SAL->>MDM: 同步查 CRM 客户 ACTIVE 客商映射
    alt 缺少映射
        MDM-->>SAL: 空映射
        SAL-->>UI: 409 MASTER_MAPPING_MISSING:CRM:CUSTOMER:{id}
    else 映射有效
        SAL-->>UI: 生成含税率快照的报价草稿
    end

    UI->>SAL: 2. confirmQuote() 确认下单（四重防线）
    SAL->>MDM: 守卫 1-2：法人权限 + 客商未拉黑/已激活/法人已绑定
    SAL->>FIN: 守卫 3-4：逾期应收硬拦截 + SO_FREEZE 信控同步冻结
    SAL->>SAL: 本地事务落盘 sal_order (credit_frozen=1)<br/>注册 TransactionSynchronization 回滚补偿解冻

    UI->>SAL: 3. reserve / deliver / returnGoods
    SAL->>INV: 同步调库存预留、出库交付或退货入库
    INV-->>FIN: Outbox 异步推送存货成本凭证
    SAL->>FIN: 仅 returnGoods 触发 SO_RETURN_UNFREEZE 解冻信控
    FIN->>SAL: 财务侧主动拉取履约单开具应收发票
```

## 二、创建报价（createQuote）：含税快照与 409 映射前置拦截

### 1. 含税报价与可选 projectId
创建报价单时，系统从本地只读投影 erp_tax_configuration_projection 拉取当前法人与币种已批准发布的销项税率配置并冻结至报价行（taxSnapshot），确保后续税率调版不倒改历史已报价单据；同时支持在行级关联可选项目 projectId，供项目盈利看板跨模块归集收入。

![新建含税销售报价单弹窗实景：录入商机 ID、法人、币种、SKU、项目与税务配置](../images/zh-CN/sales-quote-create-dialog.png)

### 2. 为什么在 createQuote（而非转单）阶段就拦截 409？
当 CRM 新建客户尚未完成异步主数据同步，或历史客户缺少 ACTIVE 交易伙伴映射时，SalesOrderServiceImpl.createQuote() 会立即拦截并返回业务码 409 与结构化诊断前缀 `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<customerId>`，避免销售跑完报价审批流程后，到转单阶段才发现缺少客商主档。前往 /admin/master/source-mapping 补齐映射后重新提交即可恢复。

![创建报价缺少客户主数据映射的 409 拦截实景：服务端拒绝写入并返回可追踪排障码](../images/zh-CN/sales-quote-409-mapping-guide.png)

## 三、确认下单（confirmQuote）的四重强防线与事务补偿

点击「确认下单」时，omni-sales 按严格顺序执行四重防线，任一环节失败立即 Fail-Closed 阻断：

1. 法人访问权限守卫：强校验当前操作人具备目标法人的操作授权（无试点绕过）；
2. 客商准入与法人绑定守卫：同步调用 omni-master，确认客商未进入正交黑名单、审批已激活、业务态活跃且已在目标法人建立有效绑定（md_partner_legal_entity）；
3. 逾期应收硬拦截：同步调用 omni-finance，核查该客商在目标法人下是否存在触发拦单策略的逾期应收余额；
4. 信控资金池同步冻结与回滚补偿：
   - 对非内部客商（isInternal != 1，我方法人自动同步的 `INT-*` 内部客商豁免外部信控），以确定性幂等键 SO_FREEZE:Q{quoteId}:{confirmRequestId} 同步调用 omni-finance 冻结授信额度，并在 sal_order 标记 credit_frozen = 1；
   - 分布式一致性兜底：注册 Spring TransactionSynchronization.afterCompletion(STATUS_ROLLED_BACK) 回调——一旦 omni-sales 本地数据库提交失败回滚，立即触发补偿解冻释放已占用的信控额度，防止产生“幽灵冻结”。

## 四、履约出库、客户销退与未结订单期初导入

订单确认后进入履约阶段，每一笔交付与退货都携带幂等动作键 actionId，并在页面下钻清晰呈现履约流水与库存过账回执（StockPostingResults）：

![销售订单详情下钻实景：展示订单行、出库/销退入口及关联库存移动过账回执](../images/zh-CN/sales-order-detail-drawer.png)

- 库存预留（reserve）绝不解冻信控：预留只是在 omni-inventory 的可用库存内部划拨 reservedQty 占用，不改变客户欠款敞口；
- 出库交付（deliver）：同步扣减可用库存并由库存侧异步发 Outbox 通知财务结转销售成本；销售应收开票由财务「应收往来」主动拉单完成；
- 客户销退（returnGoods）：必须引用原已过账的 deliverActionId，先同步退货入库，再针对 credit_frozen == 1 的订单以 SO_RETURN_UNFREEZE:{orderId}:{actionId} 精准释放对应信控额度；

![客户销退弹窗实景：强制关联原出库动作 ID 以保障库存退回与信控解冻防重](../images/zh-CN/sales-order-return-dialog.png)

- 未结销售订单期初导入：支持通过 POST /api/sales/order/opening（需 sales:order:opening 权限）批量导入上线前未结订单，纳入财务四维期初切账核对。

## 延伸阅读

- 同章节上一篇：[1. ERP 全景地图与七服务协作边界](erp-architecture-panorama.md)
- 同章节下一篇：[3. 库存流水账本、三物理桶与移动加权计价](erp-inventory-valuation.md)
- 配对图文实操：[销售管理图文教程](usage-sales.md) · 工程事实：[销售服务事实](../sales.md)
