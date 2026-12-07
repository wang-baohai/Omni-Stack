# ERP 服务与数据边界 v0.1

本文件用于实施规划。`omni-master/inventory/finance/sales/manufacturing` 已交付并各有独立 Schema；`omni-project/hr` 仍拟建。当前执行状态见 [交接记录](handoff.md)。

## 服务与 Schema

| 建议归属 | 权威数据与事务 | 拆分依据 |
| --- | --- | --- |
| 既有 Auth、Base、Workflow、CRM、SRM、Procurement、Asset | 各自 Schema。Auth 管租户、用户、组织与权限，Base 管基础资料和平台任务，Workflow 管审批运行，CRM 管售前，SRM 管供应商关系，Procurement 管订单和收货事实，Asset 管实物卡及保管处置。 | 复用已交付能力，通过受控契约连接主数据映射、仓储和资产会计。 |
| 已建 `omni-master` / `omni_master` | ERP 法人、经营范围映射、SKU、单位换算、交易伙伴和历史 ID 映射。 | 共用主数据由唯一服务写入。ERP 法人与 Auth 部门树分别管理，账簿和交易状态由对应领域负责。 |
| 已建 `omni-inventory` / `omni_inventory` | 仓库、库位、实物状态、库存流水、预留、余额和估值。 | 数量、占用及估值要求本地原子更新，库存调拨与盘点可独立验收。 |
| 已建 `omni-finance` / `omni_finance` | 账簿、科目、期间、凭证、应收应付、核销、银行对账、预算和资产会计。 | 总账和子账在同一事务边界保持一致。模块内区分总账、应付、应收及资产会计。 |
| 已建 `omni-sales` / `omni_sales` | 报价、价格快照、订单、交付意图、销退及履约状态。 | 销售订单拥有独立生命周期。CRM 提供来源，库存履约和开票由各自领域负责。 |
| 已建 `omni-manufacturing` / `omni_manufacturing` | BOM、工艺、物料计划、工单及过程质检。 | 制造工单与过程质检先同域交付，库存和财务分别持有材料移动与会计记录。 |
| 后续新建 `omni-project` / `omni_project` | 项目、任务、工时、费率快照和成本追踪维度。 | 项目管理与财务费用过账有独立业务状态和权限。 |
| 后续新建 `omni-hr` / `omni_hr` | 员工、雇佣、考勤休假和批准的工资汇总。 | 员工档案权限独立于 Auth 登录和财务核算。 |
| Gateway 与跨域查询 | Gateway 无业务 Schema。查询由领域 API 或查询方自己的读模型提供。 | 跨域报表以授权投影、来源单据和对账水位交付。 |

迁移器通过 `MigrationTargetCatalog` 固定目标；已交付服务各用独立运行账号 `omni_<svc>_app` 且仅授权本服务 Schema，共享 `omni_app` 已收束。工具 Compose 将仓库可写挂载到 `/workspace`。隔离与授权由 [WP-004](WP-004.md) 处理，普通收货与资产候选契约的分流由 [WP-101](WP-101.md) 处理；project/hr 接入时沿用同一口径。 [模块目录](../../../scaffold/catalog/modules.yaml) · [系统架构](../../architecture.md) · [Docker 部署](../../docker-deployment.md) · [采购收货](../../design/procurement-design.md)

## 契约、权限与事务

- **公共入口。** 拟新增服务使用 `/api/<service>/...`，沿用 `R<T>`、分页、时间格式和内部令牌。写动作使用可信租户身份，校验法人和适用的仓库或岗位范围。权限码同步后端、前端、种子与断言。金额和精确数量采用十进制字符串，后端使用 `BigDecimal`。单据保留生效时的单位、价格、币种和会计规则快照。 [API 契约](../../api-contract.md) · [开发规则](../../../AGENTS.md)
- **采购与库存。** Procurement 拟发布独立的 `procurement.warehouse-receipt.*.v1` 绑定，区分到货、质检结果和退回请求。消息包含租户、法人、仓库、订单行、收货行、动作 ID、SKU、数量、单位和版本。Inventory 持有待检、放行、拒收和退回的移动、余额与估值。Asset 消费既有候选事件和回扫契约。普通库存、费用、资产或在建工程按照批准的分类进入单一过账路径。 [采购设计](../../design/procurement-design.md) · [资产设计](../../design/asset-design.md)
- **销售与财务。** CRM 赢单提供来源。Sales 由获授权操作创建或关联报价草稿并确认订单。库存预留、出库和退货由 Inventory 原子执行。Finance 按有效库存结果或已确认账单过账。付款确认、银行对账和核销分别记录，回单只核对已有现金动作。 [CRM](../../crm.md)
- **可靠交接。** 写入方在同一有效本地事务保存业务结果与 Outbox。消费方使用事件 ID 加业务动作唯一键防重，验证租户、来源和版本。乱序、锁期和重试耗尽进入异常处理。按来源动作核对待处理、失败、完成和冲销。 [消息可靠性](../../mq-reliability.md) · [Workflow](../../workflow.md)
- **数据隔离。** 业务持久化和真实数据库验证只使用标准本机 Docker MySQL。运行账号只访问本服务 Schema，正式迁移器凭据单独管理。业务服务不跨 Schema 直读直写、JOIN、建外键或借共享数据库事务协调跨域状态。查询通过 API、事件和授权读模型实现。共享实例仍须评估连接池合计与共同故障范围。
- **部署顺序。** 使用 Liquibase 前向变更和种子清单，先扩展兼容 Schema 或契约，再逐个替换生产者和消费者，完成回填和核对后收束旧兼容入口。按需要验证空库初始化、已有库升级、种子重放与历史数据兼容。发布前后核对在途消息和当前服务版本。按 [总览](README.md) 的 Docker 约束验证。

新服务初次交付时同步 Maven reactor、模块目录、预设、Compose、迁移目标、网关、权限种子、内部管理端口和观测配置。按适用范围验证独立替换、业务兼容和真实 Grafana 样本。

### 新服务首次接入顺序

1. 以 [脚手架开发指南](../../guides/scaffold-development.md) 为入口，核对生成器 dry-run 对服务 ID、依赖和目标文件的影响。拟新增服务沿用仓库的模块命名、基础依赖和分层约定。
2. 先接入服务骨架及自己的 Schema、迁移目标和运行账号，再按 WP 添加当前业务需要的表和接口。注册模块目录、预设和 Compose，让服务可以按标准项目启动。
3. 接入网关和现有身份链。给业务表提供与领域匹配的租户及范围规则。含 `@RequestBody` 的新服务接入 `XssConfigProvider`。写操作的 `@PreAuthorize`、权限种子、manifest 摘要、断言及前端 `v-permission` 同步更新。
4. 有可靠消息时按现有消息规范接入 Outbox/Inbox。发送方显式传入租户 ID。复用内部管理端口、抓取和已有 Dashboard，并让本 WP 的业务验收流量产生可核对的数据。 [仓库规则](../../../AGENTS.md) · [可观测性](../../observability.md)

## 七项微服务原则的证据

| 原则 | 实施及验收入口 |
| --- | --- |
| 围绕业务领域建模 | WP-003 核对业务和事务所有者，各业务 WP 用实际动作证明不变量。 |
| 自动化 | WP-004 与新服务 WP 核对模块目录、预设、编排、迁移、种子、构建和健康状态。 |
| 隐藏实现细节 | WP-101、WP-201、WP-402 验证契约版本、权限、兼容消费和旧资产事件。 |
| 去中心化与服务自治 | WP-004 检查 Schema 账号权限，各域检查业务事实唯一写入。 |
| 独立部署 | 标准项目内仅替换目标服务，核对迁移兼容顺序和镜像身份。 |
| 隔离故障 | WP-103、WP-203、WP-402 验证失败可见、重放幂等、对账恢复及共享 MySQL 的共同故障面。 |
| 高度可观测 | 各能力 WP 使用业务验收流量验证 Prometheus、Grafana，并检查适用的日志、Trace 和告警。 |

指标复用 Actuator/Micrometer、Prometheus 和现有 Grafana 面板。必要时按业务操作补可筛选视图。结构化日志、Loki、OpenTelemetry/Tempo 和 Alertmanager 沿用现有观测 profile、内部管理端口和安全边界。 [观测契约](../../observability.md)
