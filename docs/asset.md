# 固定资产工程事实与运行边界

> 本文维护 `omni-asset` 当前现行的服务边界、6 张核心业务表、权限与数据范围、资产盘点与财务核销联动、实物资产期初导入以及 API 契约；中文为唯一事实源。原始 MVP 设计决策与历史记录保留在 [资产设计基线](design/asset-design.md)，日常界面操作见 [固定资产使用教程](wiki/usage-asset.md)。

---

## 1. 服务与持久化边界

| 项目 | 当前值 |
|---|---|
| Maven 模块 / 服务名 | `omni-asset` |
| 业务端口 / 管理端口 | `8107` / `19907` |
| XXL-JOB 执行器 | `omni-asset` / `9907` |
| 数据库 | `omni_asset`（迁移 `0001`、`0003`–`0005`） |
| Gateway 路由 | `/api/asset/**` → `lb://omni-asset`（无 `StripPrefix`） |
| 审批运行时 | 独立 `omni-workflow`（**禁止**引入 Flowable 或 `omni-common-workflow`） |
| 依赖公共库 | `omni-common-service`、`omni-common-core`、`omni-common`、`omni-common-mybatis`、`omni-common-redis`、`omni-common-operlog`、`omni-common-job`、`omni-common-mqlog` |

### 1.1 硬约束与安全边界

- **TenantLine 范围**：仅拦截 `ast_*` 表；`sys_mq_message` 必须排除在租户拦截外，以保证 Outbox 中继跨租户扫描。
- **数据权限（DataScope）**：
  - 资产管理视图（台账/分配/调拨/处置/盘点）基于 `owner_user_id` / `owner_unit_id` 过滤；
  - 「我的资产」、个人领用确认（accept）与归还（return）强制绑定 `current_user_id`；
  - 调拨（`ast_transfer`）、处置（`ast_disposal`）与盘点（`ast_stocktake`）子记录通过关联 `ast_asset` 继承可见性，严禁向无 owner 列的子表追加 owner SQL。
- **原子占用锁**：调拨与处置共享 `ast_asset` 上的 `active_operation_type` / `active_operation_id` 原子占用位；审批取消或驳回必须在同一事务中恢复 `previous_asset_status` 并清空占用位。
- **金额传输规范**：`purchaseAmount`、`residualValue` 及资产事件价格等全部货币 JSON 字段一律以**十进制字符串**传输，禁止使用 JSON Number。

---

## 2. 数据模型（6 张 `ast_*` 表 + Outbox / Inbox）

| 表名 | 来源迁移 | 职责 |
|---|---|---|
| `ast_asset` | `0001` | 固定资产卡片台账（含采购溯源、状态、使用人、负责人、原子占用位、原值/残值） |
| `ast_asset_event` | `0001` | 资产全生命周期不可变事件流（入库、分配、领用、归还、调拨、处置、盘点、期初） |
| `ast_transfer` | `0001` | 资产调拨单与审批流程关联 |
| `ast_disposal` | `0001` | 资产报废/丢弃处置单与审批流程关联 |
| `ast_event_inbox` | `0001` | 采购收货事件与工作流完成事件消费幂等收件箱 |
| `ast_stocktake` | `0003` / `0004` | 固定资产盘点单、盘盈/盘亏结论及关联财务核销凭证号（`voucher_id`） |

---

## 3. 核心业务流程与现行能力

1. **采购收货自动建卡（双幂等）**：
   - 仅当收货事件行满足 `qualityStatus = PASS && assetManaged = true` 且 `assetQuantity` 为精确正整数时才批量生成资产卡；
   - 由 Inbox 事件 ID + 来源收货行/序号提供双重幂等，防止重投重复建卡。
2. **实物资产期初建账（`0005-asset-opening`）**：
   - 支持通过 `POST /api/asset/asset/opening`（需 `asset:asset:opening` 权限）导入存量实物资产卡片；
   - 经 `AssetOpeningMasterClient` 校验 `omni-master` 法人主体有效性，并向财务暴露内部接口 `GET /api/internal/asset/opening-cards/{id}`（`InternalAssetOpeningController`），供财务固定资产期初入账与账实核对。
3. **领用、归还、调拨与处置**：
   - 资产管理员分配后，由使用人在「我的资产」确认领用或发起退还；
   - 调拨（`ASSET_TRANSFER`）与处置（`ASSET_DISPOSAL`）通过 `omni-workflow` 审批，受 `active_operation_type/id` 原子互斥保护，防止对同一资产并发发起调拨和处置。
4. **固定资产盘点与财务核销联动（`0003` / `0004`）**：
   - 已落地完整的固定资产盘点闭环（创建盘点、登记盘点结果、确认盘亏核销与查询明细）；
   - 盘亏确认后经 `FinanceAssetClient` 同步触发 `omni-finance` 生成资产盘亏核销凭证，并将凭证引用回写至 `ast_stocktake`；前端提供 `StocktakeDialog.vue` 与 `src/api/asset-stocktake.ts`。

---

## 4. API 端点总览（37 外部 + 2 内部）

| Controller | 路径前缀与职责 |
|---|---|
| `AssetOverviewController` | `/api/asset/overview/**` — 资产概览统计与分布 |
| `AssetController` | `/api/asset/asset/**` — 资产台账、详情、事件历史、分配、领用/退还、期初建账 `POST /opening` |
| `AssetTransferController` | `/api/asset/transfer/**` — 调拨单创建、提交审批、撤回、查询 |
| `AssetDisposalController` | `/api/asset/disposal/**` — 处置单创建、提交审批、撤回、查询 |
| `AssetStocktakeController` | `/api/asset/stocktake/**` — 4 个盘点端点（列表、创建、登记/确认盘点结论、财务核销联动） |
| `AssetOptionsController` | `/api/asset/options/**` — 资产负责人/使用人/审批模型选项 |
| `InternalAssetOpeningController`（内部） | `GET /api/internal/asset/opening-cards/{id}` — 供 `omni-finance` 核对实物资产期初卡片 |
| `InternalProcurementBackfillController`（内部） | 供采购回填与内部溯源核对 |

---

## 5. 前端入口与源码导航

- 前端页面位于 `omni-frontend/src/views/asset/`（概览、资产台账与盘点弹窗 `StocktakeDialog.vue`、我的资产、资产调拨、资产处置），API 定义在 `src/api/asset*.ts`（含 `asset-stocktake.ts`）。
- 源码入口见 [源码索引](reference/source-map.md)，完整界面操作与截图见 [固定资产使用教程](wiki/usage-asset.md)。
