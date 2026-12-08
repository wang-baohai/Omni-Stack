# 库存服务（omni-inventory）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-inventory` / HTTP `8109`（内部治理 `19909`） |
| Java 包 / API 前缀 | `com.omni.inventory` / `/api/inventory` |
| 数据库 / 租户表前缀 | `omni_inventory` / `inv_`（`sys_mq_message` 不受租户拦截） |
| 必选依赖 | `platform`, `auth`, `base`, `master` |
| MQ 能力 | 生产者 `inventory-domain-event`（Transactional Outbox）；消费者对接采购收货、销售预留/出库与制造领料/完工事件 |
| 审计与安全 | 写端点声明 `@PreAuthorize` + `@OperLog`；接入 `XssConfigProvider` SPI；租户隔离 |

## 2. 核心领域模型与不变量

- **仓库与库位参照数据**：`inv_warehouse` 与 `inv_location`，由 `WarehouseController`（`GET/POST/PUT /api/inventory/warehouses` 及 `/locations`）提供受控治理接口与前端独立菜单 `inventory:warehouse`。
- **库存余额与移动加权平均成本**：`inv_balance` 区分可用（`availableQty`）、待检（`pendingQty`）、预留（`reservedQty`）、拒收（`rejectedQty`）及库存金额/加权平均单价；任何余额变动必须伴随不可变流水 `inv_movement`（携带幂等键 `sourceActionId`）。
- **禁止负库存**：出库与预留均通过行级锁与可用量校验防超卖，不允许将可用库存扣减为负数。
- **库存盘点与差异处置**：`inv_stocktake` 记录实盘与账面差异，确认后生成盘点移动流水并发送事件至财务域（`fin_stocktake_pending`）走审批重分类。
- **数值精度**：全部数量、单价、金额字段在数据库使用 `DECIMAL`，JSON 接口以十进制字符串传输。

## 3. 权限与前端入口

- 权限根：`inventory`。
- 前端独立路由页：`inventory:overview`（库存概览）、`inventory:balance`（库存余额）、`inventory:stocktake`（库存盘点）、`inventory:receipt-status`（入库过账状态）、`inventory:warehouse`（仓库与库位，接口权限 `inventory:warehouse:list` / `inventory:warehouse:manage`）。

## 4. 关联文档

- 通用开发规范见 [后端模式](backend-patterns.md) 与 [API 契约](api-contract.md)；MQ 事务发件箱规范见 [MQ 可靠性](mq-reliability.md)。
