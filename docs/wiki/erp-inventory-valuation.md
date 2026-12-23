# 库存流水与移动加权平均：为什么禁止负库存与直接改余额

本文解析 `omni-inventory` 的**不可变库存流水账本、三物理桶与预留占用隔离、移动加权平均成本核算、归零尾差保护与两阶段盘点审批机制**，说明为什么企业级 ERP 必须禁止负库存和直接覆写库存余额，从根源杜绝账实不符、成本算爆与私自调账风险。

## 一、为什么余额表不是真相：三物理桶 + 预留占用流转全景

很多初学者做库存系统时，第一反应是建一张 `stock(sku_id, qty)` 表，入库就 `qty = qty + 10`，出库就 `qty = qty - 4`，盘点少了 2 个就手工 `UPDATE stock SET qty = 4`。听起来简单极了——直到公司上线第一个月，财务拿来一摞单据追问：“为什么仓库少了 30 万的货，系统里却查不到任何记录？”

在 Omni-Stack 的 `omni-inventory` 里，**库存余额（`inv_stock_balance`）从来不是真相的源头，不可变库存移动流水（`inv_stock_movement`）才是**。每一批货从采购收货、质检放行、销售预留到正式出库或盘点调整，都必须留下带幂等键 `sourceActionId` 的不可变流水：

```mermaid
stateDiagram-v2
    [*] --> 待检区: 采购收货 (pendingQty +6)
    待检区 --> 可用库存: 质检放行 (availableQty +N, 重算加权单价)
    待检区 --> 拒收区: 质检不合格 (rejectedQty +N)
    可用库存 --> 可用内销售预留: 销售订单预留 (reservedQty +4, 自由可用=available-reserved)
    可用内销售预留 --> 正式出库: 扣减 availableQty/reservedQty 并结转成本
    可用库存 --> 盘点调整: 盘盈/盘亏生成不可变流水 → 财务两步审批
```

## 二、为什么严禁“负库存”与“直接改余额”？

::: warning 负库存的隐蔽灾难：移动加权平均成本会瞬间算爆
假设库存被允许扣到 `-5` 件、金额 `-500` 元，随后新入库 `5` 件、单价 `120` 元（总价 `600` 元）。此时数量变成 `0`，但库存总金额却变成了 `+100` 元——**仓库里一件货都没有，账上却凭空多出 100 元库存资产！** 这就是为什么企业级 ERP 必须把“禁止负库存”写成数据库级和业务级双红线。
:::

1. **三物理桶 + 销售预留占用（不混算）**：`inv_stock_balance` 物理上分为 `pendingQty`（待检）、`availableQty`（可用）、`rejectedQty`（拒收）三个互斥物理桶；而 **`reservedQty` 是 `availableQty` 内部的销售订单预留占用**（自由可用量 = `availableQty - reservedQty`，当前仅用于销售预留、不含生产工单预留）。未质检放行的货绝不会被销售或车间抢走；库位（`inv_location`）当前仅作参照数据维护，未落入账实核算维度。
2. **移动加权平均、归零尾差保护与历史重算**：
   - 每次合格入库按 `新单价 = (原库存金额 + 本次入库金额) / (原可用量 + 本次入库量)` 重算并持久化 `avgCost`，出库与领料统一按当刻 `avgCost` 结转成本；
   - 当库存归零出库出现微小数尾差时，允许吸收 `<= 0.01` 的尾差（记入 `omni_inventory_issue_rounding_total{result="absorbed"}`），超限估值异常则拒绝出库并写入 `inv_issue_valuation_exception`，同时支持受控的历史估值重算。
3. **期初建账、乱序质检重试与盘点两阶段闭环**：
   - 存量建账通过 `inv_opening_batch` 经财务统一期初接口落地；
   - 采购乱序质检事件先落 `waiting_receipt`，由系统任务 `warehouseReceiptRetryHandler` 自动接续入库；
   - 盘点支持按仓/批次切片，确认后生成不可变盘点流水并推财务待处理子账（`fin_stocktake_pending`），再经财务发起 `erp-stocktake-resolution` 专用审批流生成重分类次证，杜绝私自调账。

## 三、实景验证入口

查看真实环境中的余额卡片、入库过账追溯与盘点操作截图，请阅读 [仓储与库存管理图文教程](usage-inventory.md) 与 [库存工程事实](../inventory.md)。
