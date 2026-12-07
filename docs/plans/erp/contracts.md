# ERP 版本化契约与部署顺序 v1

本文是 WP-003-S01 的发布产物，供 WP-002、WP-004、WP-101、WP-103、WP-104、WP-201、WP-203 直接引用。契约 ID 稳定；新增字段只做向后兼容扩展，语义变化必须升版本。执行状态见 [交接记录](handoff.md)。

## 1. 服务与事实所有权

| 领域事实 | 唯一写入方（Schema） | 说明 |
| --- | --- | --- |
| 租户、用户、组织、角色与功能权限 | Auth（`omni_auth`） | 仍是身份与 RBAC 唯一来源 |
| 审批运行与流程完成结果 | Workflow（`omni_workflow`） | Flowable 为实际执行依据；业务单据状态由各业务域持有 |
| 供应商准入与门户关系 | SRM（`omni_srm`） | 不承担采购单据与库存 |
| 采购订单、收货确认与质检结果 | Procurement（`omni_procurement`） | 收货确认后的事实来源；资产候选事件继续保留 |
| 实物卡、保管、调拨与处置 | Asset（`omni_asset`） | 只消费资产候选契约与回扫 |
| 法人、SKU、单位换算、交易伙伴与历史 ID 映射 | 拟建 `omni-master` | ERP 法人与 Auth 组织树分别管理 |
| 仓库/库位、库存流水、预留、余额与移动加权平均估值 | 拟建 `omni-inventory` | 数量与价值本地原子更新 |
| 账簿、期间、凭证、应收应付、核销、银行对账与资产会计 | 拟建 `omni-finance` | 总账与子账同一事务边界 |
| 报价、价格快照、销售订单、交付意图与销退 | 拟建 `omni-sales` | CRM 只提供来源，不持有销售履约 |
| 商机、客户与赢单事件 | CRM（`omni_crm`） | 售前事实唯一来源 |

所有业务服务不跨 Schema 直读、JOIN、建外键或共享事务。租户一律来自内部令牌上下文或事件信封 `tenantId`；法人来自 `omni-master` 对组织/公司归属的映射快照；仓库来自 `omni-inventory` 主数据快照。网关不承载业务 Schema。

## 2. 契约清单

### 2.1 保留的现有契约

| ID | 契约 | 生产者 → 消费者 | 触发与动作键 | 幂等与恢复 | 验证 |
| --- | --- | --- | --- | --- | --- |
| EX-01 | `procurement.goods-receipt.confirmed.v1` | Procurement → Asset | 收货确认；资产键 `tenantId + goodsReceiptLineId + unitSequence` | `consumerName + eventId` Inbox 加来源唯一键；冲突意图拒绝覆盖；Outbox 重试 | WP-101 |
| EX-02 | `procurement.goods-receipt.quality-passed.v1` | Procurement → Asset | 待检转合格；只带本次新通过行 | 同上；禁止复用已发 confirmed 事件 | WP-101 |
| EX-03 | `GET /api/internal/procurement/goods-receipt/asset-candidates` | Procurement → Asset | 历史回扫，`afterId` 游标、`size` 1–100 | 只读；来源事件门闩与 owner 快照复核 | WP-101 |
| EX-04 | `POST /api/internal/workflow/process-instance/start`、模型版本查询等 | Workflow → 业务服务 | 内部令牌 + 显式租户；`businessType + businessKey` 租户内唯一 | 启动请求预留在 Workflow 本地事务内防重 | WP-003、WP-101 |
| EX-05 | `workflow.process.completed.v1` | Workflow → 业务服务 | 流程完成；带 `businessType`、`businessKey`、`result`、`processInstanceId` | 完成事件门闩防重；Outbox 重试；业务侧按业务键幂等推进 | WP-101、WP-102 |
| EX-06 | `crm.opportunity.won.v1` | CRM → Sales | 商机赢单；`aggregateId` 为商机 ID | 现有事件仅含 `opportunityId/stageId/status`；Sales 需回查明细 | WP-201 |
| EX-07 | Auth 内部目录：`/internal/users/{id}`、`/internal/users/batch`、`/internal/users/options`、`/internal/orgs/{id}`、`/internal/orgs/batch` | Auth → 受信任服务 | 内部令牌 + 显式 `tenantId` | 只读；不存在或跨租户返回空/404 | WP-004-S02 |

EX-01/02 保持原样，不作为普通库存入口；普通行改走 C-01/C-02，两者可并行消费，互不改变对方语义。

### 2.2 拟新增契约

| ID | 契约 | 生产者 → 消费者 | 触发与动作键 | 幂等与异常 | 验证 |
| --- | --- | --- | --- | --- | --- |
| C-01 | `procurement.warehouse-receipt.confirmed.v1` | Procurement → Inventory | 收货确认，所有普通行到货进待检；键 `tenantId + goodsReceiptLineId + RECEIPT` | `consumerName + eventId` 加来源动作唯一键；重复投递不变动；版本/租户/来源校验失败进异常队列 | WP-101 |
| C-02 | `procurement.warehouse-receipt.quality-released.v1` | Procurement → Inventory | 待检放行；键 `tenantId + goodsReceiptLineId + RELEASE` | 每行每次放行一个动作 ID；先于收货到达时重试；重复投递不重复放行 | WP-101 |
| C-02b | `procurement.warehouse-receipt.quality-rejected.v1` | Procurement → Inventory | 待检转拒收；键 `tenantId + goodsReceiptLineId + REJECT` | 与 C-02 相同；拒收保留隔离余额与来源行 | WP-101 |
| C-03 | `procurement.warehouse-receipt.reversed.v1` | Procurement → Inventory | 受控冲回/采购退回；引用原收货行、数量、原因与授权；键 `tenantId + reversalId` | 只追加反向流水，永不改写原事件；重复冲回拒绝 | WP-102 |
| C-04 | `inventory.stock-movement.confirmed.v1` | Inventory → Finance、Sales、Procurement 投影 | 每次库存移动（待检入库、放行、出库、退回、冲回）确认后；键 `sourceDomain + sourceActionId + movementType` | `consumerName + eventId` 加业务动作键；财务失败可重放；估值以 Inventory 为准 | WP-101、WP-103 |
| C-05 | `finance.posting.result.v1` | Finance → 来源域投影 | 过账完成或失败；带 `sourceDomain`、`sourceActionId`、`voucherId`、`failureCode`、`period` | 业务键幂等；失败可重试；不改变来源业务事实 | WP-103、WP-104 |
| C-06 | `GET /api/internal/crm/opportunities/{id}` | CRM → Sales | 赢单后按商机 ID 回查客户、金额、币种、owner | 只读；租户参数强制；跨租户 404 | WP-201 |
| C-07 | `POST /api/internal/inventory/reservations`、`POST /api/internal/inventory/reservations/{id}/release` | Sales → Inventory | 预留按 `tenantId + sourceActionId` 登记，释放引用原预留 ID | 本地事务锁定仓库 SKU。已部分使用的预留保留剩余量，释放时解除该余额。可用不足返回业务拒绝 | WP-201 |
| C-08 | `POST /api/internal/inventory/issues` | Sales → Inventory | 出库交付按 `tenantId + sourceActionId` 登记 | 同源、数量、日期和预留复用已有移动。部分出库继续保留未使用预留，非预留出库按扣除所有预留后的可用量判断 | WP-201 |
| C-09 | `POST /api/internal/inventory/customer-returns` | Sales → Inventory | 客户退回入库；键 `tenantId + returnId` | 引用原交付与成本；重复退回拒绝；库存自动回到可用或待检按质检结果 | WP-201 |
| C-10 | `GET /api/internal/procurement/purchase-orders/{id}/match-context` | Procurement → Finance | 三单匹配所需 PO 行与已确认收货行 | 只读；强制租户与法人过滤；不可用时账单保存为待匹配草稿 | WP-104 |
| C-11 | `GET /api/internal/inventory/valuation` | Inventory → Finance、报表 | 按仓库/日期读取库存数量与价值 | 只读；以库存流水重算为准 | WP-203 |
| C-12 | `GET /api/internal/procurement/warehouse-receipts` | Procurement → Inventory | 普通收货历史回扫，游标分页 | 与 C-01 共用来源动作唯一键；只取已确认且有来源门闩的行 | WP-101 |
| C-13 | `procurement.supplier-return.requested.v1` | Procurement → Inventory | 采购退货申请；键 `tenantId + requestId` | Outbox 与退货单同事务；重复请求返回原单；引用原收货行与原成本动作 | WP-102 |
| C-14 | `inventory.supplier-return.confirmed.v1` | Inventory → Procurement、Finance | 采购退货库存结果；键 `tenantId + requestId` | 库存扣减与 RETURN_OUT 流水同事务；返回 movementId、unitCost、value；可重放且 Procurement 幂等确认 | WP-102、WP-103 |

WP-B09-S01 增加项目行归属。保存新项目选择时，Sales 和 Procurement 调用 Project 的 `GET /api/internal/project/order-access`。内部令牌、显式租户和绑定用户、项目及用途的短时委托共同验证身份。Project 查有效成员范围并返回权威租户、法人和状态。建单服务核对法人和 ACTIVE 状态。普通行留空，保存、审批与下游处理可以按已有流程运行。

Sales 报价转订单记录源报价行和确认时的报价版本，预留、交付和销退保存订单行及项目快照。销退须引用同一销售订单行的实际交付。C-08/C-09 沿原动作键关联 Inventory 移动，Finance 可通过受控的 `GET /api/internal/sales/orders/{id}` 读取订单行、履约动作和项目，按真实交付保存应收账单行。Procurement 的请购行经询价、定标传到 PO，收货、退货及关单补货按原行保存项目。C-10 新增可空 `projectId` 及订单法人，Finance 从权威 PO 行保存应付账单行。C-13/C-14 通过原收货行、采购订单行及动作键保留对应业务来源。ID 按十进制字符串传输，历史无值行仍可读取。

先由正式迁移器增加可空字段，再部署 Project 授权端点及可读新旧结构的 Finance，之后原位替换 Procurement、Sales 和前端。已发布库存和过账事件沿用现有版本。项目归集与 GL 核对按 WP-B09-S02/S03 的会计规则版本执行。

C-01 事件字段（稳定集）：`eventId`、`eventType`、`occurredAt`、`tenantId`、`legalEntityId`、`legalEntityCode`、`warehouseId`、`warehouseCode`、`goodsReceiptId`、`grNo`、`purchaseOrderId`、`poNo`、`supplierId`、`ownerUserId`、`ownerUnitId`、`currencyCode`、`businessDate`、`lines[]`。WIP v1 由 Procurement 先发送 `legalEntityCode`/`warehouseCode`（单法人试点显式默认值），Inventory 解析为本库 ID；后续多法人按组织映射补全 ID。行字段：`goodsReceiptLineId`、`purchaseOrderLineId`、`materialId`、`skuCode`、`skuNameSnapshot`、`receivedQuantity`、`unit`、`qualityStatus`（`PENDING/PASS/FAIL`）、`unitPrice`、`totalPrice`。数量与金额为十进制字符串。C-02/C-02b/C-03 复用行标识并追加 `actionId`、`quantity`、`reason`、`authorizedBy`。

C-02 或 C-02b 先到时，Inventory 将原载荷、摘要和重试时间保存在自己的 Inbox，状态为 `WAITING_RECEIPT`。仓储质检接续系统任务默认每 10 秒扫描到期收件，按收件所属租户锁定并检查全部收货行。放行或拒收、余额、适用的 C-04 Outbox 及收件完成状态在同一事务提交。重复投递沿原事件 ID 和来源动作去重，已登记的相反质检结果或来源不符留 `FAILED`。先应用 Inventory 0016 再替换 Inventory。服务就绪后在既有执行器组内启用任务，保留配置的调度频率和参数。验收核对执行器组和 `warehouseReceiptRetryHandler` 各一条，以及实际调度回执。

C-04 稳定字段包括 `eventId`、`tenantId`、`legalEntityId`、`warehouseId`、`skuId`、`movementId`、`movementType`（`RECEIPT_PENDING/RECEIPT_AVAILABLE/ISSUE/RETURN_IN/REVERSAL`，v1 兼容扩展追加 `PROD_ISSUE/PROD_RETURN/FG_RECEIPT` 和盘点类型）、`quantity`、`unitCost`、`value`、`currencyCode`、`sourceDomain`、`sourceActionId`、`sourceDocumentId`、`sourceLineId`、`businessDate`、可选 `batchNo`。Finance 以 `sourceDomain + sourceActionId + movementType` 控制唯一过账。SALES 来源的 `ISSUE/RETURN_IN` 使用销售规则，其余同类型来源进入过账异常。

R04 的 C-04 保持平铺 v1 负载和原租户、编码、来源字段，附带 `eventType`、`warehouseCode` 及适用的 `reversalOfMovementId`、`reversalOfSourceActionId`、`postingContract`。Master 通过 `GET /api/internal/master/inventory-identity` 按显式租户、法人编码和 SKU 编码返回作用域内的有效 ID 与本位币。仓库 ID、编码和批次由 Inventory 记录。采购金额沿用收货动作的币种，已核实币种与法人本位币不一致时阻断该库存计价。旧流水可能缺身份或币种快照，只能依据可证明的来源补齐。

采购来源的 `RELEASE` 表示待检数量已转可用并形成库存价值，适用 P-02。已执行的采购退货从 Inventory 本地 `RETURN_OUT` 流水发出 C-04 的 `REVERSAL`，引用实际入库或放行动作，标记 `postingContract=C-14`。同一事务沿用 C-14 退货结果与原字段，并补充新身份、成本币种、原移动和业务日期。C-14 是这类退货的唯一过账入口。库存与来源查询仍可使用 C-04。未签核的冲回规则保留签核门。新发布端在兼容消费端和 Inventory 0009 已部署后启用。

Finance 的 R04 收件支持旧平铺 C-04 的数字或十进制字符串 ID。缺稳定 ID 时可核实已有法人和 SKU 编码。相同来源动作在租户内共用首条 Inbox。已确定的失败经原异常入口重试原载荷，凭证、C-05 成功和收件结果同事务提交。业务失败在另一个本地事务写异常和 C-05 失败。账簿归属未知可在异常列表看到，`ledgerId` 为空，`inboxEventId` 关联原收件。冲突载荷留诊断，原凭证和成功结果继续有效。

Q-14 的盘点扩展沿用 C-04 平铺外层。Inventory 使用 `sourceDomain=STOCKTAKE` 和 `postingContract=C-04-STOCKTAKE-v1`，按实际差异发送 `STOCKTAKE_GAIN` 或 `STOCKTAKE_LOSS`。负载包含 `stocktakeId`、`bookQty`、`actualQty`、`confirmationReason`、`confirmedBy`、`confirmedByUserId` 和 `confirmedAt`，确认时间采用 `yyyy-MM-dd HH:mm:ss`。来源动作默认由盘点单号加 `:ADJUST` 组成，多行调用方可提供稳定的行确认键。原 `sourceDocumentId` 保存盘点单号，`sourceLineId` 保存盘点记录 ID。库存流水沿用 `ADJUST`，Finance 仅从已核实的盘点契约生成 `STOCKTAKE_PENDING` 和对应 C-05。历史 `ADJUST` 和 `TRANSFER` 沿用原处理。

`POST /api/inventory/stocktakes` 按已授权岗位确认盘点。`GET /api/inventory/stocktakes` 按仓库和可选 SKU 查询原盘点、库存移动、调整金额和确认人。相同确认动作和载荷返回原记录，实盘数量、批次或原因等变更返回冲突。`GET /api/finance/stocktake-pending` 核对财务法人权限及账簿，并支持按期间、确认动作查询子账金额、规则、首证和原盘点来源。源单、子账和首证可使用各自权限查询。

Finance `/api/finance/stocktake-pending/{id}/resolution` 提供当前处置及同键发起，`/reasons?postingDate=` 给出适用日期和方向的可选原因及规则。`POST /{actionId}/retry` 由原申请人在同一法人恢复启动或已批准的过账。金额、科目、首证、审批人和结果均由可信记录确定。次证保留首证、审批实例及原盘点行。驳回或撤回保留待处理金额，已批准的锁期或规则冲突保留可定位的过账状态。

财务对账的 `STOCKTAKE_CONTROL` 按本位币汇总各待处理科目的截止总账和子账，并列未处理笔数及源动作。工作台支持从对账期间进入 `GET /api/finance/stocktake-pending?throughPeriod=`，查看该截止日仍有待处理金额的原单。

C-13/C-14 追加可选 `purchaseOrderLineId`。采购退货以原已确认库存动作、该采购行的 Finance 匹配额度与原暂估凭证证明可退账务范围。旧 C-14 缺身份快照时复用同动作已核实的历史凭证，缺归属证据的未过账动作进入待处理异常。

Q-11 的采购分流以 Inventory 真实回执为准。C-14 增补可选 `quantity`，`tenantId`、移动 ID 兼容整数与十进制字符串。Procurement 以信封租户和原 `requestId` 匹配退货，确认状态与退货单号，核对回执提供的数量、原采购行、法人、仓库、币种及原收货动作。收到相同结果时沿用原退货与补货关联，冲突留作可排查的失败。既有缺可选字段的回执继续使用请求键、退货单号、库存移动与成本核对。`GET /api/procurement/purchase-return/list` 可查询实际退回移动、原入库或质检放行动作、库存及财务结果。

已确认退款保持未交量，开放单换货扩展原订单的可收数量。已关闭订单的换货在处理 C-14 的同一 Procurement 事务生成 `REPLACEMENT` 补货草稿，按租户及来源退货单唯一关联。草稿继承原供应商、法人、币种、物料和用于库存估值的原单价。适用的发送、确认、收货和质检沿用采购入口及权限，补发沿用原采购承诺。关单时需核实草稿、待检收货及待确认退货。原订单存关单人、原因和按行核销快照，已关单的当前待交量为 0，开票上限继续按合格实收减已确认退货计算。已开票退货的贷项按 WP-B04-S03 验收。

C-10 追加可选 `requestedReturnQty`，Finance 在同一采购行额度锁下复读数量，匹配时扣除在途退货占用。内部 `GET /api/internal/procurement/purchase-orders/return-match-context` 按租户及 `requestId` 返回原退货和同一读快照的采购行。持有相同额度锁的 C-14 消费者核对退货标识、原收货行、法人仓库及币种。采购端已确认的动作已计入净合格实收。原请求仍在途时，根据 Inventory 已确认的 C-14 扣减本动作一次。

若净合格实收足以覆盖已匹配量，退货按原暂估借 `2202.01`、贷 `1405`，保持原账单及已匹配额度。超出该范围且需贷项时保留红字处理入口。缺原退货事实时可沿原异常接续。先替换提供兼容读取的 Procurement，再替换 Finance。现有 C-13/C-14 消息格式、Schema 和权限种子继续适用。

来源域投影的关联点如下。各接口以既有权限和源单范围返回本域结果。

| 来源及事件 | 来源动作关系 | 既有查询入口 |
| --- | --- | --- |
| SALES 履约 `ISSUE/RETURN_IN` 与 C-05 `SALES_COGS/SALES_RETURN` | `sal_fulfillment.action_id`；C-04 的 `SO-<orderId>` 与 `inventory_ref_id` 可以核对源单与实际移动 | `GET /api/sales/order/{id}/fulfillments` |
| PROCUREMENT 收货 C-04 与 C-05 `GOODS_RECEIPT_ACCRUAL` | `proc_goods_receipt_line.id` 与其父单，`<lineId>:RECEIPT` 或 `<lineId>:RELEASE` | `GET /api/procurement/goods-receipt/{id}` |
| PROCUREMENT 退货 C-04 `REVERSAL` 与 C-05 `PROCUREMENT_RETURN/PURCHASE_RETURN` | `proc_purchase_return.request_id`；退货单的库存结果仍来自 C-14 | `GET /api/procurement/purchase-return/list` |

来源查询的 `postingResults` 返回库存移动、财务状态、凭证、期间和失败码。待检入库显示 `NOT_APPLICABLE`，直收入库 `RECEIPT_AVAILABLE` 和后续放行 `RELEASE` 可各自按原动作关联暂估。来源域用本地事务保存收件和投影，按租户、来源类型、动作和过账类型归并。晚到失败保留在来源 Inbox，已确认的凭证和期间继续用于源单查询。重建时在隔离环境使用对应源单快照和保存的可信 C-04/C-05，按来源动作核对初始水位、重放结果和最新凭证。

### 2.3 认证与字段来源

| 项 | 规则 |
| --- | --- |
| 用户入口 | Gateway 校验 JWT，注入 `X-Tenant-Id`、`X-User-Id`；业务服务只信任网关结果 |
| 内部入口 | `/api/internal/**` 仅接受内部令牌，绕过 Gateway；调用方显式传 `tenantId` |
| 事件 | 信封 `tenantId` 是唯一租户来源；消费者不得从 payload 内任意字段推断租户 |
| 法人 | `omni-master` 的组织→法人映射；单据创建时快照 `legalEntityId`，后续变更不改历史 |
| 仓库 | `omni-inventory` 主数据；采购/销售单据创建时快照 `warehouseId` |
| 金额/数量 | API 十进制字符串；Java `BigDecimal`；精度与舍入见 WP-003-S02 |
| 权限 | 写操作 `@PreAuthorize("resource:action")`；数据范围在服务层按租户、法人、仓库、owner 校验 |

## 3. Workflow 跨库身份查询 → Auth 内部契约

现状：`omni-workflow` 直接 JDBC 读取 `omni_auth.sys_user`、`sys_org_unit`、`sys_role`、`sys_user_role`、`sys_user_role_scope`。调用点为 `CandidateResolutionService`、`WorkflowIdentityServiceImpl`、`CcNotifyDelegate`、`RbacUserGroupLookup`、`ProcessInstanceServiceImpl`。

| 编号 | Workflow 用途 | 现状调用点 | 目标 Auth 内部契约 | 可信租户与范围规则 |
| --- | --- | --- | --- | --- |
| A-01 | 按 ID/批量读取用户与昵称 | `ProcessInstanceServiceImpl`、`WorkflowIdentityServiceImpl` | 复用 EX-07 `/internal/users/{id}`、`/batch` | 显式 `tenantId`；只返回启用用户 |
| A-02 | 用户搜索与身份选择 | `WorkflowIdentityServiceImpl.listUsers` | 复用 EX-07 `/internal/users/options` | 租户内启用用户，最多 100 条 |
| A-03 | 组织树与单位选项 | `WorkflowIdentityServiceImpl.getOrgTree/getUnitOptions` | 新增 `GET /internal/orgs/tree?tenantId` | 租户内启用组织 |
| A-04 | 主组织 | `CandidateResolutionService`、`CcNotifyDelegate` | 新增 `GET /internal/orgs/primary?tenantId&userId` | 主组织必须启用且属于租户 |
| A-05 | 父级/按类型上溯 | `CandidateResolutionService`、`WorkflowIdentityServiceImpl` | 新增 `GET /internal/orgs/ancestors?tenantId&unitId&type?` | 同上 |
| A-06 | 子级/同级/部门按编码 | `CandidateResolutionService`、`WorkflowIdentityServiceImpl` | 新增 `GET /internal/orgs/resolve?tenantId&kind=CHILD\|SIBLING\|DEPT&code=...&unitId=...` | 同上 |
| A-07 | 子树/下级单位 ID | `CandidateResolutionService`、`CcNotifyDelegate` | 新增 `GET /internal/orgs/subtree?tenantId&unitId` | 返回启用组织 ID |
| A-08 | 角色是否存在与角色列表 | `RbacUserGroupLookup`、`WorkflowIdentityServiceImpl.listRoles` | 新增 `GET /internal/roles?tenantId`、`GET /internal/roles/validate?tenantId&roleCode` | 租户内启用角色 |
| A-09 | 用户候选（角色 + 范围） | `CandidateResolutionService`、`CcNotifyDelegate` | 新增 `POST /internal/workflow-identity/candidates`，入参 `tenantId`、`roleCode`、`scopeMode`、`anchorUnitId` 或 `unitIds` | Auth 统一执行启用用户/角色/组织与范围过滤，返回用户 ID |
| A-10 | 用户所属组（Flowable 候选组） | `RbacUserGroupLookup.getGroupsForUser` | 新增 `GET /internal/users/{id}/roles?tenantId` | 只返回启用角色编码 |

迁移顺序：Auth 契约与实现先行并保持直接 JDBC 可用 → Workflow 改为调用内部 API（单个镜像切换，保留回滚镜像）→ 验证候选人预览、发起、审批、会签、抄送与昵称 → 最后撤销 Workflow 运行账号对 `omni_auth` 的跨库授权。普通内部调用失败时审批操作明确失败，不做静默降级；候选为空按既有 `fallbackStrategy` 处理。

## 4. 失败语义

| 情形 | 命令/同步调用 | 事件消费 |
| --- | --- | --- |
| 依赖不可用 | 返回 503/业务错误，不提交本地业务结果；同请求键可重试 | Outbox 保持 PENDING，按指数退避重试；超过上限进 DEAD_LETTER |
| 重复请求/投递 | 按 `requestId`/`actionId` 返回首次结果 | `consumerName + eventId` 与来源动作键双防重；不同意图冲突返回 409，不覆盖 |
| 乱序 | 先检查来源状态；前置未满足则拒绝并提示依据单号 | 放行先于收货、账单先于收货等进入异常队列，前置到达后可重放 |
| 无消费者/历史缺口 | 回扫 API（EX-03、C-12）补建，不依赖 Broker 永久保留 | 同 C-12 |
| 锁期 | 过账返回 `PERIOD_LOCKED`，来源业务保持已发生状态 | 迟到消息进异常队列，按开放期更正或拒绝并留痕 |
| 消费者故障 | — | 来源链显示待过账/失败；修复后重放，仅一次有效过账 |

业务链上的“待处理/失败/已重放”状态由来源域读模型持有；对账以来源动作键核对 Inventory 流水、Finance 凭证与来源单据。

## 5. 上线与兼容顺序

1. **Auth 契约（WP-004-S02）**：发布 A-03…A-10；保持 Workflow 直接 JDBC 可用。
2. **Workflow 切换（WP-004-S02）**：切换查询实现并回归审批链；保留旧镜像回滚；通过后撤销 Workflow → `omni_auth` 跨库授权。
3. **主数据（WP-002）**：`omni-master` 提供法人、SKU、伙伴与历史 ID 映射；采购/销售单据开始快照法人、仓库。
4. **采购普通收货（WP-101）**：Procurement 同时发布 EX-01/EX-02 与 C-01/C-02/C-03/C-12，Asset 行为不变。
5. **库存（WP-101）**：Inventory 上线并消费 C-01/C-02/C-03，按来源键回填已确认普通收货，发布 C-04。
6. **财务（WP-103）**：Finance 消费 C-04 过账，发布 C-05；C-10 供三单匹配（WP-104）。
7. **销售（WP-201）**：Sales 消费 EX-06，经 C-06 回查，经 C-07/C-08/C-09 驱动库存履约。
8. **月结与报表（WP-203）**：使用 C-11 与 C-05 对账；旧资产候选链路保持只读兼容。

依赖图（无必需循环）：Auth → Workflow；Master → Procurement/Inventory/Finance/Sales；Procurement → Inventory；Inventory → Finance；Sales → Inventory；CRM → Sales。Finance 对 Procurement 的 C-10 为只读运行依赖；Procurement 不反向调用 Finance。Inventory 对 Sales 不反向调用；销售履约结果由同步响应与 C-04 投影提供。

## 6. 七项原则取舍

| 原则 | 本契约的取舍与验收入口 |
| --- | --- |
| 围绕业务领域建模 | 事实所有权见表 1；WP-101/103/201 用真实动作证明不变量 |
| 自动化 | WP-004 起统一模块、迁移、种子、Compose 与健康检查 |
| 隐藏实现细节 | C-01/C-04 版本化；旧 EX-01/02 消费者不受影响（WP-101） |
| 去中心化与服务自治 | 每服务独立 Schema 与运行账号；WP-004-S02 验证授权收束 |
| 独立部署 | 逐服务原位替换，先兼容 Schema 后切换（WP-004 及业务 WP） |
| 隔离故障 | Outbox/Inbox、异常队列、回扫与对账（WP-103、WP-203） |
| 高度可观测 | 业务流量产生 Prometheus/Grafana 样本，日志与 Trace 按观测契约（各能力 WP） |

## 7. 验证入口

| 契约 | 下游 WP |
| --- | --- |
| EX-01、EX-02、EX-03、C-01、C-02、C-03、C-04、C-12 | WP-101、WP-102 |
| C-04、C-05、C-10 | WP-103、WP-104 |
| EX-06、C-06、C-07、C-08、C-09 | WP-201、WP-202 |
| C-05、C-11 | WP-203 |
| A-01…A-10、EX-07 | WP-004-S02 |

## 8. WP-402/501/502 新增契约（v1 兼容扩展）

| ID | 契约 | 生产者 → 消费者 | 动作键 | 幂等与异常 | 验证 |
| --- | --- | --- | --- | --- | --- |
| C-15 | `POST /api/internal/inventory/production-issues`、`/production-returns` | Manufacturing → Inventory | `tenantId + actionId` | 同步原子命令；返回 movementId/unitCost/value；支持 batchNo（默认 FIFO）；拒绝负库存/超领；重复返首次 | WP-402-S01 |
| C-16 | `POST /api/internal/inventory/production-receipts` | Manufacturing → Inventory | `tenantId + actionId` | FG 入库带 batchNo + 批准 unitCost；建 inv_batch、原子更新余额/价值、发 C-04 FG_RECEIPT；重复返首次 | WP-402-S01/S02 |
| C-17 | `GET /api/internal/project/confirmed-timesheets` | Project → Finance | `tenantId + period + afterId` 游标 | 只读；按确认 actionId 幂等；退回工时排除 | WP-501-S01/S02 |
| C-18 | `GET /api/finance/project-profit`、`GET /api/internal/finance/project-profit` | 工作台或受权内部用户 → Finance | `tenantId + projectId + period` | Auth 实际权限与 Project 项目范围共同决定，按字段和来源权限返回 | WP-501-S02、R06 |
| C-19 | `POST /api/internal/finance/payroll-batches` | HR → Finance | `tenantId + batchKey + handoffActionId` | 校验期间/科目；P-18 过账；锁期进异常同键恢复；重复返首次 | WP-502-S02 |
| C-20 | `GET /api/internal/manufacturing/wip-summary` | Manufacturing → Finance | `tenantId + legalEntityCode + period + asOfDate` | 法人及截止范围；旧租户月汇总保留；供 WIP_CONTROL 关账对账 | WP-402-S02、R08 |

R05 为 C-15 的原响应追加可选 `batchAllocations`。有批次的库存按原入库时间、批次 ID 排序，显式批次直接核对指定批次。库存域在余额锁内写入实际分摊，每条包含分摊 ID、类型、批次 ID/号、入库动作、数量与该条分摊的移动金额。非批次领退料为 `UNBATCHED`，历史缺分摊的动作保留空值。分摊的移动金额之和等于原移动平均法价值，批次账面价值另按本批次的实际比例变动。已提交动作可原样重放。

C-19 使用现有内部服务认证。`X-Tenant-Id`、查询参数 `tenantId` 与请求体提供的 `tenantId` 必须一致。HR 发送已批准批次的 `handoffActionId`、`batchKey`、法人、期间、币种和汇总金额。Finance 在 `fin_payroll_handoff` 保存原请求摘要和账簿，租户内批次与动作分别唯一。相同请求返回第一次提交的 `id` 和 `status=POSTED`，包括期间随后锁定的情况。新交接通过正常期间准入后写入 P-18，借 `6601`、贷 `2211`。凭证及 C-05 保留 `PAYROLL:<batchKey>` 来源键。

按内部接口的 `R.code` 判定结果。`423` 表示会计期间未开放或锁定，`409` 可表示动作或摘要冲突、账簿或规则不可用，`400` 表示请求或科目校验失败。受理后的锁期、账簿、规则及科目失败在原动作的过账异常里记录，关联受理摘要和期间。拥有 `finance:exception:retry` 的操作人可通过原异常重试入口使用保存的事实再执行。账期保持原业务期间，跨期更正依原签核。历史 Finance 凭证缺少动作时由原 HR 回执和凭证内容核对。若 HR 两条已交接记录已绑定同一动作、批次、金额和凭证，直接返回原回执。

HR 在调用前提交 PENDING 交接和已批准快照摘要，按相同动作重放并更新结果。远端业务拒绝、不可用或结果不明时，HR 以业务码 `503` 返回，并在待处理批次留下可供重试的原动作和脱敏说明。核对到 `POSTED` 后，同事务写入交接凭证及批次状态 `HANDED_OFF`。发布时先应用 Finance 0016 并升级 Finance，核对旧 HR 已发送动作，再应用 HR 0002 和替换 HR、前端。

WP-B10-S03 为 C-19 扩展可选 `approvedNet`，包含精确到分的十进制字符串、外部审批引用和 HR 原批次内容摘要。HR 核对可付款批次与明细人员的法人。Finance 拒绝与原动作不一致的重放，原版本的计提和恢复保持兼容。历史交接缺少实发净额时保持 `AWAITING_NET`。批准净额为零时显示 `NO_CASH_DUE`。正净额走 `ERP_PAYROLL_PAYMENT` 固定审批，按原批次冻结账户、币种、净额和动作。独立出纳按实际付款日和银行参考号确认，借记 `2211`、贷记批准的银行科目，原动作重放返回同一凭证。计提额与实发差额保留可核对余额，待批准的代扣或更正规则处理。规则 `PAYROLL-PAYMENT-v2` 初始为 `DRAFT`。HR 的 `GET /api/hr/payroll-batches/{id}/payment-status` 使用原批次与交接动作，只返回批次键、状态、获批净额和两种凭证 ID。先应用 Auth 0034、Finance 0025/0026 和 HR 0004，再部署 Finance、HR 和前端。正式生效前核对账号授权和适用科目。

WP-B10-S02 在 HR 内增加受 `hr:payroll:manage` 控制的 `/api/hr/payroll-inputs`。授权 HR 审阅本法人本期考勤和已批准休假后，用原摘要与核准依据封存输入。外发摘要包含法人、期间、员工编号、工时、考勤和已批准休假汇总。原记录版本用于摘要，员工档案留在 HR。回传工资可提供配对的 `inputBatchKey` 和 `inputSourceSha256`，保留同源、同法人、同期间和人员范围的核对结果。结果名单及批次总额由授权 HR 按平台批准样本核对。通用导入兼容历史批次。输入摘要与员工明细留在 HR，C-19 继续传经过批准的账务汇总。先应用 HR 0005，再替换 HR 和前端。

C-15 退料按原移动分摊与此前退回数量确定可退批次，已记录的明细带 `originalIssueAllocationId`。历史显式批次经实物范围和入库时间核对后可按原成本退回。制造在原动作保存 C-15 回执和重试输入，完工谱系返回实际领料分摊及当时已关联的退料动作和移动。分批完工按剩余完工数量和扣除先前耗用后的批次净领用量分摊。缺少历史分摊的工单物料动作标为历史未知或历史显式批次。

C-16 延续 `FG_RECEIPT` 事件。已冻结工序成本的工单按剩余在制成本和未结数量分配，已过账报废与合格完工分别扣除原成本。受控金额随可选字段 `approvedValue` 传入，Inventory 核对数量、单位成本、日期和原工单。同一动作按原金额重放可获得原移动。缺少该字段的旧请求沿用单位成本乘数量。部署先替换 Inventory，再启用使用批准金额的 Manufacturing。待报废按原动作恢复，实际已处理数量包含已过账的报废件。

C-20 提供 `LEGAL_ENTITY` 与 `business-date-v1` 口径，按本地工单法人归集，在 `asOfDate` 当日结束时截止。传法人且省略日期时取月末。只使用租户和期间的旧调用继续返回 `TENANT_LEGACY` 月汇总。金额为十进制字符串，期末在制等于累计归集减累计分配。已归集材料按原动作去重，完工按原入库一次计入，报废按已过账分配计入。历史只具可核实期间时按完整月份归集，月内归属无法确定时记录 `sourceGapCount`。响应带匹配来源、待计数量与稳定 SHA-256 `watermark`，生成时间独立于水位。

新确认工序在 Manufacturing 本地保存实际工时、业务日期和适用费率快照。工作中心批准费率按生效日发布，批准依据随版本保留。缺批准费率时原成本为 `PENDING_COST`。冻结金额后为 `PENDING_POSTING`，并在确认事务提交后调用 `POST /api/internal/finance/manufacturing/operation-cost`。该入口校验内部认证、请求租户、账簿法人和本位币，按稳定 `OPERATION:<工序 ID>` 查询已有凭证或过账。费率、工时和金额使用十进制字符串，Finance 核对金额并按本账簿的生效科目生成借贷分录，提交后沿用 C-05。

失败留 `POSTING_FAILED`。`POST /api/manufacturing/work-orders/{id}/operation-costs/{collectionId}/retry` 复用原操作权限及工单范围，按原业务日期补计或按原快照重试。只有在 Finance 已确认或计算结果为零后，该工序成本为 `COLLECTED`。未完成工序成本由 C-20 纳入待计统计并阻断新完工动作。历史归集和凭证沿用原口径，可按原来源回查。

Finance 按账簿法人、期间和 R03 的会计截止核验 `LEGAL_ENTITY`、基准、金额等式与水位。缺有效响应、来源缺口、待计或本范围已登记的生产过账均阻断 `WIP_CONTROL`。关账前复读制造水位，最终在期间锁内复核账簿和可见的本地在途状态，成功时在 `fin_closing_batch.wip_snapshot` 留存范围、金额和来源水位。先部署 Manufacturing 0007 与兼容 C-20，再迁移 Finance 0017 和替换 Finance。制造正式会计口径与账套选择沿用 Q-07/Q-13/Q-15。

R06 的 C-18 两条入口共用授权。公开入口沿用 Gateway 预认证，内部入口使用内部 Token 和短时用户委托。委托将已认证用户、接收服务、租户、项目及期间纳入签名。Finance 按当前用户从 Auth 核实 `finance:project-profit:read`，再带受控委托通过 `GET /api/internal/project/profit-access` 核对 Project 的所有者、成员或既有管理员规则。未授权项目与不可见项目统一返回 403。权限或范围服务不可用时返回 503。C-17 工时接口继续供受控内部调用。

WP-B09-S03 使用 C-17 工时与批准费率的管理成本。Project 在同一本地事务冻结工时的费率，正向金额保留原六位费率精度。重复确认须匹配原工时、动作和等值费率，已占用的确认动作不能再用于另一工时。Finance 通过 C-17 计算管理人工成本，和已过账项目费用在 C-18 展示。人工成本的实际财务分配按后续批准范围核对，以免同一应付职工薪酬或制造费用重复记账。

C-18 摘要返回项目、期间、已登记收入和口径说明。`finance:project-profit:detail` 允许进一步按原入口权限读取成本和来源。工时成本与来源需要 `project:read`，费用和已归集采购成本需要 `finance:read`，凭证引用与登记收入的凭证来源需要 `finance:voucher:list`。采购原单下钻仍待 Q-16。可以读取工时成本和 Finance 成本时才返回合计及利润。受限字段为空或省略，工时来源键保留 `TS:` 后的原 19 位 ID。正式默认角色明细只随既有 `SUPER_ADMIN` 的摘要授予初始化。

WP-B09-S02 在对应账簿 `PROJECT-PROFIT-ACCRUAL` 规则生效月起扩展 C-18。项目委托校验返回同一项目的法人及币种。Finance 按入账期间读取已过账应收行未税分摊、已过账贷项、直接费用和库存结转。会计冲销从实际生效期间纳入。Sales 的受控内部 `GET /api/internal/sales/orders/project-movements` 按项目及 `afterId` 返回一页已确认履约，Finance 以原订单、发货或退货动作及 `6401` 分录核对成本。采购存货和采购红字的库存、税额与应付继续用于原源单对账。旧现金登记保留历史可读，生效期拦截新现金登记。本期已有旧登记或贷项未分配到项目时，核对后再给出利润结论。

项目汇总可返回 `accountingVersion`、`reconciliationStatus`、`inventoryCost` 以及授权明细的 `sourceLineId`。现有摘要、项目、财务与凭证权限保持适用。原应收账单回执里的行新增 `id`。`POST /api/finance/ar/credit` 可提交 `invoiceLineId`，沿原未税账单和行校验未清余额及累计可贷金额。生效期有项目归属的多行账单须明确原行。含税销售红字使用外部票据及专项过账规则。

C-05 已由 `FinancePostingResultPublisher` 在过账成功/失败时发布（binding `finance-posting-result-out-0` → `finance-posting-result-event`）。C-11 已由 `GET /api/internal/inventory/valuation` 实现（当前日期按余额、历史日期按流水重算并披露 ADJUST/TRANSFER 未过账口径）。

C-11 的 R02 修复保留请求日期 `asOfDate`，并增加 `effectiveAsOfDate`、`valuationComplete` 与 `incompleteSkuCodes`。当前及未来请求采用当前余额，实际日期为本机业务日。历史 SKU 明细和仓库合计均由同一截止日的库存流水计算。采购和销售来源的时间精度可能不同，历史负量判定使用每个业务日结束时的数量。日末负量、流水事实缺失或重算与当前余额不符时记录对应 SKU。历史预留量缺少完整变化轨迹时以空值表示。Finance 仅使用仓库及实际截止日匹配且完整性明确的估值。

R03 为 C-11 追加仓库所属 `legalEntityCode`。Finance 按账簿法人、配置仓库和会计期间末日核对估值范围。缺少法人字段的旧响应仍可读取，关账会将该估值项标为 `BLOCKED`。部署时先替换 Inventory，再启用 Finance 的法人核对。多仓汇总适用范围继续由 Q-15 确认。

Finance `GET /api/finance/report/reconciliation` 的应收、应付项使用同一账簿、期间末日和本位币。总账累加有效入账分录，子账累加原单、贷项及核销分配，反向凭证从其生效期间起抵减。应付控制科目 `2202` 与收货暂估 `2202.01` 分开计算。缺少未清明细的期初会返回 `BLOCKED` 并给出批次或凭证引用。试算和科目下钻继续按请求期间显示发生额，核对原单和核销使用现有 AR、供应商账单与付款入口。

Finance `GET /api/finance/supplier-invoice/exceptions` 提供零容差差异，账单详情返回当前 `version`、`matchRevisionNo` 和该版本的行。持有 `finance:invoice:rematch` 的操作人可通过 `POST /api/finance/supplier-invoice/{id}/rematch` 提交 `requestId`、读取的 `version`、`approvalRef`、`reason` 与完整未税账单行。接口沿用原账单的来源、供应商、日期和币种，以 C-10 的合格实收减已确认退货作为上限，在 Finance 本地事务锁定采购行额度。每次已受理更正保存原差异、操作人、依据及更正版本。成功匹配后按原动作生成同一组额度占用、应付和 P-03 凭证，关闭差异。仍有差异时保留开放队列。已受理的同一请求可按原载荷查询结果，不同载荷或已过账后的新更正返回 409。外部税票校验及入账由 WP-B02 实施和验收。

## 9. WP-401 采购未交供给与计划物料

`GET /api/internal/procurement/open-supply` 由 Manufacturing 使用内部令牌调用。请求头 `X-Tenant-Id` 与 `tenantId` 必须相同。新调用提供计划的 `legalEntityCode`，旧调用省略时只查询配置的采购试点法人。Procurement 保留 `materialCode`、`skuCode`、`remainingQty` 和 `expectedDate`，追加法人、原物料 ID 和采购计量单位。兼容字段 `skuCode` 仍是采购原编码。预计交期取行期望日期，缺省时取订单日期。

供给在 Procurement 自有 Schema 的一次查询中计算。订单状态限定已确认或部分收货，数量为订购量减已确认物理收货量，再加已确认换货数量。只有正待交量进入摘要。退款退货保持待交量，已关订单退出供给，已确认关联补货单按自己的待交量计入。待检库存可用量按 Inventory 的放行状态确定。

Manufacturing 只净算计划法人的销售需求与采购在途。按租户使用 Master 已激活的 `PROCUREMENT/MATERIAL` 来源映射，先查原物料 ID，再查历史物料编码。两者都没有映射时用采购编码精确匹配计划 SKU。只有相同计划计量单位的数量进入本口径。缺少采购法人或物料范围、上游不可用时停止本次出具计划。实施先原位替换 Procurement，再替换 Manufacturing。对账估值仍使用 C-11。

## 10. WP-B06 付款审批启动和回执

付款共用版本化模型 `erp-payment-approval`，分类 `ERP_PAYMENT`。`ERP_SUPPLIER_PAYMENT` 的来源类型为 `SUPPLIER_PAYMENT`，`ERP_PROJECT_PAYMENT` 使用 `PROJECT_ADVANCE` 或 `PROJECT_REIMBURSEMENT`，`ERP_PAYROLL_PAYMENT` 使用 `PAYROLL_BATCH`。内部 `POST /api/internal/workflow/process-instance/start` 的业务键为 `{documentType}:{documentId}:{actionId}`。请求携带同一 `requestId`、已发布 `modelVersionId`、可信申请人以及 `paymentApproval`。

`paymentApproval` 携带单据类型、ID、动作、乐观锁版本、法人 ID 及编码、账簿 ID、币种和正数两位金额。Workflow 规范化金额后存 SHA-256。将原请求、业务键、发布版本、人员或金额替换成其他意图时返回冲突。同一有效请求返回已受理的实例。审批通过、驳回或撤回沿现有唯一完成事件，付款的 `paymentApproval` 回执额外包含请求 ID、模型版本、可信申请人及处理人、快照摘要。金额和其他财务输入由 Finance 权威记录。

### 供应商付款

`POST /api/finance/payment` 以未清应付账单建立草稿。申请人通过 `POST /api/finance/payment/{id}/submit` 提交 `actionId`、读到的 `version` 和 `bankAccountCode`。Finance 在本地事务冻结账单、供应商、金额、币种、银行科目、法人账簿和已发布模型版本，再以固定请求启动 Workflow。详情返回当前 `version`，有审批时返回 `approval` 中的请求、原动作、原单版本及回执。启动失败后，详情的 `approval.actionId`、`approval.documentVersion` 和冻结科目用于续接原申请。

Finance 消费 `workflow-domain-event` 的实际结果，核对请求、模型、申请人、处理人、摘要与实例后更新审批状态。`POST /api/finance/payment/{id}/confirm` 由独立出纳提交冻结科目、可核对的 `referenceNo` 和付款日期。有效执行在同一 Finance 本地事务内核销应付、写出账并按 P-04 入账。`bankOutflowId`、`voucherId` 和付款 ID 支持 B07 银行对账追溯。同一出纳按原账户、回执和付款日期重试返回原结果，输入变化返回冲突。

Finance 通过内部 `GET /api/internal/master/legal-entities/financial-access` 核实可信操作人在当前租户的启用财务法人范围。功能权限由 Auth 的申请、审批和执行岗位控制。历史已确认付款保留已有核销及凭证，未确认草稿进入当前审批流程。财务工作台显示申请和执行状态，Grafana `Service RED` 的供应商付款面板累计实际提交的状态变更。试点可使用启用的银行科目 `1002`，实际结算账户及银行回单按 B07 核准。

### 试点银行账户和标准化回单

`GET /api/finance/bank/account` 返回当前账簿、币种和批准的脱敏账户标识。`POST /api/finance/bank/account` 使用 `finance:bank:configure`、Master 财务法人范围、有效的银行科目和批准引用绑定一个试点账户。原配置同内容可查回，后续换户按批准的账户变更处理。

`POST /api/finance/bank/import` 沿用 `batchKey`、`accountCode`、`legalEntityCode`、`fileName`、`csv`。批准账户启用后，标准化 UTF-8 CSV 每行携带第八列 `accountReference`，提交的 `openingBalance` 和 `closingBalance` 来自受控文件。按同一法人、结算账号、账簿币种和期初加净收付等式验证。旧入口在未绑定账户时仍接受原七列内部文件，既有批次按原流水读取。正式银行文件的编码、列映射和授权样本随 B07-S01 核定，适配后的输入进入同一核对入口。

服务以文件 SHA-256 留证，以内容摘要及各账簿内的外部流水键去重。文件改名和相同流水重复输入沿原记录恢复。相同批次键异内容返回 409。跨批流水同键异内容保存 `DIFFERENCE` 批次，经批准使用 `/batches/{id}/discard-difference` 处置。操作审计保留记录 ID 与执行身份。受影响的待处理批次和未达行按会计截止日进入关账检查。

`GET /api/finance/bank/lines/{id}/candidates` 按原行核对已确认收款或供应商实际银行出账。已入账的供应商退款返回 `SUPPLIER_REFUND` 候选与原凭证。绑定账户的回单按原银行参考号、法人账簿、方向、科目、币种及金额查找可匹配的来源，每笔现金动作只能匹配一条回单。匹配和撤销在开放期更新对账事实，相同动作重放复用原结果。撤销退款匹配只调整对账状态，沿已入账的退款候选重新匹配同一回单。先应用 Auth 0035 和 Finance 0027，再部署兼容 Finance 和财务工作台。确认供应商退款前另应用 Auth 0038、Finance 0034。

### 项目借支与报销付款

Finance 保留项目原单核准及报销应计凭证。`POST /api/finance/project-advances/{id}/payment-approval` 或 `POST /api/finance/project-reimbursements/{id}/payment-approval` 由原申请人提交 `actionId`、原单 `version` 和 `bankAccountCode`。Finance 关联原单核准实例，按当前借支额或已核销后的报销净额冻结法人、账簿、币种和银行科目，再通过 `ERP_PROJECT_PAYMENT` 启动固定审批。净额为零的报销可继续追溯原核销和应计凭证。

`POST /api/finance/project-advances/{id}/pay` 和 `POST /api/finance/project-reimbursements/{id}/pay` 由独立出纳执行。提交 `actionId`、实际 `paymentRef` 和 `paymentDate`，如提交 `bankAccountCode` 或 `amount` 须与批准快照一致。旧借支入口仍接受原请求字段。已入账的历史借支可用原付款引用查询其执行结果。执行事务保存唯一银行出账、现金凭证、出纳和输入动作。同一出纳按相同动作和回单重试复用原结果，其他人员或变动输入返回拒绝。

技术试点的借支凭证借 `1222` 贷 `1002` 300.00。报销业务核准时借 `6601` 400.00、贷 `1222` 300.00 及 `2211` 100.00，核销行引用同一张凭证。出纳支付报销净额借 `2211` 贷 `1002` 100.00。两次出账合计 400.00。报销费用在业务核准时归集一次，付款记录用于现金追溯。P-16/P-17 的生产适用科目、样例和生效范围随专项财务签核。

`GET /api/finance/project-payments?projectId=` 提供原单和项目标识、业务与付款批准实例、核销金额、应计及现金凭证、银行出账和回单引用。Project 校验项目成员或所有权，Master 校验财务法人。Finance 的银行出账用 `payment_source` 区分 `PROJECT_PAYMENT` 与 `SUPPLIER_PAYMENT`。B09 可沿原单、核销和凭证复核项目成本及现金结果。观测入口为 Grafana `Service RED` 的项目付款面板。

## 11. WP-B10-S01 休假提交与回执

`POST /api/hr/leaves` 使用当前租户和可信提交人。代提交须有休假管理权限及员工访问范围。相同 `actionId` 重试时核对原员工、假别、日期及说明。在原单本地保存成功后，HR 以 `HR-LEAVE-{leaveId}` 请求 Workflow 专用模型。缺岗或暂时无法确认启动的申请保留为 `SUBMITTED`，并提供 `approvalStartErrorCode` 和针对原提交人的 `approvalRetryable`。`POST /api/hr/leaves/{id}/retry-approval` 按原业务动作及已保存的快照恢复。

新单完成时，HR 按原动作、实例、模型版本、审批人和冻结的组织法人摘要核对 `leaveApproval` 回执。在同一 HR 本地事务中锁定申请和年度余额，在批准时扣减一次。启动响应丢失后，匹配已提交快照的可信回执可补齐原审批实例。历史 `HR_LEAVE` 按原实例处理。可见结果包括原单状态、流程引用及年度余额，Grafana `Service RED` 可按启动、待恢复失败、审批结果和原回执重放查看。 [Workflow 规则](../../workflow.md#62-erp-专用休假模型)

## 12. WP-B02-S02 外部税务配置和票据核对

| 契约 | 入口与唯一键 | 边界 |
| --- | --- | --- |
| C-21 财务配置发布 | `GET/POST /api/finance/tax/configurations`。Finance 发布 `finance.tax-configuration.published.v1` 到 `finance-tax-configuration-event`，来源按租户和配置 ID 接收。 | 财务岗位依据同法人核准引用和有效窗口发布不可变版本。发布及 Outbox 在一个本地事务。Procurement 与 Sales 各用自有 Schema 保存对应方向版本。 |
| C-22 受控票据核对 | `GET/POST /api/finance/tax/receipts`，键为租户、账簿、平台、外部票号及版本。 `GET /api/finance/tax/receipts/{id}/conflicts` 读取同版本冲突。 | 收件核对和正式应付、应收、贷项过账各由 Finance 执行，适用凭证依 B02-S03 与 B04-S03。 |

C-21 的配置包含外部平台、配置编码及版本、方向、票种、税码、币种、十进制比例和起止日。一个试点法人沿用一个平台。相同票种和税码的同方向生效窗口不得重叠。Finance 校验 Master 法人权限。采购及销售分别通过 `GET /api/procurement/purchase-order/tax-configurations` 和 `GET /api/sales/tax-configurations` 按币种读取本域已生效的投影。选定配置 ID 尚未到达或已过有效期时按原配置引用重试，源域无需同步查询 Finance。

采购直采和销售报价可选 `taxConfigurationId`。采购草稿可按已有更新权限提交 `taxSelections`，包括来源行 ID 与配置 ID。订单发出或销售报价确认时检查有效期。行快照在原单价及折扣后净额上按试点精度估算税额，保存净额、估算税额、价税合计和原配置版本。采购收货沿原数量，C-10 及 Finance 受控销售订单读取返回可空 `taxSnapshot`。未选配置的历史行继续使用原金额语义。含税行须走经核对票据的过账路径，原无税应付和应收入口拒绝这类行。

C-22 使用 ERP 归一化 JSON，由授权财务人员导入经映射的票据。输入保留原件受控引用、SHA-256、原票号及版本、方向、法人币种、往来对象、票种、三项金额和来源行。红字还保留原正向票号及退货动作引用。原始文件真实性校验、平台字段映射及实际通道随 B02-S01 确认。通过原订单快照、合格净实收或销售交付净量核对，金额不符留差异。来源条件未齐时沿同版同内容恢复，同版本异内容留独立差异。已确认版本及原内容保持可追溯。红字的实际退货核对和贷项规则沿 B04-S03。

先应用 Auth 0036、Finance 0028/0029、Procurement 0011、Sales 0005。部署来源消费者和 Finance 核对端后，替换前端和发布首个获批准版本。服务标准标签、生产通道授权和隔离技术验收见 [业务交接](business/handoff.md)。

## 13. WP-B02-S03 已核对票据过账

| 入口 | 行为和授权 |
| --- | --- |
| `GET/POST /api/finance/tax/posting-rules` | `finance:tax:read` 查看版本，`finance:tax:configure` 发布已批准的账簿映射。发布绑定平台、生效日期、适用方向的独立税额科目及批准引用。版本只能向前发布。同版本同内容可重放。一次发布可独立启用采购或销售方向。 |
| `POST /api/finance/tax/receipts/{id}/post` | `finance:tax:post` 提交已核对的 `contentSha256` 和 `evidenceRef`。核对法人、账簿、票据会计日、有效映射与来源可开票量。放行后返回凭证 ID、规则版本、批准引用、涉税依据和过账时间。已提交的同版本和同依据重放返回原凭证。 |
| `GET /api/finance/tax/receipts` | 保留原核对状态及差异。新增可空 `posting` 和 `postingFailure`。已过账记录可按现有凭证权限下钻。 |

同一票据按来源订单登记往来子账。采购复用合格实收和零容差匹配，销售复用有效净交付及数量额度。子账头金额使用含税额，明细与匹配分摊保留净额。单张票据的子账、唯一凭证、记录更新及 C-05 Outbox 在 Finance 的同一事务提交。C-05 来源域为 `TAX_RECEIPT`，来源动作为票据 ID，过账类型为 `TAX_PURCHASE_INVOICE` 或 `TAX_SALES_INVOICE`。

本步提供已批准可抵扣采购和当期确认销项的销售路径。其它税额处理按实际主体规则及生效条件启用。失败后保留核对结果和错误原因，授权人员可沿原票据恢复。原入账关联、账期和子账共同限制通用冲销，红字和贷项按业务专用入口接续。

### 采购红字与库存退货

采购红字复用 `POST /api/finance/tax/receipts/{id}/post` 及 `finance:tax:post`。提交原内容摘要和已批准的涉税依据，并以 `creditTaxTreatment=UNCLAIMED_INPUT_VAT` 确认原税额尚未用于申报抵扣。适用红字与退货同一开放月份。跨期或已申报抵扣的场景按实际获批税额处置接续。

原未清应付只冲减到零。红字余额对应已付款时，提交 `creditRecovery.method`（`REFUND` 或 `OFFSET`）、获批的专用待收 `accountCode` 和 `approvalRef`。Finance 在原应付锁内核对同账簿已确认的付款分摊及原凭证，并控制累计待追回金额。贷项凭证在同一事务内借记已批准的待收科目，保留原现金及付款分摊。退款到账和跨单抵扣分别沿后续实际授权依据接续。抵扣需按适用制度核对可执行的抵销权和结算安排。 [财政部金融工具列报准则](https://kjs.mof.gov.cn/zt/kjzzss/kuaijizhunzeshishi/201709/t20170907_2694118.htm)

Finance 以 `returnActionId` 关联 C-14 的原 Inbox，校验法人币种、库存移动、收货和采购行。红字须匹配同平台的唯一已过账原票、原采购行、原应付以及累计可贷金额。子账保留原账单与采购行引用，减少应付和净匹配占用。混有未开票数量时，按原库存成本核对未开票部分的暂估额。在持有收件、匹配和期间控制权的本地事务内，保存贷项、凭证、C-05、票据过账和异常解决结果。C-05 沿用 `PROCUREMENT_RETURN + returnActionId + PURCHASE_RETURN`，供 Procurement 回写原退货单。

成功票据为 `CREDIT_POSTED`，明细增补 `supplierCredit` 原账单、原票、库存移动、税额处理、实际冲应付金额和已付款待办。待办显示处置方案、批准引用、金额及原付款凭证。未具备条件、同动作另一红字或同版本差异保留可核对状态。重试须使用原摘要、涉税依据以及原已付款处置，复用同一凭证。C-14 重放沿原 Inbox，通用凭证冲销拒绝此类贷项。期间应付子账只纳入实际冲应付金额，历史全额冲应付记录继续使用原金额。新增待收控制项按批准科目从原贷项核对总账。

`POST /api/finance/tax/receipts/{id}/refund` 用 `finance:tax:recover` 和 `finance:bank:match` 提交 `actionId`、`bankLineId`、`evidenceRef`。执行人核对到账归属和批准依据。Finance 从已绑定账户导入的同一账簿未匹配入账行提取金额和实际日期。匹配、结算记录和凭证在同一事务内保存，借银行存款、贷原待收科目。每条到账回单只生成一笔退款结算。

`POST /api/finance/tax/receipts/{id}/offset` 用 `finance:tax:recover` 提交 `actionId`、目标 `invoiceId`、十进制 `amount`、`businessDate` 和生效的抵扣 `evidenceRef`。核对同一账簿、供应商、币种和另一张应付账单可用余额后，借应付 `2202`、贷原待收科目并更新目标应付子账。抵扣依据应证明本次已实际生效，财务核对适用的抵销权和结算安排。 [财政部金融工具列报准则](https://kjs.mof.gov.cn/zt/kjzzss/kuaijizhunzeshishi/201709/t20170907_2694118.htm)

两条路径沿贷项已批准的方式执行，可分次在实际开放日期结算，累计金额受贷项待收限制。相同动作重放复用原结算和凭证，任何金额、来源或批准依据变动返回冲突。票据明细 `supplierCredit.recovery` 增加 `outstandingAmount`、`settlements` 及 `PARTIAL`、`SETTLED` 状态。应付和待收控制额按实际生效日期与凭证核对。已入账的结算凭证须与原回单或应付核销一并核对，通用冲销入口拒绝单独冲销。先应用 Auth 0038 与 Finance 0034，再替换 Finance 和前端。授权与真实回单、抵扣结算依据仍随 B04 和 B07 正式验收核查。

## 14. WP-B02-S04 外部票据批次对账

`POST /api/finance/tax/receipts/reconciliation/preview` 使用 `finance:tax:read` 与现有法人账簿授权。请求为经过批准映射的 JSON，`scope` 固定批次、平台、法人、币种、会计期间、开票范围及票种。按采购或销售单独核对时可填 `direction`，省略时纳入两个方向。开票范围至多 31 天且截止日不晚于外部导出时间。每批可提交至多 1,000 个有效票号，ERP 候选版本过多时按开票窗口或票种拆分范围。

以下为隔离销售样例。正式运行按平台核准的清单和交接依据填写，`sourceSha256` 引用受控外部源文件的摘要。

```json
{
  "scope": {
    "batchKey": "S04-PILOT-2026-11",
    "legalEntityCode": "LE-PILOT-01",
    "providerCode": "ERP-B02-S02-PILOT",
    "currencyCode": "CNY",
    "accountingPeriod": "2026-11",
    "invoiceFrom": "2026-11-22",
    "invoiceThrough": "2026-11-22",
    "invoiceTypes": ["PILOT-ZZ"],
    "direction": "SALE",
    "exportedAt": "2026-11-23 15:00:00",
    "evidenceRef": "S04-PILOT-RECEIPT-LIST",
    "sourceSha256": "0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a"
  },
  "receipts": [
    {
      "externalReceiptNo": "ERP-B02-S02-OUT",
      "receiptVersion": "v1",
      "direction": "SALE",
      "kind": "INVOICE",
      "invoiceType": "PILOT-ZZ",
      "invoiceDate": "2026-11-22",
      "netAmount": "540.00",
      "taxAmount": "70.20",
      "grossAmount": "610.20"
    }
  ],
  "handoff": {
    "reference": "S04-PILOT-HANDOFF",
    "evidenceRef": "S04-PILOT-RESPONSE",
    "status": "ACCEPTED",
    "groups": [
      {
        "group": { "direction": "SALE", "kind": "INVOICE", "invoiceType": "PILOT-ZZ" },
        "count": 1,
        "netAmount": "540.00",
        "taxAmount": "70.20",
        "grossAmount": "610.20"
      }
    ]
  }
}
```

每个外部票号保留一个有效版本，红字携带 `originalReceiptNo`，金额为带方向的十进制字符串。双方均有原件摘要时可在行中填 `originalSha256`。回执汇总须覆盖同一批票据，按方向、正向或红字、票种列张数和票据三项金额。尚无回执时可省略 `handoff` 并先核对票据。原件真实性、回执状态及申报金额口径按获准的外部通道和责任人复核。 [财政部电子凭证会计数据标准](https://kjs.mof.gov.cn/zt/kuaijixinxihuajianshe/dzpzkjsjbzshsd/sjbz/202505/t20250519_3964020.htm)

Finance 在同一只读快照中按票号核对外部有效版本、ERP 票据及凭证，另列两侧缺票、未核对、未过账、版本和金额不符、凭证失效及入账期间不符。汇总按外部清单、ERP 有效入账和外部交接分别计数与合计。返回 `ALIGNED` 或 `REVIEW_REQUIRED`、输入清单摘要、ERP 核对时间及逐笔引用，工作台可下载 JSON 并下钻凭证。正式财税验收以获准原件和责任人对同一批次的核签为准。

先应用 Auth 0037 和 Finance 0030，再按标准镜像替换 Finance 与前端。种子目录包含操作权限，实际适用税额科目和生效规则由获批主体提供。 [实施](business/WP-B02.md#wp-b02-s03-将核对通过的票据接入应收应付) · [证据](../../evidence/erp/business/WP-B02/S03.md)

## 15. WP-B12-S03 内部财务报表与下钻

沿用 `finance:report:read`。查询从可信租户和配置的启用账簿确定法人及本位币。工作台“关账与对账”显示账簿、法人、会计截止及期间状态。

| 接口 | 参数和行为 |
| --- | --- |
| `GET /api/finance/report` | `periodCode` 定位会计期间。`balanceSheet` 是截至期末的余额，包含期初及已过账的结转。`unclosedProfit` 为截至该日尚未结转的损益，同时计入 `totalLiabilitiesEquity`。`incomeStatement`、`revenue`、`expense` 使用本期业务发生额，排除期初、损益结转及其冲销。兼容字段 `grossProfit` 返回该口径下的收入减费用。 |
| `GET /api/finance/report/statement-entries` | `periodCode`、`accountCode`、`statement` 必填。`BALANCE_SHEET` 沿科目读到期末，`INCOME_STATEMENT` 沿损益科目读取本期业务分录。`page` 默认 1，`size` 默认 20，最多 100。返回凭证编号、日期、来源动作、源单和本位币借贷金额。长整型分页元数据沿用后端线格式，工作台转换为分页组件所需的整数。完整凭证详情继续校验 `finance:voucher:list`。 |
| `GET /api/finance/report/trial-balance` 与 `GET /api/finance/report/drill` | 沿用同期间的全量试算与普通科目下钻，包含该期的损益结转。已有调用按原响应读取。 |

两张报表均按当前账簿的科目分类展示。普通反向业务在实际会计期间反映，历史已关账凭证可查。报表是 v1 试点内部口径，正式对外报表和适用制度由业务签核确定。 [账务规则](accounting-rules.md#5-业务日期会计日期与锁期) · [B12 交付](business/WP-B12.md#wp-b12-s03-最终迁移独立替换和运行交付)

## 16. WP-B08-S04 关账查询与断点恢复

| 接口 | 范围与行为 |
| --- | --- |
| `GET /api/finance/closing?periodCode=YYYY-MM` | `finance:report:read` 查询当前账簿的 `periodCode`、`periodStatus` 及关联 `batch`。`OPEN` 查最近受阻批次，`CLOSING` 查核对中的批次，`CLOSED` 查已结束批次及结转凭证。历史期间可能直接返回 `batch=null`。旧已关闭批次的凭证引用可按关账源键只读恢复。 |
| `POST /api/finance/closing` | 沿用 `finance:closing:execute`、`periodCode`、`batchKey` 和原有结转、期间锁与幂等语义。受阻批次返回 `BLOCKED` 及原因，期间回到 `OPEN`。完成状态为 `CLOSED`。 |

财务工作台读取服务器状态和核对详情。受阻或检查中时使用原 `batchKey` 接续。没有既有批次时按所选期间生成稳定的界面批次键。刷新和提交后从账簿重读状态，已关账期间显示已有结果及适用凭证。制造正式月结遵循获批期初、费率、差异处置和实际账期截止。 [制造月结](business/WP-B08.md#wp-b08-s04-制造-2026-11-月结与业务确认) · [原关账计划](WP-203.md#wp-203-s02-关账报表与全链验收)

关账状态提供 `periodEnded` 和 `earliestClosingDate`。按服务业务时区，当前日期超过期间末日后方可开始关账。期末当天仍可预查，开放账期的提前提交返回业务码 409 并保留期间、凭证及批次。早期版本留下的同键提前检查，可恢复为 `BLOCKED` 并将期间释放回 `OPEN`。已完成的历史批次继续按原键回读。

`INVENTORY_GL` 在核对金额外，还检查 Finance 已登记的 C-04 库存事件和 C-14 退货事件。按租户、有权账簿和业务日期核对截至期末的未完成收件，显示待过账笔数和首条收件 ID。已有凭证或已作无需过账处理的收件，以及可证明属于其他法人或期末之后的动作，从该项排除。在制事件继续按同范围纳入 `WIP_CONTROL`。范围无法核实的收件保留阻塞。写入结转和关账快照前再次检查同范围收件，受阻后按同一关账批次接续。没有关联收件的财务异常继续使用已有异常门。 [原月结验收](WP-203.md#wp-203-s02-关账报表与全链验收)

`RECEIPT_ACCRUAL` 按账簿、本位币和会计截止日，以贷方为正核对收货暂估 `2202.01`。合格入库和放行取同动作 C-04 已过账收件的库存价值，账单取采购行匹配分摊的未税金额，退货取已过账 C-14 的原成本并扣除已核对红字的未税贷项部分。已收未开票额可留至后续期间，后续账单、退货和冲销从实际会计日期起生效。逐张核对暂估凭证与明细的金额。暂估明细呈借方余额或个别凭证有差异时，保持期间开放。缺少可信来源的历史凭证或期初暂估须先核对所涉明细，保留原关账快照及凭证。工作台沿用核对列表及 `2202.01` 科目凭证下钻。

Finance 通过 `GET /api/internal/procurement/purchase-orders/closing-stock-actions` 和 `GET /api/internal/sales/orders/closing-stock-actions` 核对已在来源服务受理的动作。接口沿用内部服务认证，核对请求头与参数的租户，按 `legalEntityCode`、`asOfDate` 及可选 `fromDate` 查询各自的源单和本地回执。已启用的账簿切换日作为起点。响应包含范围、动作总数、待回执数、首项及来源水位。采购以收货业务日和退货原请求日为准。销售使用已登记的履约业务日，日期缺失时从同一库存移动和来源动作的 C-04 收件回读。切换前旧历史沿已批准证据核对，其余无法核实业务日的已提交履约保留为待核对。

已确认待检收货以库存到货回执完成本次核对，合格收货核对直接入库或放行结果，退货核对原请求的库存确认。销售交付和销退使用原履约库存引用。需入账的动作须有截止期间内的有效 C-05 凭证回执，零成本动作以库存结果核对。Finance 在关账核对与结转前分别读取源域水位。来源缺回执、范围无法验证或水位有变化时保持 `BLOCKED`，继续沿同一关账批次补齐回执。部署先更新 Procurement 和 Sales 的只读接口，再更新 Finance。

新完成的关账批次在期末凭证和锁期的同一事务中保存 `reconciliationSnapshot`，包含实际核对的各项金额、状态、说明、期间和凭证水位。原批次查询与同键重试读取已保存的快照。工作台默认展示有记录的关账快照，随时可切换到 `GET /api/finance/report/reconciliation` 的实时复核。早期批次的完整快照字段为空，仍可回查原结转凭证、期间状态及其留存的在制快照。

## 17. WP-203-S01 库存期初导入与控制核对

| 接口 | 范围与行为 |
| --- | --- |
| `POST /api/finance/opening/inventory` | `finance:opening:inventory` 提交与已过账总账期初相同的 `batchKey`、试点 `warehouseCode` 和 `lines`。Finance 从原凭证取得法人、本位币和业务日，锁定过账日对应会计期，将库存行金额合计与同凭证 `1405` 借方减贷方核对。首期一次覆盖账簿配置的试点仓。 |
| `GET /api/finance/opening/inventory?batchKey=...` | `finance:opening:list` 查询同批的总账控制额、凭证及库存回执。`PENDING` 表示库存回执尚缺，`MATCHED` 表示凭证、法人、仓库、本位币、日期和金额相符，`BLOCKED` 表示回执与凭证不符。该状态供整体开账验收引用。 |

每批最多 200 行。每行必填旧账 `sourceDocumentId`、`sourceLineId`、`skuCode`、`baseUnit`、正数量 `quantity` 和非负估值 `value`，可附 `batchNo` 和 `expiryDate`。数量最多六位小数，估值最多两位小数，均传十进制字符串。导入适用于获批可用库存。Inventory 通过 Master 批量核对启用的法人、SKU 和基本单位。同一仓库与 SKU 的多行可含不同批次，同批号的有效期须一致。已有余额、流水或批次的库存位置拒绝初始化。

Finance 通过受控内部入口交 Inventory 写入。Inventory 在本地事务保存余额、可用批次、`OPENING` 流水及原凭证关联。C-11 从业务日起计入该流水，库存期初不发布 C-04，`1405` 以原总账期初凭证为准。原批次的重放返回同一回执，行顺序与等值小数格式可变化；原键内容变化、源行复用或首次写入未开放期间均拒绝。响应不明时从 `GET` 查询回执，再按原键恢复。账务启用还需核对未清往来、未结订单、资产和受控切换水位。

先应用 Auth 0039、Inventory 0013 和 0014，再依次替换 Master、Inventory 和 Finance。监控在 Grafana 的 `omni-prometheus` 按 Finance 与 Inventory 对应期初请求筛选，源行及凭证通过回执和 Trace 定位。 [实施与交接](business/WP-B11.md#wp-203-s01-期初和未结导入补验)

## 18. WP-203-S01 未清往来导入

| 入口 | 契约 |
| --- | --- |
| `POST /api/finance/opening/subledger` | 传入原总账 `batchKey`、`sourceSystem`、`receivables` 和 `payables`。每个清单最多 100 张原账单，允许一侧为空。每张提供来源单 ID、原账单编号、已映射伙伴 ID、单据日、到期日、原金额和切换前已核销总额。已核销金额非零时提供 `settlementRef`。金额采用正向本位币口径及两位小数。 |
| `GET /api/finance/opening/subledger?batchKey=…` | 返回 `PENDING` 或以原凭证和导入快照核对的 `MATCHED`、`BLOCKED`。回执包含 `1122`、`2202` 控制额、来源映射及未清余额 ID。导入时点的金额可复核，收付款后的余额走现有应收应付入口。 |

两个入口核对 `finance:opening:subledger` 和财务法人范围。Finance 按源凭证取得账簿、法人、本位币和切换日，经 Master 核对客户身份，经 SRM 核对供应商身份。首次导入在原凭证所属开放期写入，原单金额减切换前已核销金额须大于零，按应收和应付分开核对。凭证、清单和子账由 Finance 管理。新子账沿用原总账凭证，账单标为 `OPENING`，后续实际收付款适用原核销和审批入口。

同键同内容返回原回执。清单顺序和等值金额格式可以变化。来源重复、金额差、无效伙伴或已锁期的首次导入被拒绝。导入拒绝时整批回滚。已关联未清的期初凭证与子账按同一会计事实核对，独立冲销会被拒绝。期初未清额只在对应总账凭证入账日起进入报告，实际收付款在自身有效过账日抵减子账。正常收付的日期须在切换日或之后。

先应用 Auth 0040 与 Finance 0035，再原位替换 Auth 和 Finance。Grafana 按 Finance 的期初导入 URI 观察实际请求，Grafana/Tempo 可定位 Finance 至 Master、SRM 的身份核对。 [实施与交接](business/WP-B11.md#wp-203-s01-期初和未结导入补验)

## 19. WP-203-S01 未结采购与销售订单

| 入口 | 权限与产物 |
| --- | --- |
| `POST /api/procurement/purchase-order/opening` · `GET /api/procurement/purchase-order/opening?batchKey=…` | `procurement:purchase-order:opening`。Procurement 保存本域清单回执和已批准的待交订单。校验收货条件、责任岗位、SRM 供应商、采购物料，以及 Master 中可用于同法人库存的同名 SKU 和基本单位。 |
| `POST /api/sales/order/opening` · `GET /api/sales/order/opening?batchKey=…` | `sales:order:opening`。Sales 保存本域清单回执和待交付订单。Master 核对客户、SKU 和基本单位，订单保留旧账来源和切换日。 |

同一法人、币种和切换日可复用一个批次号，两个服务分别核对和记录原键。每域清单包含来源系统、批准引用、订单笔数、待履约明细行数和未税控制金额。每张旧单提供原单 ID 和编号、单据日、映射伙伴、各行原 ID、映射物料或 SKU、项目与适用税务版本。首期清单每域最多 30 张、合计 200 行。采购使用四位未税金额，销售按现有两位未税金额及折扣核对。

每行满足原数量等于已履约量、已核销量与待履约量之和。已履约或核销量有来源依据。回执保留已结原行和剩余原行。待履约部分形成现有订单及订单行，后续正常收货、交付和开票从该份余额开始。切换前已处理的库存、应收、应付和凭证沿原账及期初链追溯，切换清单包含跨期尚未处理事项的批准处置依据。

核对失败时本域事务回滚。相同批次及内容返回原回执，重排明细或等值小数仍可重放。同一来源单及法人只能在该域导入一次。后续查询使用原批次查看固定的来源映射，以现有订单接口读取当前履约量。采购沿用独立质检和三单匹配，销售按实际交付开票。新收货、销售交付及两域账单使用不早于切换日的业务日期。销售分次使用预留时保留剩余量和原移动 ID。

先应用 Auth 0041、Inventory 0015、Procurement 0012、Sales 0007 及两域本地回执表。按 Inventory、Finance、Procurement、Sales 的顺序替换应用，再复核标准前端和 Gateway。Grafana 按采购与销售的 `opening` 请求观察，Tempo 串起主数据、供应商、收货及库存调用。 [实施与交接](business/WP-B11.md#wp-203-s01-期初和未结导入补验)

## 20. WP-203-S01 固定资产期初及接续折旧

| 入口 | 权限及产物 |
| --- | --- |
| `POST /api/asset/asset/opening` | `asset:asset:opening`。核对同租户的启用法人、本位币、办理范围、管理人和管理部门，在 `omni_asset` 创建实物卡。`IN_USE` 须带已核定的使用人、部门及原分配日期。标准台账详情展示旧卡来源。 |
| `GET /api/internal/asset/opening-cards/{id}?tenantId=…` | 内部令牌与显式租户必须一致。Finance 读取有效实物卡、原卡引用、法人、切换日和原值。 |
| `POST /api/finance/fixed-assets/opening` · `GET /api/finance/fixed-assets/opening?batchKey=…` | `finance:opening:asset` 和 Master 财务法人范围。沿原总账 `batchKey` 读取凭证、控制额及资产回执。正向控制额等待录入时为 `PENDING`，对账后为 `MATCHED`，缺少适用控制额为 `NOT_APPLICABLE`，异常控制额为 `BLOCKED`。 |

实物输入包含法人 ID、切换日、来源系统、旧卡 ID 与编号、来源引用，以及实物状态和原台账资料。旧卡按租户、法人、来源系统和原卡 ID 唯一。金额使用两位小数的十进制字符串。同源相同内容复用原卡；需要更正原值或币种时保留实物与财务来源，按批准的切换更正处理。既有实物操作继续沿台账权限与状态执行。

财务每批最多 100 张，逐卡记录实物卡 ID、原值、累计折旧、累计减值、净值、残值、预计总寿命、剩余月数、原资本化日和折旧起始日、旧账已核对截止月、折旧口径版本及旧折旧明细引用。当前试点覆盖累计减值为零的既有直线折旧资产。旧账核对至切换所在月的上一个月；月中切换持有已核定本月折旧时可申报至本月。首个新账折旧月紧接确认的旧账截止月。已提足折旧的在用卡可接续原值、累计折旧及残值，剩余计划为零。

Finance 逐卡匹配 Asset 来源、法人、币种、切换日及原值。清单原值和累计折旧分别核对原 `OPENING_BALANCE` 凭证的 `1601` 借方差额与 `1602` 贷方差额。资产、接续计划和冻结回执使用 Finance 同一事务。期初重放返回原冻结回执，调整行序或采用等值金额文本仍可重放。总账期初凭证已被资产引用时，独立冲销被拒。后续折旧和处置沿既有正常入口进行，并追溯到同一实物卡和原凭证。

按 Auth 0042、Asset 0005、Finance 0036 执行正式前向迁移。先替换 Auth 与 Asset，再替换 Finance。Grafana 使用两个期初 `POST` 路径，Tempo 关联 Asset 至 Auth/Master 及 Finance 至 Asset/Master 的核对。 [实施与交接](business/WP-B11.md#wp-203-s01-期初和未结导入补验)

## 21. WP-203-S01 账簿期初切换控制

| 入口 | 操作及结果 |
| --- | --- |
| `POST /api/finance/opening/cutover` | 提交 `cutoverKey`、`openingDate` 和 `freezeRef`。授权人登记已批准的静默窗口。核对切换日所在开放期和已有凭证，成功后记录为 `FROZEN`。同一登记按原键重放。 |
| `GET /api/finance/opening/cutover/{cutoverKey}` | 查询本法人账簿的当前状态、最近一轮核对、操作人和水位。 |
| `POST /api/finance/opening/cutover/{cutoverKey}/verify` | 传入批准清单 `approvalRef`、应有的总账批次 `ledgerBatchKeys`、批准的借贷控制额 `totalDebit` 及 `inventory`、`subledger`、`assets`、`procurement`、`sales`。逐域回查实际回执，记录 `BLOCKED` 或 `READY`，过账继续冻结。 |
| `POST /api/finance/opening/cutover/{cutoverKey}/activate` | 使用同一结构重新核对。六项均相符后以同一事务写 `ACTIVE`、清单摘要、启用人、时间及凭证水位。同一摘要重放返回冻结回执。 |

四个入口均校验 `finance:opening:cutover` 与 Master 的财务法人访问范围。库存控制含同批键、批准行数、数量及价值，同时读取本仓切换日 C-11 并核对 `1405`。往来控制含同批键及应收应付各自的行数和金额，核对 `1122`、`2202`。固定资产核对实物来源回执、卡数、原值、累计折旧及 `1601`、`1602`。采购和销售各核对当日全部切换回执的批准引用、订单数、待履约行数及未税金额。某类确无期初明细时提供经批准的零控制额，库存仍核对 C-11，订单仍读取该日全部回执。

冻结登记和启用复用现有期间锁。切换日及之后的普通凭证和关账返回业务码 `423`。冻结时允许走正式总账期初接口及对应的子账导入。错录的同日起始凭证，在尚未关联库存、往来、资产明细时由持有冲销权限的人员沿原凭证作同日反向更正。新账启用后保持批准快照，原批次可回查和重放，新增期初及其独立冲销由正式更正程序处理。各业务域按批准的静默窗口停写，切换表控制 Finance 凭证及关账。

采购和销售的内部 `opening-receipts` 端点按可信租户、法人和切换日期返回摘要，受内部令牌与角色保护。新凭证及关账须经 Finance 现有入口。应用 Auth 0043 和 Finance 0037，替换 Auth、Procurement、Sales，再替换 Finance。 [实施与交接](business/WP-B11.md#wp-203-s01-期初和未结导入补验)
