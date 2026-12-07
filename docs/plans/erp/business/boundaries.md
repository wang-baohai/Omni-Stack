# 服务、数据与部署边界

依据 [原服务边界](../boundaries.md)、[原 ERP 契约](../contracts.md)、[修复边界](../repair/boundaries.md)、[系统架构](../../../architecture.md) 和 [模块目录](../../../../scaffold/catalog/modules.yaml)。Schema 以 `MigrationTargetCatalog.java` 的目标和 Compose 实际配置核对。运行账号沿用正式迁移器发放的服务账号，`omni_<服务>_app` 为当前命名规则，验收用 `CURRENT_USER()` 与授权实际输出确认。

## 归属

| 业务事实 | 唯一写入服务与 Schema | 跨域契约 | 消费者与验收入口 |
| --- | --- | --- | --- |
| 租户、角色、组织、有效员工账号 | Auth · `omni_auth` | 受控身份组织查询、RBAC 权限种子 | Workflow 候选人及各域后端的操作权限和范围，见 B03/B06/B10 |
| 法人、仓库引用、SKU、伙伴主数据 | Master · `omni_master`。库存仓库运行事实归 Inventory | 现有内部身份、法人、SKU 查询 | 默认法人和仓库映射，见 B01/B12 |
| 审批模型与执行、候选人授权 | Workflow · `omni_workflow` | 已发布模型、流程启动和完成事件。自身业务状态由各域应用 | Finance 付款/盘点重分类，HR 专用休假。B05/B06/B10 |
| PO、收货、质检、退换货、待交与关单余量 | Procurement · `omni_procurement` | C-01/C-02/C-03/C-10/C-13 与原资产候选事件。C-21 的本地版本用于订单行税务快照 | Inventory 移动与 Finance 应付/贷项，见 B02–B04/B09 |
| 库存预留、批次、移动、余额、盘点确认、价值 | Inventory · `omni_inventory` | C-04/C-11/C-14/C-15/C-16，库存和暂估原来源引用，新增 ADJUST 认可动作 | Finance 调整、报表、成本及来源投影，见 B03–B05/B08 |
| 销售报价、合同口径内的订单/行、交付及销退 | Sales · `omni_sales` | C-07/C-08/C-09 及既有 Finance 内部履约读入口。项目引用和 C-21 来源快照兼容传递 | Finance 应收和项目归集，见 B02/B09 |
| 票据核对结果、权限内账簿、GL、AP/AR、核销、付款、银行对账、项目财务投影和工资过账 | Finance · `omni_finance` | C-05 过账投影、C-18/C-19、Workflow 完成事件，版本化外部票据/银行接入 | 来源单、台账、证据及月结，以 B02/B04–B10/B12 验收 |
| 资产实物、盘点和处置 | Asset · `omni_asset` | 原收货资产候选、处置及盘点事实。手工切换按内网端点提供同租户实物卡，Finance 独立保存固定资产子账、接续折旧和凭证 | B03 保护原资产候选链，B11 核对盘点和开账，B12 核对 `1601`、`1602` |
| 工序执行、质检、费率、成本归集和工单谱系 | Manufacturing · `omni_manufacturing` | C-15/C-16、C-20、版本化成本过账请求及 C-05 结果 | Inventory 领退完工移动、Finance 在制凭证，见 B03/B08 |
| 项目、成员授权、工时原始记录和确认动作 | Project · `omni_project` | C-17、`GET /api/internal/project/order-access`、C-18 下钻 | Sales/Procurement 校验选择人的项目权限和法人，Finance 读取已冻结的单据行引用，见 B09 |
| 员工、考勤、休假、余额、批准工资交接批次 | HR · `omni_hr` | Auth 账号/组织查询、专用 Workflow、批准后 C-19 | Finance 只收所需汇总和引用，见 B10 |
| 备案税务配置、开票/申报、薪资计算与权威回执 | Q-01 指定外部平台 | Finance 通过 C-21 发布获批配置版本，通过 C-22 保留票据原件引用及核对结果。B02/B10 记录签核格式、身份、回执和对账周期。 | 财税、HR 和 Finance 的业务证据，账号或原始资料在受控存储 |
| 银行原始回单 | Q-05 选定银行及一个试点账户 | 受控数据文件，B07 维护正式账户和导入规则 | Finance 批次、匹配、未达和银行账 |

复用上述服务和各自持久化 Schema。税务和银行适配是 Finance 内的模块，薪资提供方适配是 HR 内的模块，销售/采购项目维度分别在其单据内。Gateway、前端以现有路由和服务角色工作。领域内库存估值与移动一个事务，凭证、借贷分录、匹配/核销和对应过账回执由 Finance 在其业务事务中保护。C-22 的多来源订单在 Finance 分配到相应子账，共用一张按票据生成的凭证及 C-05 回执。采购红字在 Finance 关联原 C-14、票据和应付子账，同一退货动作形成一张凭证，并回写原采购退货。跨服务通过现有 Outbox/Inbox 或受控只读查询协调。各服务发布相应业务状态并持有可恢复的外部回执引用。 [红字契约](../contracts.md#采购红字与库存退货)

## 七项微服务原则与可验收证据

| 原则 | 本轮实现约束 | 映射与证据 |
| --- | --- | --- |
| 围绕业务领域建模 | 维持上述状态和事务所有权。审批完成、实际支付、库存移动及凭证分别有清晰含义。 | B03-S01/S02、B05-S02、B06-S01、B08-S03、B09-S01、B10-S01 |
| 自动化 | 用现有 Compose runner、Liquibase、种子清单、权限断言、健康检查。新增模块的菜单与指标配置纳入对应 WP。 | B01-S03、各功能 WP 和 B12-S03 |
| 隐藏实现细节 | 先扩展向后兼容字段和消费者。语义修改升版本，记录旧消息与无值存量的行为。 | B02-S02、B04-S02/S03、B08-S03、B09-S01、B10-S02 |
| 去中心化与服务自治 | 本服务 Schema 本服务写入。使用唯一来源动作、幂等和受权查询。 | B05-S02/S03、B06-S02、B09-S02、B10-S03、B12-S03 |
| 独立部署 | 固定服务及标签逐个替换。在途消息与迁移可兼容，先消费端后产生新事实。 | B01-S03、B04-S03、B08-S03、B10-S01/S03、B12-S03 |
| 隔离故障 | 明确超时、受控重试和业务差异状态。不可用的外部结果或缺归属事实进入本域待核对。 | B02-S02/S03、B05-S03、B06-S01、B08-S02、B10-S02/S03 |
| 高度可观测 | 现有 RED、JVM/连接池、Outbox 和 Workflow 看板先复用，必要时增加低基数业务操作视图。真实异常可按链路定位。 | 每个功能 WP 的验收与 B12-S03 |

## 替换与观测

1. 核对 `compose.apps.yaml`、`database/changelog/`、模块权限种子和应用配置，登记新增字段、旧调用行为与老流程实例。固定同名服务和应用镜像，避免同步服务环。Finance 读源域匹配、项目和截止时点投影。源域利用 C-05 或约定的状态回执更新结果，避免双向写链。
2. 先部署可读新旧版本的 Finance/Inventory/Workflow 等消费端，与 Auth 或正式迁移器交付的角色和字段核对。再启用 Procurement、Sales、Manufacturing、HR 的相应生产动作。最后按前端是否需要兼容降级决定更新时机。B02 外部配置、B06/B10 模型生效、B08 成本政策按实际开关逐个启用。
3. 连接池预算以各活跃服务配置、实际连接和 MySQL 容量盘点为依据。新模块复用连接池，核对并发增量和全项目峰值余量。同一 MySQL 节点与标准基础设施依旧是共享故障边界，断连时只保留可重试的本地记录。
4. 指标入口为 `observability/prometheus/prometheus.yml` 与 Grafana 的 Platform Overview、Service RED、JVM and Pools、MQ and Outbox、Workflow。每个功能 WP 指定具体业务操作。证据标出 Prometheus 抓取、Grafana 筛选条件、Tempo/Loki 异常关联及适用告警。
5. 切换期间由 Finance 锁定本账簿的期初启用及凭证入口，Inventory、Procurement、Sales 只返回各自受控回执。Asset 实物映射在固定资产导入时核对，由 Finance 保存同批原凭证关联。授权人按生效时间登记静默窗口，重查各域和总账水位后启用。 [切换契约](../contracts.md#21-wp-203-s01-账簿期初切换控制)
