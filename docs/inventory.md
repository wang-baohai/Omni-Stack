# 库存服务（omni-inventory）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-inventory` / HTTP `8109`（内部治理 `19909`） |
| XXL-JOB 执行器 | `omni-inventory` / `9909`（含 `mqRelayHandler` 与 `warehouseReceiptRetryHandler` 2 个系统任务） |
| Java 包 / API 前缀 | `com.omni.inventory` / `/api/inventory` |
| 数据库 / 租户表前缀 | `omni_inventory` / `inv_`（`sys_mq_message` 不受租户拦截） |
| 必选依赖 | `platform`, `auth`, `base`, `master` |
| MQ 与同步调用边界 | **不存在 `inventory-domain-event` 主题**。真实 Outbox 发布主题为 `inventory-stock-movement-event`（驱动财务自动凭证与采购过账回执）与 `inventory-supplier-return-event`（驱动采购退货回执）；MQ 消费者仅 2 个（采购收货/质检与采购退货）。**销售预留/出库/销退与制造领料/完工入库全部通过同步 HTTP Feign 交互，不走 MQ** |
| 审计与安全 | 写端点声明 `@PreAuthorize` + `@OperLog`；接入 `XssConfigProvider` SPI；启用 `TenantLine`（`inv_*`），**`omni.service.data-scope.enabled=false`**（无行级数据权限拦截） |

## 2. 核心领域模型与不变量

- **仓库与库位参照数据**：`inv_warehouse` 与 `inv_location`，由 `WarehouseController`（`GET/POST/PUT /api/inventory/warehouses` 及 `/locations`）维护；**库位当前仅作为参照主数据维护，尚未落入账实库存余额与出入库核算维度**。
- **库存余额与移动加权平均成本**：核心表为 **`inv_stock_balance`** 与不可变流水表 **`inv_stock_movement`**（携带幂等键 `sourceActionId`）。余额包含 3 个物理数量桶——可用（`availableQty`）、待检（`pendingQty`）、拒收（`rejectedQty`）——以及库存金额与加权平均单价；**`reservedQty` 不是独立的第四物理桶，而是 `availableQty` 内部的销售订单预留占用**（自由可用量 = `availableQty - reservedQty`，当前无生产工单预留）。
- **禁止负库存与归零出库尾差保护**：出库与预留经行级锁与可用量校验严禁负库存；当库存归零出库出现微小数尾差时，允许吸收 `<= 0.01` 的尾差并计入 `omni_inventory_issue_rounding_total{result="absorbed"}`，超限或异常估值拒绝出库并登记至 `inv_issue_valuation_exception`，同时支持受控的历史估值重算。
- **库存期初导入**：通过 `inv_opening_batch` 及内部入口 `/api/internal/inventory/openings` 承接财务驱动的库存期初建账与控制核对。
- **库存盘点两阶段闭环**：`inv_stocktake` 支持按仓/批次切片盘点，确认盘盈/盘亏后立即生成盘点流水并推财务待处理子账（`fin_stocktake_pending`），后续由财务发起 `erp-stocktake-resolution` 专用审批流完成重分类次证。
- **乱序质检自动重试**：`warehouseReceiptRetryHandler` 定时扫描处于 `waiting_receipt` 的乱序质检事件并自动接续入库，状态通过 `omni_inbox_operations_total{destination="inventory-warehouse-receipt"}` 观测。
- **数值精度**：全部数量、单价、金额字段数据库使用 `DECIMAL`，JSON 接口以十进制字符串传输。

## 3. 权限与前端入口

- 权限根：`inventory`。
- 前端独立路由页：`inventory:overview`（库存概览）、`inventory:balance`（库存余额）、`inventory:stocktake`（库存盘点）、`inventory:receipt-status`（入库过账状态）、`inventory:warehouse`（仓库与库位，接口权限 `inventory:warehouse:list` / `inventory:warehouse:manage`）。

## 4. 关联文档

- 计价算法与两步盘点见 [库存多桶计价与盘点闭环](wiki/erp-inventory-valuation.md)；日常界面操作见 [库存管理使用教程](wiki/usage-inventory.md)；MQ 事务发件箱规范见 [MQ 可靠性](mq-reliability.md)。
