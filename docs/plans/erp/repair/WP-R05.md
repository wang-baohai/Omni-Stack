# WP-R05 制造领退料及完工批次追溯

状态为计划执行。需求 FIX-08。前置 R01-S03。C-16 联调使用 R04 的 C-04 产物。交付 Inventory 实际批次分摊及 Manufacturing 消费结果，供 R08/R10。限 C-15、C-16、相应 Schema 前向迁移和观察。保留当前估值、已过账历史、工单任务、质检权限以及 Q-04/Q-13 的原决策。

最小阅读 [C-15/C-16](../contracts.md) · [WP-402](../WP-402.md) · [库存领退料](../../../../omni-backend/omni-inventory/src/main/java/com/omni/inventory/service/impl/InventoryOperationsServiceImpl.java) · [Inventory 批次结构](../../../../database/changelog/inventory/0007-warehouse-trace.yaml) · [制造执行](../../../../database/changelog/manufacturing/0004-execution.yaml)。

## WP-R05-S01 按契约领料并保存实际批次分摊

**需求映射**　FIX-08。默认 FIFO 与显式批次均能从库存动作查询实际扣减，冲突或不足时整笔回滚。

**现状与目标检查**　定位 `InternalInventoryController` 的 `/production-issues`、`InventoryOperationsServiceImpl#productionIssue/consumeBatches`、`InvBatch`、`InvStockBalanceMapper`、`InventoryOperationViews`。当前选取按到期日、ID，批次明细未从 helper 返回。先核对历史收货、创建时点和保质/质检可用性。

**开发范围**　Inventory 批次选择、余额、库存移动细项与 C-15 兼容响应。允许新增本 Schema 分摊表/字段。金额仍从已确认计价和移动价值取数。

**开发**

- **任务描述**　让 Inventory 原子扣减实际批次，并使相同动作可重读同一分摊。
- **具体任务项**　绝对稳定的 FIFO、锁、明细与单据一致性的校验。
- **代码编写步骤**
  1. 按租户、仓库、SKU 验证可用批次。显式批次保持指定校验。默认按可证明的原入库顺序及稳定 ID 排序，同步验证冻结、待检、到期和数量不足条件。若旧批次缺入库时点，使用核实有效的来源，否则提示数据缺口。
  2. 在共用余额写锁的范围内再校验批次数量及版本，按稳定顺序锁相应行。取用明细包含批次号或 ID、来源、此次数量及必要的价值快照。分别核对批次余额与流水汇总。对本来允许非批次管理的 SKU 维持其已定义行为，用明确类型表达。
  3. 保存移动、批次分摊、总余额和 Outbox 于同一事务。维持原既定总计价。若维护批次剩余价值，照现有有效成本快照和原规则，分摊数值总和可核对。旧移动中无法知道的分摊保留未知。
  4. C-15 优先复用现有响应/查询可表达的明细，否则拟增可选批次明细，保留原 movementId/unitCost/value。按 tenantId+actionId 重放读取原结果，多个请求竞争时依唯一键只扣一次。向 S02 交付样本与失败语义。

**验收步骤**　Docker MySQL 隔离夹具中较早入库的 A 有 3 件，后入库的 B 有 4 件，分别满足可用约束。容器内调用 `POST /api/internal/inventory/production-issues` 默认领 5，预期明细 A=3、B=2，剩余 A=0、B=2。设置有效期顺序与入库顺序相反以验证 FIFO。重复同动作无第二次扣减。一个超过可用批次的请求回滚且不留移动。预期证据 EV-R05-S01。

**完成与交接**　提供动作 ID、各分摊明细和 C-15 响应兼容结果，S02 直接使用实际批次。中途先查询已提交的移动和分摊。

## WP-R05-S02 复用实际批次明细退料并生成工单谱系

**需求映射**　FIX-08。退回按原可追溯分摊，工单谱系继承实际领退结果。C-16 仍按批准单位成本原子完工入库。

**现状与目标检查**　核对 `InventoryOperationsServiceImpl#productionReturn/productionReceipt/restoreBatch` 与 `ManufacturingExecutionServiceImpl#recordGenealogy`。当前多批次请求无真实明细可用，退料依原请求上的批次号。C-16 已有批次、成本与重复历史证据。目标是可从成品找到实际每个领料批次及对应退回。

**开发范围**　C-15 退料及制造动作/谱系；C-16 仅兼容验收。允许新增 Manufacturing 本地谱系分摊引用。库存/工单之间仅走 API，各自维护本事实。

**开发**

- **任务描述**　使用原领料分摊建立退料约束和正反向谱系。
- **具体任务项**　原动作关联、批次剩余可退值、多批次谱系和完工兼容。
- **代码编写步骤**
  1. 从 Inventory 原领料动作查租户、仓库、SKU 和每批扣减。退料使用同一锁顺序，校验输入或确定性使用原分摊可退数量。历史显式批次若确有可靠来源可复用。来源未知提示处理，禁止臆造一个原批次。
  2. 以原动作与退料动作唯一键原子更新余额、归还批次、记移动、分摊与 Outbox。部分退后再次退需扣除已返回数量。保持原已确认退料价值。
  3. 更新 Manufacturing 的 DTO、实际动作记录和谱系构造。用 Inventory 回应的实际分摊逐行关联工单和成品；已有显式批次兼容，旧记录缺证据时保留可识别状态。保持 Feign 超时、幂等和消息顺序。
  4. 按 S01 先在 Inventory 交付可选字段，后替换 Manufacturing。一轮 C-16 复用批准成本、质检放行和 R04 FG_RECEIPT 正例，不额外重复制造全功能测试。

**验收步骤**　复用 S01 领 5 的记录，明确退回 B 批 1 件，预期 B 从 2 到 3，来源分摊可定位。重复退回无新增移动，超过 B 原分摊可退量拒绝。用批准单位成本 15 的成品入库 2 件，预期增加 2/30.00、一个 `FG_RECEIPT`，谱系能从成品找到 A/B 及退料。Grafana 能筛出相关 Inventory/Manufacturing 操作并定位失败。预期证据 EV-R05-S02。

**完成与交接**　交付双向谱系样本、库存差额、迁移和 C-16 观测。恢复先核对退料原动作、实际移动记录和已写入谱系。
