# 修复涉及的服务与数据边界

沿用 [v0.1 的服务与 Schema](../boundaries.md)、[模块目录](../../../../scaffold/catalog/modules.yaml) 和 [架构事实](../../../architecture.md)。本次涉及现有服务内的修复和投影。以现有职责承接，可在各自事务内修复，无需额外微服务。MySQL 仍为本机标准 Docker 实例，持久化服务均占用自己的 Schema 和运行账号。共有实例的连接池总量、迁移锁、实例故障和磁盘是共同边界。R01 复核实际池配置及 `max_connections`，R09 复用标准资源。Redis 和 RocketMQ 复用缓存和异步消息职责。

| 服务 / Schema / 运行账号 | 权威事实与本次范围 | 跨域依赖、兼容和观测 |
| --- | --- | --- |
| Master / `omni_master` / `omni_master_app` | 法人、SKU 与映射权威。仅在核实现有只读入口覆盖不足时增加最小受控解析 | Inventory 通过受控 API 获取租户内权威映射。沿用 Master 管理端口与公共 Dashboard，检查新增调用错误和延迟 |
| Inventory / `omni_inventory` / `omni_inventory_app` | 库存、可用量、待检量、流水价值与批次分摊。同一事务写移动、余额、批次和对应 Outbox | C-04 生产者，C-11/C-15/C-16 提供方。保留旧代码字段和已发消息。观测估值失败、库存移送及 Outbox |
| Finance / `omni_finance` / `omni_finance_app` | 账簿、会计期间、凭证、子账、过账异常、项目利润和薪资凭证。项目可见范围由 Project 提供 | C-04 消费、C-05 生产，查询 C-11/C-17/C-20，提供 C-18/C-19。观测过账异常、锁期、对账阻塞 |
| Sales / `omni_sales` / `omni_sales_app`，Procurement / `omni_procurement` / `omni_procurement_app` | 各自拥有销售和采购源单。C-04/C-05 只在各自 Schema 记录可重建的来源投影 | 按现有事件路由、租户和来源动作关联。MQ/Outbox 面板可定位投影失败和消费积压 |
| Manufacturing / `omni_manufacturing` / `omni_manufacturing_app` | 工单、工序、质量、工单的实际批次谱系和成本归集。Inventory 仍是批次扣退的权威 | 调用 C-15/C-16，提供 C-20。观测待计成本、完工/退料异常与来源链 |
| Project / `omni_project` / `omni_project_app` | 项目成员和可见范围、工时确认及费率快照。同一权限口径用于原列表和 Finance 校验 | C-17 保持只读和游标。向 Finance 提供受控项目可见范围；加密通道和鉴权沿用现有内部约束。观测授权查询可用性和失败 |
| HR / `omni_hr` / `omni_hr_app` | 工资批次、批准汇总与交接状态。Finance 只记录已有规则下的凭证 | C-19 只发送必要汇总和动作键。独立持久化失败状态，按键重试或对账。观测失败、待处理及重试 |
| Auth / `omni_auth` / `omni_auth_app` | 用户、租户、角色和权限授权权威 | 原有可信身份链路、种子断言和账号回归。Workflow 审批保留在 `omni-workflow` |
| 正式迁移器 | 管理员连接用于结构、种子、运行角色和账号授权。各服务只写自己的数据和本地投影 | 现有 Liquibase 目标、种子校验和日志。迁移使用本机 Docker MySQL，运行账号按 R09 收敛 |

R04 由 Inventory 使用 Master 的内部身份查询记录新流水的稳定标识。标准 `full` profile 已包含两项服务，Inventory 启动依赖 Master 健康检查。每次调用带显式租户，连接超时 1.5 秒、读取超时 2.5 秒。确认的退货优先复用原移动的身份和币种快照。未解析的 ID 或旧采购未证明的金额币种保留空值。Master 的 Schema 由其自身查询，库存余额、流水与 Outbox 仍由 Inventory 本地事务提交。

禁止跨 Schema 直读直写、跨库 JOIN 或外键、共享事务或添加双写拥有者。API 与事件采用兼容变更，新增字段优先可选，部署先兼容读者和 Schema 后写者。本地事务与 Outbox/Inbox、业务动作唯一键和对账分担跨域一致性。超时或下游缺失时记录可重试、可定位状态。任何既定契约语义变化按原计划变更规则签核。

## 七项原则与证据

| 原则 | 本轮设计与验收 |
| --- | --- |
| 围绕业务领域建模 | Inventory 管批次扣退，Manufacturing 管谱系和工单，Finance 管账期与凭证，Project 管成员范围，HR 管批次状态。R03、R05、R06、R07、R08 验证各自不变量 |
| 自动化 | R01、R09、R10 复用 Docker 工具 runner、正式迁移、种子断言、健康检查和发布标识。新增注册点按受影响模块的目录、配置、预设、网关和权限同步 |
| 隐藏实现细节 | R04、R05、R06、R07、R08 使用既有契约和向后兼容字段，受控查询或投影取数。按跨版本消息与 API 样例验收 |
| 去中心化与自治 | 运行账号、Schema 与事实所有者保持独立。R04/R05 用本地事务与消息去重，R09 核对权限拒绝 |
| 独立部署 | R01/R04/R09 在同一 Compose 项目逐服务构建替换，旧消息兼容，迁移与服务启动顺序可核对 |
| 隔离故障 | R03/R04/R07/R08 使用期间锁、拒绝错误账簿、持久异常、有限重试或等待人工授权。R06 权限服务不可用时拒绝返回财务数据 |
| 高度可观测 | 每个业务 WP 用验收流量确认受影响指标与关键异常可定位。R10 统一检索 Grafana/Tempo/Loki、告警与基线证据，保留低基数标签和内部管理端口 |
