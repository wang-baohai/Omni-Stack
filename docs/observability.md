# Omni-Stack 可观测性运行与维护

本文定义应用指标、追踪、结构化日志、告警和 SLO 的当前工程边界。观测默认关闭，不是应用启动前置条件。

概念、七个看板、采集目标、日志、真实链路与告警网页的图文教学见 [Wiki 可观测章节](wiki/observability-principles.md)。

## 1. 数据流与边界

| 信号 | 应用出口 | 本地后端 | 查询入口 |
|---|---|---|---|
| 指标 | /actuator/prometheus；迁移器结束推送 | Prometheus / Pushgateway | Grafana / Prometheus |
| Trace | OTLP HTTP，W3C traceparent | OTel Collector → Tempo | Grafana Explore |
| 日志 | ECS JSON stdout | Alloy → Loki | Grafana Explore |
| 告警 | Prometheus rules | Alertmanager | Alertmanager / 外部 receiver |

X-Trace-Id 仅作为旧客户端和日志检索的兼容响应头。开启追踪时它等于当前 Micrometer/OTel traceId；跨服务传播以 W3C traceparent 为准。网关仍会覆盖客户端伪造的身份头，但不会破坏标准 Trace 上下文。

管理端点不经过 Gateway。Compose 中业务应用端口在容器内统一为 8080，而 Actuator 使用独立的管理端口 MANAGEMENT_SERVER_PORT（按 18 个服务分配 19900–19917，对应 auth/base/gateway/workflow/crm/srm/procurement/asset/master/inventory/finance/sales/manufacturing/project/hr/flight/pricing/booking），二者不共用；管理端口仅在内部 Compose 网络由 Prometheus 抓取（observability/prometheus/prometheus.yml 共 18 个应用目标），不映射到宿主机。除 Gateway 业务端口外，服务宿主端口均绑定 127.0.0.1。生产环境应继续网络隔离并启用 Actuator 认证。

## 2. 启动与停止

观测能力由 observability profile 和显式导出配置共同控制，默认关闭。标准业务端口不因观测而漂移；观测管理入口不得暴露公网。应用指标使用独立 management 端口，业务端口的 404 不能视为指标缺失。启动、端口、健康检查和安全停止步骤见 [Docker 部署指南](docker-deployment.md) 与 [可观测接入与排障](wiki/observability-practice.md)。

## 3. Dashboard 与指标契约

Grafana 自动加载 7 个只读 Dashboard：Platform Overview、Service RED（20 个面板，含 3 个通用 RED 面板 + 17 个 ERP 业务观测面板）、JVM and Pools、Feign Clients、MQ and Outbox（5 个面板）、Workflow、Database Migrations。JSON 位于 observability/grafana/dashboards/，数据源和 Dashboard provider 位于 observability/grafana/provisioning/。

下图展示了 Grafana 自动加载的 Platform Overview 平台总览看板实景：

![Grafana 平台总览可观测性看板](images/zh-CN/monitor-platform.png)

Alloy 用 Docker 标签 com.docker.compose.project 筛选日志目标，只采集当前 Compose 项目的容器日志。过滤值由 OMNI_COMPOSE_PROJECT 提供，来自 COMPOSE_PROJECT_NAME；使用 docker compose -p `<name>` 或设置 COMPOSE_PROJECT_NAME 时同步变化。Docker discovery 会发现容器元数据，日志采集在筛选后执行，不采集其他 Compose 项目的日志。

允许的指标标签只有：service.name、environment、instance、HTTP method/route template/status、exception class、MQ destination/result，以及代码中封闭枚举的 operation/status。数据库迁移信息可额外使用仓库受控的 schema version。禁止把 tenantId、userId、username、businessKey、原始 URL、请求体、消息体、动态 SQL、表名或连接地址放入标签。新增标签必须先证明取值集合固定，并评估基数上界。

当前自定义 Outbox 指标：

- omni_mq_outbox_messages{status}：pending/sent/failed/dead_letter 数量。
- omni_mq_outbox_oldest_age_seconds：最旧 pending/failed 消息年龄。
- omni_mq_outbox_operations_total{destination,result}：enqueued/sent/retry/dead_letter 结果。

其余自定义指标：

- omni_job_registrations_total{result}、omni_job_executions_total{result}：XXL-JOB 注册和用户任务执行结果。
- omni_workflow_start_operations_total{result}、omni_workflow_approval_operations_total{result}：流程启动与审批结果。
- omni_workflow_approval_backlog、omni_workflow_approval_duration_seconds、omni_workflow_process_duration_seconds：待办积压、单次审批处理和流程端到端耗时。
- omni_procurement_workflow_start_retries_total{result}：请购 Workflow 启动重试结果。
- omni_procurement_receipt_quality_lines_total{status}：提交后的质检状态变化。独立质检收货确认记录 pending，质检结论记录 released 或 rejected。Service RED 的采购收货质检面板展示累计行数。
- omni_procurement_receipt_quality_denials_total{result}：独立质检的职责校验拒绝次数，原因是 actor_unverified 或 same_actor。按请求 TraceId 查询对应结构化日志。
- omni_inventory_issue_rounding_total{result}：归零出库已提交的尾差吸收 absorbed 和估值拒绝 rejected 次数。Service RED 的库存归零出库尾差面板展示两类结果。
- omni_procurement_purchase_returns_total{result}：采购退货单状态推进与换货补单结果计数。
- omni_finance_supplier_payment_transitions_total{result}、omni_finance_project_payment_transitions_total{result}：供应商付款与项目付款审批流转与支付结果计数。
- omni_hr_leave_workflow_total{result}：HR 休假专用工作流启动、回执与重试结果计数。
- 库存期初复用 Service RED 的 HTTP 指标。在 Grafana 用 omni-prometheus 按 Finance /api/finance/opening/inventory 和 Inventory /api/internal/inventory/openings 筛选 POST 流量。期初回执保留源行和凭证，Loki 以“库存期初已导入”和 Trace 查询库存回执，业务规则见 [库存事实文档](inventory.md) 与 [财务事实文档](finance.md)。
- 往来期初用 Service RED 的 Finance /api/finance/opening/subledger 查看实际流量和延迟。在 Tempo 查询同一请求的 Master 客户与 SRM 供应商校验。应收应付差额和无明细阻塞由财务对账入口显示，具体原单从批次回执查询，规则见 [财务事实文档](finance.md)。
- 固定资产期初用 Service RED 查看 Asset /api/asset/asset/opening、Finance /api/finance/fixed-assets/opening 的实际流量和延迟。用 Tempo 定位实物卡及法人核对，差异和原凭证从 Finance 的期初回执回查，规则见 [固定资产事实文档](asset.md) 与 [财务事实文档](finance.md)。
- 整体切换在 Service RED 查看 /api/finance/opening/cutover/{cutoverKey}/verify 和 /activate。Tempo 用同一切换请求关联 Finance、Inventory、Procurement 与 Sales。账簿阻塞原因、核对人、来源键及凭证水位从 Finance 切换结果读取，详见 [财务事实文档](finance.md) 与 [自动过账与期末关账](wiki/erp-auto-posting-closing.md)。
- 未结采购和销售分别使用 Service RED 的 /api/procurement/purchase-order/opening、/api/sales/order/opening 查看导入流量与延迟。凭批次回执定位原订单、实际新单及剩余数量，使用同请求的 Tempo Trace 查询供应商、主数据和授权核对，规则见 [采购事实文档](procurement.md) 与 [销售事实文档](sales.md)。
- omni_finance_stocktake_pending_items{direction} 与 omni_finance_stocktake_pending_amount{direction,currency} 分别统计当前待处理笔数和各币种余额。Service RED 的盘点待处理面板按 GAIN、LOSS 展示，币种由 Finance 的 omni.finance.stocktake-observation-currencies 配置，默认 CNY。用财务工作台的盘点待处理页查询单笔记录，用过账异常页的来源动作定位迟到或科目未启用的事件。
- omni_finance_stocktake_resolutions_total{result} 在次证提交或待恢复异常登记后记录，Service RED 的盘点处置面板显示 posted 和 posting_failed。工作台处置详情保留原请求和故障，Loki 中用 omni-finance 服务及请求 ID 查询“盘点次证待处理”，规则见 [工作流事实文档](workflow.md#63-erp-盘点差异处置模型) 与 [财务事实文档](finance.md)。
- omni_manufacturing_quality_decisions_total{result}：独立质检试点已提交结论 recorded、同工单操作人冲突 same_actor 和缺少可信操作人 actor_unverified。Service RED 的制造工单独立质检面板展示结果计数。
- omni_manufacturing_operation_cost_total{result} 在制造工序成本的实际状态提交后记录 pending_cost、posted 与 posting_failed。Service RED 的制造工序成本面板展示结果。工单成本页保留费率快照和凭证。Loki 使用 omni-manufacturing 服务、来源动作及“工序过账待处理”定位失败。
- omni_finance_payroll_payment_total{result} 在工资付款审批回执或实际出账提交后记录 approved、rejected、cancelled、confirmed，另记录过账拒绝 execution_failed。Service RED 的工资付款结果面板可查询。财务工作台保留原批次与凭证，Loki 使用 omni-finance 服务及“工资付款”定位对应批次或 Trace。
- omni_finance_bank_reconciliation_total{operation,result} 统计银行文件的导入、复用、冲突与拒绝，以及匹配、撤销和冲突处理的提交结果。omni_finance_bank_reconciliation_pending{status} 表示当前的未达与待处理差异。Service RED 的银行对账与未达面板可查。Loki 以 omni-finance 和“银行对账动作”查询批次号或流水记录 ID。
- omni_hr_payroll_input_batches_total{result} 记录工资输入的封存 frozen、原批次复用 reused、原预览失效 stale 和同键冲突 conflict。Service RED 的工资输入批次面板显示结果。HR 工作台保存法人、期间、批准依据与来源摘要，Loki 以 omni-hr 和“工资输入批次已封存”查询原批次 ID。
- Service RED 的“外部税务配置和票据核对”面板使用 omni_finance_tax_configuration_total{result}、omni_finance_tax_receipt_total{result} 及 omni_erp_tax_snapshot_total{direction,result}。财务发布、来源快照和回执状态均按低基数字段显示。Loki 用 omni-finance 和“外部票据核对已记录”下钻原票据 ID、冲突 ID 与 Trace。单据批次、外部票号和原件引用不作为指标标签。
- 同一面板的批次对账使用 omni_finance_tax_reconciliation_total{result}，显示 aligned 与 review_required。Loki 可按报告 inputSha256 定位 ERP 核对时点、结果和 Trace。
- Service RED 的“外部票据过账”读取 omni_finance_tax_posting_total{result}。recovery_pending 记录已付款待追回贷项登记，recovery_refund 和 recovery_offset 记录实际入账的退款与抵扣，settlement_reused 和 settlement_rejected 分别记录相同结算动作复用和业务校验拒绝。待收余额、原付款和实际结算从财务对账及票据明细查询。在 Loki 以 omni-finance 服务的过账确认或拒绝日志查询票据 ID、凭证 ID 和 Trace。
- Service RED 的“项目盈利归集”读取 omni_finance_project_profit_accounting_total{result} 的 read、review、unavailable。Loki 使用 omni-finance 的归属待核或来源暂不可用日志定位项目、期间及 Trace。
- omni_inbox_operations_total{destination,result}：覆盖 6 个业务服务（SRM、采购、资产、主数据、库存、财务等）与 omni-common-service 共享组件 InboxMetrics 的 Inbox 成功或触发 Broker 重试结果。
- MQ and Outbox 的“Inventory receipt processing”使用 omni_inbox_operations_total{destination="inventory-warehouse-receipt",result}，展示待收货 waiting_receipt、自动接续 recovered、失败 failed 和重试 retry。用 Inventory 本地收件记录及 warehouseReceiptRetryHandler 调度回执核对原始事件，Loki 可按 omni-inventory 和“仓储质检接续”定位处理结果。
- omni_db_migration_operations_total{result}、omni_db_migration_duration_seconds、omni_db_schema_version_info{version}：一次性迁移器退出时推送的结果、耗时和受控清单版本。

Outbox 创建时把真实 traceId 保存为 producer_trace_id，发送时通过 omniProducerTraceId 和 omniMessageId 消息头传给消费者；历史记录缺少生产 traceId 时仍可正常投递。中继为每次投递建立新的 relay span，日志只输出 msgId、producerTraceId、relayTraceId 与固定 destination/result；Asset Consumer 从消息头取出关联字段，并记录 msgId、producerTraceId 和自己的 consumerTraceId。任何一侧都不输出 payload、租户或业务键。通过 msgId 可从生产日志跳转到中继和消费日志，再分别查询对应 Trace。

### Alertmanager 界面边界

alertmanager-ui 从官方 v0.30.1 Elm 源码构建四语界面，代理同一 alertmanager:9093 后端；宿主入口保持 127.0.0.1:9093，后端不重复映射该端口。界面使用 /zh-CN/、/en-US/、/ja-JP/、/ko-KR/，语言切换保留 hash 路由和筛选条件。API、标签、状态枚举与接收器名称保持原值；星期设置仍保存上游英文协议值。构建固定上游归档 SHA-256，保留 Apache-2.0 LICENSE/NOTICE，并在文案或结构不匹配时失败。告警操作与截图见 [告警与目标](wiki/observability-alerts.md) 与 [接入与排障](wiki/observability-practice.md)。这不是新增业务服务或公开管理入口。

## 4. 告警与阈值校准

observability/prometheus/alerts.yml 包含服务不可用、5xx、P95/P99、连接池、Outbox 积压/死信、Workflow/XXL-JOB/Inbox 失败、磁盘、容器重启、内存和 JVM 死锁规则。文件中的 5%、1 秒、2 秒、85%、5 分钟等均是本地示例阈值，不是生产承诺。

生产发布前必须：

1. 用至少 7 天代表性流量计算基线和日/周周期。
2. 按服务设置不同延迟和错误预算，避免一个全局阈值掩盖差异。
3. 配置真实 Alertmanager receiver、值班人和升级策略；凭据只能来自 Secret 管理，不得提交仓库。
4. 演练 service down、5xx、Outbox 死信和 receiver 失败。
5. 记录阈值负责人、校准日期和下一次复核日期。

下图核验了仓内 observability/prometheus/alerts.yml 告警规则与 alloy/config.alloy 日志采集过滤配置：

![Prometheus 告警规则与 Alloy 日志采集配置源码证据](images/zh-CN/evidence-observability-slo-alerts.png)

## 5. SLO 模板

每个正式服务复制以下模板并由业务与平台共同确认：

| 字段 | 示例 | 必填说明 |
|---|---|---|
| 服务/用户旅程 | omni-procurement / 提交请购 | 以用户结果命名 |
| SLI | 成功非 5xx 请求 / 有效请求 | 明确排除健康检查和客户端取消 |
| 目标 | 30 天 99.9% | 不得直接照抄示例 |
| 延迟目标 | P95 < 800ms，P99 < 2s | 按 route template 统计 |
| 错误预算 | 30 天内有效请求数 × 0.1% | 本表按请求计；只有按时间衡量可用性时，30 天 99.9% 才对应 43m12s，不可直接互换 |
| 快速燃烧告警 | 1h 窗口，14.4x | 同时要求短/长窗口 |
| 慢速燃烧告警 | 6h 窗口，6x | 与值班响应级别绑定 |
| 负责人 | 团队与值班表 | 必须可联系 |
| 校准日期 | YYYY-MM-DD | 每季度或大版本后复核 |

## 6. 安全与生产化

- 本地 Grafana 默认凭据仅为开箱验证；共享或生产环境必须在 .env/Secret 中覆盖，并启用 SSO/TLS。
- Alloy 为采集容器 stdout 只读挂载 Docker socket。Docker socket 等价于高权限控制面；生产应改用受限日志代理、最小权限和独立采集节点。
- 本地保留期默认 Prometheus 7 天、Tempo 24 小时、Loki 7 天。生产容量、备份、加密和保留策略必须重新设计。
- 管理端口、OTLP、Grafana、Prometheus、Pushgateway、Exporter、Loki、Tempo 和 Alertmanager 不得直接暴露公网。生产 Pushgateway 必须启用 TLS/认证并限制推送来源。
- ECS 日志不得记录令牌、密码、Cookie、Authorization、请求体、消息体或原始异常中的 Secret。

## 7. 验证与排障

配置校验、运行健康、Trace/日志关联、告警送达和性能比较分别验收。配置语法通过不能证明 targets UP 或通知已送达。未被当前预设启动的服务需按部署集合解释，不能把所有 DOWN 都忽略。记录当前源码、镜像、预设、时间、真实失败与范围；历史验收只证明当时基线。操作步骤和本次恢复边界见 [可观测接入与排障](wiki/observability-practice.md) 与 [Docker 部署指南](docker-deployment.md)。
