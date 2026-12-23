# ERP 跨模块业财全景：七个服务、三条协作路径与各自的证据边界

> 本文是架构导读，不是当前链路已端到端运行或完成业务验收的证明。当前事实见 [主数据](usage-master.md)、[库存](usage-inventory.md)、[销售](usage-sales.md)、[制造](usage-manufacturing.md)、[财务](usage-finance.md)、[项目](usage-project.md)、[人力](usage-hr.md) 和 [核心流程](../core-flows.md)；未核实的旧链路不在这里补成事实。

## 一、七个服务各自拥有数据

| 服务 | 数据库 | 当前实现边界 |
|---|---|---|
| `omni-master` | `omni_master` | 统一客商、SKU、法人、来源映射、伙伴治理与事件；[事实](../master.md) |
| `omni-inventory` | `omni_inventory` | 收发存、预留/发放、退料、调拨、盘点等内部接口与库存变化事件；[事实](../inventory.md) |
| `omni-finance` | `omni_finance` | 凭证、往来、结算、关账、自动过账结果与财务事件；[事实](../finance.md) |
| `omni-sales` | `omni_sales` | 报价、订单、预留/交付/退货履约与结果消费；[事实](../sales.md) |
| `omni-manufacturing` | `omni_manufacturing` | 生产制造单据与执行；catalog 当前未登记其执行器 appName、业务 handler 或 MQ producer/consumer；[事实](../manufacturing.md) |
| `omni-project` | `omni_project` | 项目与任务，财务委派与权限边界；[事实](../project.md) |
| `omni-hr` | `omni_hr` | 人力与薪酬基础，消费 Workflow 事件；catalog 当前未登记其业务 MQ producer；[事实](../hr.md) |

上述链接指向中文事实源，生成裁剪工程时由 CLI 按所选模块移除相应行或降级为文字。裁剪后的业务事实只以该工程实际保留的模块为准。

七个数据库由 [MigrationTargetCatalog](../../omni-backend/omni-db-migrator/src/main/java/com/omni/dbmigrator/migration/MigrationTargetCatalog.java) 管理。每个服务只在自己的数据库内拥有本地事务；没有证据表明跨库调用共享同一事务或由某个唯一幂等键保证全部步骤只执行一次。

## 二、先看可验证的三条边界

```mermaid
flowchart LR
    CRM["CRM 客户事件"] --> INBOX["MasterSourceSyncConsumer<br/>md_sync_inbox"]
    INBOX --> MDM["omni-master<br/>importSources"]
    MDM --> OUT["伙伴事件 Outbox"]
    INV["库存预留/发放/退货"] -->|内部调用| INVDB["omni_inventory<br/>本地库存事务"]
    INVDB --> EVT["inventory.stock-movement.confirmed.v1<br/>inventory.supplier-return.confirmed.v1"]
    EVT --> FIN["FinanceStockMovementConsumer<br/>FinanceSupplierReturnConsumer"]
    FIN --> RESULT["finance.posting.result.v1"]
```

1. **主数据收敛**：`MasterSourceSyncServiceImpl.syncSourceEvent` 在本地事务中设置服务身份，先写 `md_sync_inbox`（`(tenant_id,event_id)` 唯一），再由 `importSources` 建档或转人工复核；重复键跳过，异常回滚后在 `finally` 清理身份。入站失败与业务拒绝不是同一种结果。
2. **库存到财务**：Inventory 的库存变动/供应商退货事件由 Finance 的消费者处理，Finance 发布过账结果；不是 CRM 直接调用 Finance 生成应收。事件名、信封、幂等 Inbox 与失败重试须按对应领域源码和测试核对。
3. **主数据到下游**：`MasterDomainEventPublisher` 在业务本地事务写入 Outbox，`mqRelayHandler` 异步发送，至少一次投递不等于下游已经完成；销售/财务等各自消费与重试，缺映射时行为按领域入口区分。

## 三、四个容易误写的点

| 误区 | 应怎样描述 |
|---|---|
| 所有 JSON 数值都是字符串 | 财务及资产的部分金额字段明确要求十进制字符串，不能推广到所有数量、普通 ID 或所有接口。请求 DTO、数据库类型与序列化规则逐项核对。 |
| 所有跨域写入一律 Outbox | 有同步内部调用，也有 Outbox、领域事件及结果事件；是否入队、是否投递、是否消费、是否记账分别有状态。Outbox 使用本地事务保证入队原子性，不保证提交即送达。 |
| 库存和凭证都可随意修改 | 流水/已过账凭证的不可变性和红冲、盘点差异、取消/恢复有各自状态机；财务本期修复限六张数据权限表，不能扩成全部表已受保护。 |
| `sourceActionId` 是通用万能键 | 具体幂等键、Inbox 唯一约束、租户与聚合归属由领域实现；不能用同一名称描述所有调用，也不能宣称重放百次在所有异常和并发下完全一致。 |

## 四、按主题继续读

- [自动过账与月结](erp-auto-posting-closing.md)：先分清业务事件、过账结果、凭证和异常重放，财务能力范围以 [财务事实](../finance.md) 为准；裁剪工程未交付该模块时不代表包含这些能力。
- [库存计价](erp-inventory-valuation.md)：区分库存数量/金额的记账边界与已验证行为，不能从设计愿景推导出精确成本算法已覆盖所有场景。
- [制造、项目与人力](erp-mfg-project-hr-integration.md)：分清通用财务归集能力与当前领域已实现的集成入口；无 producer 的模块不能画成正在发事件。
- 操作入口见 [主数据](usage-master.md)、[销售](usage-sales.md)、[库存](usage-inventory.md)、[制造](usage-manufacturing.md)、[财务](usage-finance.md)；教程截图与菜单存在不等于全链路验收。
