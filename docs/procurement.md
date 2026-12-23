# 采购执行工程事实与运行边界

> 本文维护 `omni-procurement` 当前现行的服务边界、表结构、权限矩阵、核心流程、跨服务联动与 API 契约；中文为唯一事实源。原始 MVP 设计背景与历史决策保留在 [采购设计基线](design/procurement-design.md)，日常操作与界面指引见 [采购管理使用教程](wiki/usage-procurement.md)。

---

## 1. 服务与持久化边界

| 项目 | 当前值 |
|---|---|
| Maven 模块 / 服务名 | `omni-procurement` |
| 业务端口 / 管理端口 | `8106` / `19906` |
| XXL-JOB 执行器 | `omni-procurement` / `9906` |
| 数据库 | `omni_procurement`（迁移 `0001`–`0012`） |
| Gateway 路由 | `/api/procurement/**` → `lb://omni-procurement`（无 `StripPrefix`） |
| 审批运行时 | 独立 `omni-workflow`（**禁止**在 `omni-procurement` 引入 Flowable 或 `omni-common-workflow`） |
| 依赖公共库 | `omni-common-service`、`omni-common-core`、`omni-common`、`omni-common-mybatis`、`omni-common-redis`、`omni-common-operlog`、`omni-common-job`、`omni-common-mqlog` |

### 1.1 多租户与数据权限边界

- `TenantLineInnerInterceptor` **仅拦截 `proc_*` 表**；`sys_mq_message` 与 `erp_tax_configuration_projection` 等系统/投影表遵循各自规则，Outbox 永不纳入租户拦截，确保中继跨租户扫描。
- **聚合级 DataScope**：
  - 请购单（`proc_requisition`）按申请人/申请组织（`requester_user_id` / `requester_unit_id`）过滤；
  - 询价（`proc_rfq`）、采购订单（`proc_purchase_order`）、收货单（`proc_goods_receipt`）及退货单（`proc_purchase_return`）按负责人/负责组织（`owner_user_id` / `owner_unit_id`）过滤；
  - 所有明细行表通过其聚合根继承可见性，严禁向无 owner 列的子表拼装 owner SQL；
  - 物料（`proc_material`）、物料分类（`proc_material_category`）、审批路由（`proc_approval_route`）与租户配置为租户共享资源。

---

## 2. 数据模型演进（迁移 `0001`–`0012`）

在 MVP 基础表（物料、分类、请购、审批路由、RFQ/受邀/报价快照、PO、GR、Inbox）之外，`0004`–`0012` 迁移落地了全套企业级采购能力：

| 迁移 | 新增能力与表/字段 |
|---|---|
| `0004-direct-purchase` | 直接采购订单（支持 `RFQ_AWARD` / `DIRECT` / `REPLACEMENT` / `OPENING` 四种 PO 来源） |
| `0005-purchase-return` | 采购退货单 `proc_purchase_return` 及行表，支持退货退款与换货 |
| `0006-contract` | 采购合同 `proc_contract`（后端 CRUD/状态流转 API 已上线，前端独立管理页待补） |
| `0007-stock-posting` | 库存过账回执投影 `proc_stock_posting`（前端在收货/退货页通过 `StockPostingResults` 展示） |
| `0008-receipt-quality-actors` | 独立质检操作人留痕，支撑收货与质检职责分离（SoD） |
| `0009-closed-order-replacement` | 已关闭采购订单发起换货退货时自动生成 `REPLACEMENT` 补发草稿订单（禁止删除） |
| `0010-order-line-project` | 全链路行级 `project_id` 归属及 `(materialId, projectId)` 行唯一约束 |
| `0011-order-line-tax` | 采购订单行税务快照与 `erp_tax_configuration_projection` 财务税务配置只读投影 |
| `0012-order-opening` | 未结采购订单期初导入（`POST /api/procurement/purchase-order/opening`） |

---

## 3. 核心业务规则与现行能力

1. **采购订单四种来源**：
   - `RFQ_AWARD`：由询价单定点生成；
   - `DIRECT`：通过 `POST /api/procurement/purchase-order/direct` 直接建单（无须前置 RFQ）；
   - `REPLACEMENT`：已关闭采购单执行换货退货时系统自动生成的补发草稿订单，**不允许直接删除**；
   - `OPENING`：由 `POST /api/procurement/purchase-order/opening` 期初导入生成的未结采购单。
2. **订单关闭（Close）**：支持通过 `POST /api/procurement/purchase-order/{id}/close` 关闭已部分收货或不再继续执行的采购订单，并释放关联财务预算占用。
3. **采购退货与换货自动补发**：通过 `PurchaseReturnController` 创建、提交并推进退货单，与库存双向 MQ 联动（发 `procurement.supplier-return.requested.v1`，消费 `InventorySupplierReturnConsumer` 回执）；若原采购单已关闭且选择换货，自动创建 `REPLACEMENT` 草稿 PO。
4. **独立质检与职责分离（SoD）**：收货确认与质检放行/拒收拆分控制，质检接口要求独立权限 `procurement:goods-receipt:quality`；开启独立质检租户下，禁止同一操作人既确认收货又提交质检结论（`same_actor` / `actor_unverified` 拒绝并计入 `omni_procurement_receipt_quality_denials_total`）。
5. **跨服务强校验**：
   - **Master 客商治理联动**：`RfqServiceImpl` 与 `PurchaseOrderServiceImpl` 在发询价、建单与确认前实时校验供应商的法人绑定与黑名单状态；
   - **Finance 预算联动**：通过 `FinanceBudgetClient` 执行采购预算占用与关单/取消释放；
   - **Project 归属校验**：订单行带 `project_id` 时经 `ProjectOrderClient` 校验项目归属并执行 `(materialId, projectId)` 行唯一性约束；
   - **税务配置冻结**：从 `erp_tax_configuration_projection` 冻结生效税率与计税口径至订单行。
6. **采购合同边界**：`ContractController` 已提供完整的后端合同 API 与权限校验；前端尚未开设独立合同管理页面。

---

## 4. API 与权限契约总览

当前 `omni-procurement` 共包含 **63 个外部端点**（9 个外部 Controller）与 **9 个内部端点**（5 个内部 Controller，仅经 `X-Internal-Token` + `X-Tenant-Id` 访问，Gateway `no://op` 阻断）：

| 外部 Controller | 覆盖能力与关键权限 |
|---|---|
| `OverviewController` | 采购概览与退货入口聚合（`procurement:overview:list`） |
| `MaterialController` | 物料目录与分类维护（`procurement:material:*`） |
| `ApprovalRouteController` | 请购审批路由配置（`procurement:approval-route:*`） |
| `RequisitionController` | 请购单 CRUD、提交/撤回/审批重试（`procurement:requisition:*`） |
| `RfqController` | 询价单、受邀供应商、比价与定点（`procurement:rfq:*`） |
| `PurchaseOrderController` | PO 列表/详情、直采 `/direct`、确认、关闭 `/{id}/close`、期初 `/opening`（`procurement:purchase-order:*`） |
| `GoodsReceiptController` | 收货创建/确认、独立质检放行/拒收（`procurement:goods-receipt:create/confirm/quality`）与过账回执查询 |
| `PurchaseReturnController` | 采购退货单创建/确认/换货补发与过账结果（`procurement:purchase-return:*`） |
| `ContractController` | 采购合同后端 API（`procurement:contract:*`） |

**内部 Controller（5 个 / 9 端点）**：`InternalRfqInvitationController`（供 SRM 门户查邀约）、`InternalAssetCandidateController`（供 Asset 查资产建卡候选）、`InternalPurchaseOrderController`（供 Finance 三单匹配与应付核对）、`InternalOpenSupplyController`（供 Manufacturing MRP 查在途采购供给）、`InternalSupplierPerformanceController`（供 SRM 查供应商采购履约统计）。

---

## 5. 跨服务 MQ 契约（15 类发布 / 7 类消费）

- **Outbox 发布**（经 `ReliableMessageRelay.send(..., tenantId, eventId)` 写入 `sys_mq_message`）：涵盖请购（`submitted`/`approved`/`rejected`/`cancelled`）、询价（`sent`/`awarded`）、采购单（`created`/`confirmed`）、收货与仓储质检（`goods-receipt.confirmed`/`quality-passed`、`warehouse-receipt.confirmed`/`quality-released`/`quality-rejected`）、供应商退货请求（`supplier-return.requested.v1`）及租户初始化结果共 **15 类事件**。
- **消费函数（7 个）**：消费工作流完成事件（`WorkflowProcessCompletedConsumer`）、SRM 门户报价提交（`QuotationSubmittedConsumer`）、库存过账回执（`ProcStockPostingConsumer`）、库存供应商退货完成（`InventorySupplierReturnConsumer`）、主数据/财务税务配置投影及租户开通请求事件。所有消费者均基于本地 Inbox 或唯一键保证幂等。

---

## 6. 前端入口与源码导航

- 前端页面位于 `omni-frontend/src/views/procurement/`（概览、物料目录、请购申请、请购审批规则、询价比价、采购订单、收货确认；**采购退货入口集成于概览页底部与单据链路，过账回执复用 `StockPostingResults.vue`**）。
- 源码入口见 [源码索引](reference/source-map.md)，完整界面步骤见 [采购管理使用教程](wiki/usage-procurement.md)。
