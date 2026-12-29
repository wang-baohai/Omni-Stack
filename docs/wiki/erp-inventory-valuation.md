# 3. 库存流水账本、三物理桶与移动加权计价

不少库存系统在起步阶段只建一张 stock(sku_id, qty) 余额表：入库加数、出库减数、盘点少了就直接改写实盘值。这种做法上线初期看似省事，但一旦到了月末对账，仓库少了货却查不到任何流转凭证，财务成本也无从核实。

Omni-Stack 的库存服务（omni-inventory，端口 8109）通过五项机制解决账实不符与成本失真问题：以不可变库存移动流水账本（inv_stock_movement）作为审计真相，将余额划分为三个互斥物理桶并单列销售预留占用，按移动加权平均法实时计价，为归零出库设置微小尾差吸收保护，并以两阶段盘点审批隔离仓库实盘与财务损益结转。

## 一、为什么余额表不是真相：三物理桶与预留占用流转全景

在 omni-inventory 中，库存余额表（inv_stock_balance）是实时投影，不可变移动流水表（inv_stock_movement）才是审计真相。每一笔收货、质检放行、拒收、销售预留、出库交付、制造领料、完工入库或盘点调整，都必须生成携带唯一幂等键 sourceActionId 的流水记录：

```mermaid
stateDiagram-v2
    [*] --> 待检桶_pendingQty: 采购收货入待检
    待检桶_pendingQty --> 可用桶_availableQty: 质检放行 (重算 avgCost)
    待检桶_pendingQty --> 拒收桶_rejectedQty: 质检不合格转拒收
    可用桶_availableQty --> 可用内销售预留_reservedQty: 销售订单预留 (自由可用 = available - reserved)
    可用内销售预留_reservedQty --> 正式出库: 扣减 availableQty & reservedQty<br/>按当刻 avgCost 结转成本
    可用桶_availableQty --> 制造领料出库: 同步 Feign 扣减 (严禁负库存)
    可用桶_availableQty --> 盘点调整流水: 盘盈/盘亏生成不可变流水 → 推财务两步审批
```

### 容易混淆的两条边界

1. 三物理桶 + 销售预留占用（不混算）：inv_stock_balance 的三个互斥物理桶是 pendingQty（待检）、availableQty（可用）与 rejectedQty（拒收）；reservedQty 不是第四物理桶，而是 availableQty 内部的销售订单预留占用（自由可用量 = availableQty - reservedQty，当前不包含生产工单预留）。
2. 仓库与库位的现行治理边界：物理仓库（inv_warehouse）与下属库位（inv_location）已提供独立参照数据治理页面，但库位当前仅作为参照主数据维护，尚未落入账实库存余额与出入库核算维度。

![仓库与库位治理及新建仓库弹窗实景](../images/zh-CN/inventory-warehouse-create-dialog.png)

## 二、为什么严禁负库存与直接改余额？

::: warning 负库存的隐蔽灾难：移动加权平均成本会瞬间算爆
假设库存被允许扣到 -5 件、金额 -500 元，随后新入库 5 件、单价 120 元（总价 600 元）。此时数量变成 0，但库存总金额却变成了 +100 元——仓库里一件货都没有，账上却凭空多出 100 元库存资产！ 这就是企业级 ERP 必须把“禁止负库存”写成行级锁与业务双红线的根本原因。
:::

### 移动加权平均、归零尾差吸收与历史重算

- 入库重算公式：每次合格入库瞬间按 新单价 = (原库存金额 + 本次入库金额) / (原可用量 + 本次入库量) 更新 avgCost，所有数量、单价、金额字段数据库使用 DECIMAL，JSON 接口以十进制字符串传输。
- 归零出库尾差保护（不超过 0.01）：多笔分次出库因小数舍入，在最后一笔将数量扣归零时可能残留几厘尾差。系统允许自动吸收不超过 0.01 的微小尾差，并同步上报指标 omni_inventory_issue_rounding_total{result="absorbed"}；若尾差超限或出现估值异常，则拒绝出库并写入 inv_issue_valuation_exception 异常表，同时支持受控的历史估值重算。

![实时库存余额与移动加权平均成本实景](../images/zh-CN/inventory-balance-avg-cost.png)

## 三、乱序质检自动接续、期初建账与两阶段盘点闭环

### 1. 采购乱序质检重试（warehouseReceiptRetryHandler）
在分布式异步环境下，采购“质检通过”事件偶尔会先于“收货入库”事件到达库存服务。系统不会直接丢弃或报死信，而是将其安全落入 waiting_receipt 态，由 omni-inventory 的 XXL-JOB 系统任务 warehouseReceiptRetryHandler（端口 9909）定期扫描并在收货落地后自动接续放行入库，全过程可通过指标 omni_inbox_operations_total{destination="inventory-warehouse-receipt"} 观测。

### 2. 财务驱动的存量库存期初
上线前的存量盘点期初不通过手工直接改表写入，而是经财务统一期初接口调用 /api/internal/inventory/openings 写入 inv_opening_batch，与财务总账期初水位严格对齐。

### 3. 盘点差异两阶段审批闭环
仓库实盘发现盘盈/盘亏时，在「库存盘点」页录入实盘数量与原因：
1. 阶段一（库存确认）：立即生成不可变盘点移动流水（inv_stock_movement），并经 Outbox 主题 inventory-stock-movement-event 推送至 omni-finance 生成待处理暂挂凭证（落入 fin_stocktake_pending）；
2. 阶段二（财务审批重分类）：财务在「盘点差异核算」发起 erp-stocktake-resolution 专用审批流，经 ERP_STOCKTAKE_APPROVER 核准后生成重分类次证结清待处理余额，彻底杜绝库管私自抹平短缺。

![库存盘点录入弹窗实景：录入实盘数量、来源单据号与差异原因以生成不可变流水](../images/zh-CN/inventory-stocktake-dialog.png)

![库存盘点结果追踪实景：展示账面/实盘/差异数量、调整金额与关联不可变移动流水号](../images/zh-CN/inventory-stocktake-result.png)

## 延伸阅读

- 同章节上一篇：[2. 销售履约（O2C）、下单四重防线与客商信控联动](erp-sales-o2c-credit.md)
- 同章节下一篇：[4. 制造执行：MRP 净缺口、工单流转与 WIP 成本](erp-manufacturing-mrp-wip.md)
- 配对图文实操：[仓储与库存管理图文教程](usage-inventory.md) · 工程事实：[库存服务事实](../inventory.md)
