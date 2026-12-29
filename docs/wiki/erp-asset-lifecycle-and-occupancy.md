# 固定资产全生命周期、原子占位与四层架构

公司花几百万买回来的服务器、笔记本和生产设备，如果只停留在采购收货单和 Excel 表格里，很快就会出现“谁领走了查不到、一台设备同时被提交了调拨和报废、财务账面还有残值但实物早已消失”的资产黑洞。

本文作为 **ERP 专题（WIKI-14）** 中资产管理域的深度架构篇，按 **L1–L7** 全面拆解 `omni-asset`（8107）如何做到 **采购收货自动建卡（双重幂等）**、**管理视图与本人使用双归属分离**、以及 **调拨/处置共享原子占位防并发冲突**。

---

## 一、L1–L3 概念定位、资产全生命周期与核心设计哲学

### 1.1 一台资产的完整生命轨迹

```mermaid
stateDiagram-v2
    [*] --> IN_STOCK : 采购合格收货建卡 / 实物期初导入 / 手工建卡
    IN_STOCK --> PENDING_ACCEPT : 管理员分配给使用人
    PENDING_ACCEPT --> IN_USE : 使用人确认领用 (current_user_id)
    PENDING_ACCEPT --> IN_STOCK : 撤回分配 / 退回
    IN_USE --> IN_STOCK : 使用人发起退还并验收归库
    IN_STOCK --> TRANSFERRING : 发起调拨审批 (原子占位 active_operation)
    IN_USE --> TRANSFERRING : 发起调拨审批 (原子占位 active_operation)
    TRANSFERRING --> IN_STOCK : 审批通过完成调拨 / 或驳回取消恢复 previous_asset_status
    TRANSFERRING --> IN_USE : 审批通过(带使用人) / 或驳回取消恢复 previous_asset_status
    IN_STOCK --> DISPOSING : 发起丢弃/报废审批 (原子占位 active_operation)
    IN_USE --> DISPOSING : 发起丢弃/报废审批 (原子占位 active_operation)
    DISPOSING --> DISPOSED : 审批通过完成处置 (终态)
    DISPOSING --> IN_STOCK : 驳回/取消同事务恢复原状态并清空占位
    DISPOSING --> IN_USE : 驳回/取消同事务恢复原状态并清空占位
    DISPOSED --> [*]
```

### 1.2 三个最容易踩坑、但 Omni-Stack 从根源堵死的设计难题

1. **难题 1：同一笔采购收货，MQ 重投了两次怎么办？**
   - 解法：**双重幂等防线**——消费收件箱 `ast_inbox_event` 按 `(consumer_name, event_id)` 拦截同一事件重投；资产主表 `ast_asset` 再加 `(tenant_id, source_gr_line_id, source_unit_sequence)` 唯一索引，即使换了事件 ID 或走了历史补偿，每一台实物单位最多也只会生成 1 张卡片。
2. **难题 2：管理资产的行政员和领用资产的员工，权限列混用怎么办？**
   - 解法：**管理归属与使用归属物理拆列**——`owner_user_id / owner_unit_id` 供管理台账按 DataScope 过滤；`current_user_id / current_unit_id` 专供「我的资产」、确认领用、发起退还使用，绝不混为同一套写授权。
3. **难题 3：部门经理正在走调拨审批，行政员同时点了对同一台设备的报废申请怎么办？**
   - 解法：**单表原子占位锁（Active Operation Occupancy）**——在 `ast_asset` 主表引入 `active_operation_type`、`active_operation_id` 与 `previous_asset_status`，任何调拨或处置发起前必须抢占占位，确保同一时刻每台资产最多只能处于一条在途审批流中。

---

## 二、L4 业务架构：6 大能力域与跨服务账实联动

| 能力域 | 核心职责 | 跨服务联动方 |
|---|---|---|
| **采购收货自动建卡** | 监听合格采购收货事件，仅对 `qualityStatus=PASS && assetManaged=true` 且**精确正整数数量**拆卡入账 | `omni-procurement`（Outbox 事件 + 受控历史补偿） |
| **资产台账与历史** | 维护实物卡片（编号 `AST-<id>`）、不可变变更历史 `ast_asset_history`、供应商名称快照 | `omni-srm`（查询 `APPROVED` 供应商候选） |
| **分配、领用与退还** | 管理员分配 → 员工本人「我的资产」确认领用 → 离职/闲置退还 | `omni-auth`（用户与组织归属校验） |
| **调拨与处置审批** | 跨部门调拨（`asset-transfer`）、丢弃/报废处置（`asset-disposal`） | `omni-workflow`（零 Flowable 侵入，幂等发起 + 消费回执） |
| **实物盘点与财务联动** | `ast_stocktake` 资产盘点、盘亏差异处置及实物期初导入供财务固定资产子账折旧接续 | `omni-master`（权威法人）+ `omni-finance`（子账折旧与过账） |

---

## 三、L5 应用架构：微服务协同拓扑（严禁内嵌引擎）

```mermaid
flowchart TB
    UI["omni-frontend<br/>views/asset/**（管理台账 + 我的资产）"] --> GW["omni-gateway :8102"]
    GW -->|"/api/asset/**"| AST["omni-asset :8107<br/>管理口 19907 · 执行器 9907"]

    AST -->|"身份/DataScope"| Auth["omni-auth :8100"]
    AST -->|"APPROVED 供应商候选"| SRM["omni-srm :8105"]
    AST -->|"权威法人与办理范围"| Master["omni-master :8108"]
    AST -->|"asset-transfer / asset-disposal"| WF["omni-workflow :8103"]
    FIN["omni-finance :8110"] -->|"只读拉取实物期初来源"| AST

    PROC["omni-procurement :8106"] -->|"合格收货 Outbox 事件"| MQ["RocketMQ"]
    WF -->|"workflow.process.completed.v1"| MQ
    MQ -->|"ast_inbox_event 幂等消费"| AST
    AST --> DB[("omni_asset MySQL")]
```

---

## 四、L6 数据架构：核心资产表 ER 模型与金额字符串契约

```mermaid
erDiagram
    ast_asset ||--o{ ast_asset_history : "appends_immutable_history"
    ast_asset ||--o{ ast_transfer : "occupies_via_active_op"
    ast_asset ||--o{ ast_disposal : "occupies_via_active_op"
    ast_stocktake ||--o{ ast_stocktake_item : "counts_assets"
    ast_asset ||--o{ ast_stocktake_item : "referenced_by"

    ast_asset {
        bigint id PK
        bigint tenant_id
        varchar asset_no UK "AST-id 租户内唯一"
        bigint owner_user_id "管理视图 DataScope"
        bigint owner_unit_id
        bigint current_user_id "我的资产/领用/退还固定列"
        bigint current_unit_id
        varchar status "IN_STOCK/PENDING_ACCEPT/IN_USE/TRANSFERRING/DISPOSING/DISPOSED"
        varchar previous_asset_status "取消或驳回时无损恢复"
        varchar active_operation_type "TRANSFER/DISPOSAL/NULL"
        bigint active_operation_id "原子占位单号"
        bigint source_gr_line_id UK "与 unit_sequence 组成双重幂等键"
        int source_unit_sequence UK
        decimal purchase_amount "DECIMAL(18,2)"
        decimal residual_value "DECIMAL(18,2)"
        int version
    }
    ast_inbox_event {
        bigint id PK
        bigint tenant_id
        varchar consumer_name UK
        varchar event_id UK
        varchar process_status
    }
```

### 数据与传输四条硬契约
1. **货币字段严格走 JSON 十进制字符串**：`purchaseAmount`、`residualValue` 及采购事件来源价格在所有 API 请求/响应与 MQ 载荷中一律使用 **JSON Decimal String**（如 `"12999.00"`），**严禁作为 JSON number 传输**，杜绝 JavaScript 双精度浮点失真。
2. **收货建卡严格准入**：仅当 `qualityStatus == "PASS"` 且 `assetManaged == true` 且 `assetQuantity` 为**精确正整数**（如拒绝 `1.5` 或 `0`）时才按 `1..N` 的 `source_unit_sequence` 拆分成 `N` 张独立实物卡片。
3. **按币种分币汇总**：资产概览原值按币种独立汇总，不隐式执行未经财务确认的汇率换算。
4. **租户拦截白名单**：`TenantLine` 仅拦截 `ast_*` 表，`sys_mq_message` 排除在外；调拨、处置、盘点子记录通过 `ast_asset` 继承可见性。

---

## 五、L7 技术架构：原子占位状态恢复与零引擎侵入守卫

### 5.1 原子占位（Occupancy）与同事务恢复机制

发起调拨或处置时，服务层在本地事务内执行条件更新：

```sql
UPDATE ast_asset
SET previous_asset_status = status,
    status = 'TRANSFERRING', -- 或 'DISPOSING'
    active_operation_type = 'TRANSFER',
    active_operation_id = #{opId},
    version = version + 1
WHERE id = #{assetId}
  AND tenant_id = #{tenantId}
  AND active_operation_type IS NULL
  AND status IN ('IN_STOCK', 'IN_USE')
  AND version = #{version}
```

- 若更新影响行数为 `0`，立即判定存在并发审批冲突或状态非法并抛出业务冲突异常；
- 当 `omni-workflow` 回传 `REJECTED` 或发起人 `CANCELLED` 时，消费者在**同一本地事务**内完成三件事：将申请单置为终态、把 `ast_asset.status` 精准还原为 `previous_asset_status`、清空 `active_operation_type / active_operation_id / previous_asset_status` 并记录不可变 `ast_asset_history`，杜绝“审批驳回了但资产永远卡死在调拨中”的死锁现象。

### 5.2 零 Flowable 与双轨视图隔离

- `omni-asset` 绝不引入 `omni-common-workflow`；
- 管理视图与员工「我的资产」走两套隔离查询逻辑：管理视图经 `@ServiceDataScope` 过滤 `owner_user_id / owner_unit_id`，而「我的资产」/ 确认领用 / 发起退还强制锁定 `current_user_id = currentUser`，避免部门管理员替员工越权点击“确认已签收设备”。

---

## 延伸阅读

- [固定资产管理图文使用教程](./usage-asset.md)
- [采购全链路架构与审批边界](./erp-procurement-p2p-boundaries.md)
- [审批工作流四层架构与数据模型](./workflow-architecture-and-data.md)
- [固定资产工程事实文档](../asset.md)
