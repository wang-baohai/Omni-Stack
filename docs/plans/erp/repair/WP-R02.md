# WP-R02 C-11 历史库存估值

状态为计划执行。需求 FIX-02。前置 R01-S03。交付仓库和日期一致的库存汇总、明细和核对口径，供 R03-S02、R10。允许 Inventory 查询、必要的本 Schema 前向迁移和受影响的 Finance 调用适配。计价、过账科目、库存流水真实值和已过账历史按 [原规则](../accounting-rules.md) 维护。

最小阅读 [C-11](../contracts.md) · [WP-101](../WP-101.md) · [WP-203](../WP-203.md) · [执行约束](execution.md) · [估值服务](../../../../omni-backend/omni-inventory/src/main/java/com/omni/inventory/service/impl/InventoryValuationServiceImpl.java) · [Inventory 迁移](../../../../database/changelog/inventory/db.changelog-inventory.yaml)。

## WP-R02-S01 以同一仓库和日期重建估值明细

**需求映射**　FIX-02。历史库存数量、可用/待检/拒收和价值以同一截止口径计算，可由汇总追到 SKU 与有效流水。

**现状与目标检查**　`omni-inventory` 下的 `InternalInventoryController#valuation`、`InventoryValuationServiceImpl#valuation`、`InvStockMovement`、`InvStockBalance` 和 `InventoryViews` 是入口。历史汇总重算但明细从当前 balances 构建，待检默认为零。先将实际移动类型与 `InventoryReceiptServiceImpl`、`InventoryReturnServiceImpl`、`InventoryWarehouseServiceImpl` 和 `InventoryOperationsServiceImpl` 的事务写入对照实际符号和价值。

**开发范围**　Inventory 估值读取和必要的可重算截止数据。保留 C-11 的必填字段、十进制格式和现有当前余额模式，识别历史缺来源。涉及课税、盘盈盘亏科目、跨法人调拨留在原范围。

**开发**

- **任务描述**　使用同一明细来源生成历史 SKU 小计和仓库合计。
- **具体任务项**　截止条件、移动类型变化表、可核对的聚合、不可回推数据处理。
- **代码编写步骤**
  1. 在估值服务按可信租户和目标仓库加载管理范围。用应用时区确定日期，历史截止查询用 `business_date < 次日起始`，包含截止日前最后一笔实际记录。核对 SQL 索引并沿用 Mapper 的 Common 租户规则。当前与未来日期沿用现有当前余额兼容模式，明确返回实际口径，不能把当前结果当未来已发生事实。
  2. 为已存在的 pending、release、reject、sales issue/return、生产领退料、完工、移库、调整等列出数量分桶和价值变化，逐项从正常写入路径证明。待检放行在分桶间移动，避免数量相加两次。根据真实入库记录处理原期初和反向类型。谨慎区分盘盈盘亏的仓库事实和未签核的 GL 映射。复用已有值与计价，禁止从当前平均成本重算历史成本。
  3. 按 SKU 汇总。按旧 API 的小数精度输出，汇总由同一组明细求和。历史保留量等字段若缺完整来源，沿用已定义的缺失表示或提出兼容的可选可用性字段，使用调用侧可检测的状态。要补持久字段和索引时仅用新增 changeSet，已有事实能证明才回填。
  4. 给历史数据缺口保留可核对原因与来源键。对账调用方不能将缺口回落成当前余额或零。编制请求日期、实际口径和 DTO 前后对照给 S02。

**验收步骤**　在 Docker MySQL 两个历史日用两条收货线合计待检 4，先放行其中 3 件且确认单位成本 10，次日出库 1。D1 预期总数 4、待检 1、价值 30.00。D2 预期总数 3、待检 1、价值 20.00。对同一仓库、日期、租户逐 SKU 求和，两组均与顶层一致。用晚于 D2 的已登记新移动证明历史查询稳定。总数依据现有字段语义计及待检及拒收，保留量单独核对。容器内跑受影响测试 `./mvnw -pl omni-inventory -am test`，SQL/时点使用 R01 的隔离路径。预期证据 EV-R02-S01。

**完成与交接**　提供类型变化表、当前/历史响应样本、缺资料处理方式和查询入口。恢复时从已确认的移动类型及同一夹具继续。

## WP-R02-S02 验收 C-11 兼容与对账输入

**需求映射**　FIX-02。使 Finance 识别日期和库存估值边界，复验原历史缺陷与当前正常用法。

**现状与目标检查**　`OpeningClosingServiceImpl#reconciliation` 与 `InventoryInternalClient` 使用库存估值。当前历史样本为 `WH-PILOT-01` 的 2026-11-17，顶层 `30 / 3,000.00` 与明细 `37.7 / 458.50`。目标是有资料的时点自洽，缺资料的时点有明确结果。

**开发范围**　C-11 受影响调用处、版本兼容和必要指标。R03-S02 负责跨期 GL/子账算法。

**开发**

- **任务描述**　把估值口径贯穿生产者、调用端和证据。
- **具体任务项**　旧响应兼容、缺资料状态、当前/历史/未来请求行为、结构化观测。
- **代码编写步骤**
  1. 用 S01 的样本检查调用端 Feign DTO 是否能兼容新版可选字段与十进制字符串。Finance 读取响应时确认仓库和截止口径，处理下游失败与缺证据状态，提供给 R03。
  2. 保持当前正常口径，按契约记录未来日期在用的实际截止。日末 close 验收只使用业务上有效的 cutoff，补历史数据的批准需求交给原口径负责人。
  3. 沿用路径/结果低基数指标及结构化日志。异常可通过同一请求定位，避免在指标上增加租户、SKU、仓库 ID。用原历史样本复验时只读现有 Schema。
  4. 在标准 Compose 中按 R01 和 [执行约束](execution.md) 替换消费者和 Inventory。保留在途请求可解码。

**验收步骤**　使用容器内 GET `/api/internal/inventory/valuation`，核对 S01 两日、当前和缺资料实例。R01 若保留原审计快照，可重跑相关历史 GET 并保存可解释对比。依据当前实际数据逐 SKU 对账。Grafana 显示受影响 Inventory 请求的真实样本，关键失败有 trace 或日志。预期证据 EV-R02-S02。

**完成与交接**　下游拿到 C-11 请求、返回口径、已验证的有效日期及阻断示例，R03-S02 可据此接入。中断时按镜像和响应指纹重新配对。
