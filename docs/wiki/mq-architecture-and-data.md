# 7. 可靠异步消息四层架构、14 服务事件目录与状态机模型

前面 6 篇把事务性发件箱（Transactional Outbox）、指数退避、幂等消费与死信手工恢复逐一拆解。本文作为 **可靠异步消息专题（WIKI-12）** 的全景收口篇，按 **L4 业务架构 → L5 应用架构 → L6 数据架构 → L7 技术架构** 给出 Omni-Stack 跨 14 个业务数据库的事件协作全景、状态机原子流转与生产排障红线。

---

## 一、L2 端到端业务流：从业务提交到下游幂等落账

以“采购收货确认触发资产建卡 & 库存入库”为例，一条业务写操作如何在零分布式事务（2PC/Seata）前提下实现跨库最终一致：

```mermaid
sequenceDiagram
    autonumber
    participant Proc as omni-procurement (8106)
    participant DB as omni_procurement DB
    participant Relay as mqRelayHandler (XXL-JOB 每10s)
    participant Broker as RocketMQ Broker
    participant Ast as omni-asset (8107)

    Proc->>DB: BEGIN 本地事务
    Proc->>DB: 1. 更新 proc_goods_receipt 为已确认
    Proc->>DB: 2. ReliableMessageRelay.send(binding, payload, tenantId)<br/>向 sys_mq_message 写入 PENDING (status=0)
    Proc->>DB: COMMIT（业务状态与待发消息同库原子提交）
    Relay->>DB: 3. 扫描到期 PENDING/FAILED 或过期租约 PROCESSING（最多 100 条）
    Relay->>DB: 4. CAS 原子抢占置为 PROCESSING (status=5, 120s 租约)
    Relay->>Broker: 5. RocketMqMessageSender 经 StreamBridge 投递<br/>附带 omniMessageId 与 omniProducerTraceId
    Broker-->>Relay: Broker ACK
    Relay->>DB: 6. CAS 更新为 SENT (status=1)
    Broker-->>Ast: 7. 推送至消费者组
    Ast->>Ast: 8. 查本地 ast_event_inbox 唯一键防重，幂等建卡并提交
```

> [!NOTE]
> **提交成功不等于消费完成**：Outbox 保证的是 **At-Least-Once（至少一次）** 投递语义。如果在第 5 步 Broker 已落盘、第 6 步写 `SENT` 前节点宕机，120 秒租约到期后中继会重新投递同一条 `msgId`；因此 **所有下游消费者必须以本地 `*_event_inbox` 唯一索引或业务唯一键实现幂等**。

---

## 二、L4 业务架构：14 服务 Outbox 事件拓扑与 Base 聚合边界

当前父 POM 中共有 **14 个业务服务** 直接引入 `omni-common-mqlog` 并由 Liquibase `database/changelog/common/0001-mq-schema.yaml` 在各自独立数据库建立 `sys_mq_message`：

| 业务域分组 | 接入 `omni-common-mqlog` 的服务 | 典型可靠事件与下游消费者 |
|---|---|---|
| **底座与认证** | `omni-auth`、`omni-base`、`omni-workflow` | `tenant.provision-requested.v1`（新租户编排）、`operlog-out-0`（操作日志异步落库）、`workflow.process.completed.v1`（审批结果回写 7 大业务域） |
| **客户与供应链资产** | `omni-crm`、`omni-srm`、`omni-procurement`、`omni-asset` | 供应商准入与门户 Saga 事件、采购收货确认事件（触发资产建卡与仓储收货）、资产变更回执 |
| **核心 ERP 业财** | `omni-master`、`omni-inventory`、`omni-finance`、`omni-sales` | 客商/SKU 主数据变更广播、库存收发存与盘点事件（触发财务自动过账）、销售发货与信控事件、财务对账回执 |
| **航空货运订舱** | `omni-flight`、`omni-pricing`、`omni-booking` | 航班动态/机型运力变更事件（触发舱位重建与配额重算）、订舱状态与拉货事件 |

> [!IMPORTANT]
> **Base 统一管理界面的当前聚合边界**：`omni-base` 的 `MqMessageAggregationServiceImpl` 当前通过内部客户端聚合查询与操作的默认范围覆盖 **`omni-base` 与 `omni-crm`**，并非自动覆盖全部 14 个服务。排查其他 12 个服务的 Outbox 积压或死信时，应结合 Grafana `MQ and Outbox` 看板指标、对应服务的内部 Outbox 管理端点或目标库 `sys_mq_message` 核验。

---

## 三、L5 应用架构：SPI 解耦、中继策略与多服务执行器隔离

`omni-common-core` 与 `omni-common-mqlog` 之间保持严格的 **SPI 零框架耦合** 设计：

```mermaid
flowchart LR
    subgraph Core["omni-common-core（无 Spring 依赖）"]
        SPI["ReliableMessageRelay 接口<br/>send(bindingName, payload, tenantId)"]
    end

    subgraph MqLog["omni-common-mqlog（自动装配）"]
        Tpl["ReliableMessageTemplate<br/>生成 msgId + 校验 tenantId>0 + 写 Outbox"]
        Reg["MqRelayJobRegistrar<br/>启动向 XXL-JOB 自动注册 mqRelayHandler"]
        Svc["MqMessageRelayService<br/>CAS 领取 → 路由发送 → 退避/死信状态机"]
        Sender["MessageSender 策略接口"]
        RMQ["RocketMqMessageSender<br/>Spring Cloud StreamBridge"]
        Met["MqLogMetrics<br/>omni_mq_outbox_* 低基数指标"]
        Ctrl["MqMessageInternalController<br/>/internal/mq-message/** (带 tenantId)"]
    end

    subgraph BaseUI["omni-base (8101) 管理聚合"]
        Ext["MqMessageController<br/>X-Tenant-Id + resend / skip"]
    end

    SPI -.实现.-> Tpl
    Reg --> Svc
    Svc --> Sender --> RMQ
    Svc --> Met
    Ext -->|"X-Internal-Token + tenantId"| Ctrl
```

### 为什么 14 个服务都能声明同名 `mqRelayHandler` 而不冲突？

XXL-JOB 调度路由以 `(Executor AppName, JobHandler)` 二元组寻址。每个业务服务在 `application.yml` 中配置独立的 `xxl.job.executor.appname`（如 `omni-procurement-executor`、`omni-booking-executor`），因此 14 个服务自动注册的 `mqRelayHandler` 天然归属各自执行器组，只扫描本服务数据源的 `sys_mq_message`，互不干扰。

---

## 四、L6 数据架构：`sys_mq_message` 与下游 Inbox ER 模型及状态机

### 4.1 Outbox 与 Inbox 双表契约（ER）

```mermaid
erDiagram
    sys_mq_message ||--o| domain_event_inbox : "deduplicated_by_msg_id"

    sys_mq_message {
        bigint id PK
        varchar msg_id UK "UUID 幂等关联键"
        bigint tenant_id "显式正整数，绝不隐式推导"
        varchar broker_type "固定 rocketmq（策略路由键）"
        varchar topic "保存 Stream bindingName"
        mediumtext payload "JSON 载荷"
        tinyint status "0=PENDING,1=SENT,2=FAILED,3=DEAD_LETTER,4=SKIPPED,5=PROCESSING"
        int retry_count "数据库原子自增"
        int max_retry "默认 3"
        datetime next_retry_time "指数退避到期时间"
        datetime lease_expire_time "PROCESSING 120s 租约截止"
        varchar producer_trace_id "入队时 MDC traceId（可空）"
        text last_error "截断后的最近失败原因"
    }
    domain_event_inbox {
        bigint id PK
        bigint tenant_id
        varchar event_id UK "对应 msg_id 或业务 eventId"
        varchar consumer_group
        varchar process_status "PROCESSED/RETRYING/FAILED"
        datetime processed_at
    }
```

### 4.2 六态 CAS 状态机流转图

```mermaid
stateDiagram-v2
    [*] --> PENDING : 本地事务内入队 (status=0)
    PENDING --> PROCESSING : CAS 领取成功 (status=5, 120s 租约)
    PROCESSING --> SENT : Broker ACK + CAS 成功 (status=1)
    PROCESSING --> FAILED : 发送异常且 retryCount < maxRetry (status=2)<br/>退避 2^retryCount * 10s
    PROCESSING --> DEAD_LETTER : 第 maxRetry 次失败 (status=3)<br/>清空 next_retry_time
    PROCESSING --> PROCESSING : 120s 租约超时被其他实例 CAS 回收
    FAILED --> PROCESSING : next_retry_time 到期后直接 CAS 领取
    FAILED --> PENDING : 管理员人工 resend (reset retry_count=0)
    DEAD_LETTER --> PENDING : 管理员人工 resend (base:mqmessage:resend)
    DEAD_LETTER --> SKIPPED : 管理员确认忽略 (base:mqmessage:skip, status=4)
    SENT --> [*]
    SKIPPED --> [*]
```

### 退避时间实测算账（默认 `max_retry = 3`）

| 失败次数 | `retry_count` 变更 | `next_retry_time` 退避计算 | 最终落定状态 |
|---|---|---|---|
| 第 1 次失败 | `0 → 1` | `2^1 × 10s = 20 秒` | `FAILED (2)` |
| 第 2 次失败 | `1 → 2` | `2^2 × 10s = 40 秒` | `FAILED (2)` |
| 第 3 次失败 | `2 → 3`（达 `max_retry`） | 清空 `next_retry_time`（不再等 80s） | `DEAD_LETTER (3)` |

---

## 五、L7 技术架构：强隔离守卫、链路关联与排障清单

### 5.1 四条架构红线

1. **显式 `tenantId` 铁律**：`ReliableMessageRelay.send(bindingName, payload, tenantId)` 必须由调用方显式传入正整数 `tenantId`，严禁读取 ThreadLocal；同时所有领域服务的 `TenantLine` 必须排除 `sys_mq_message`，确保后台中继可以跨租户扫描全部企业的待发记录。
2. **严禁手写建表 SQL**：`sys_mq_message` 的唯一合法 DDL 所有者是 Liquibase `database/changelog/common/0001-mq-schema.yaml`；历史遗留 `schema.sql` 不再作为建表路径。
3. **CAS 防并发双发与终态覆写**：多实例部署同一服务时，同一批 `PENDING/FAILED` 记录通过数据库条件更新 `WHERE id = ? AND status IN (0, 2)` 原子抢占 `PROCESSING (5)`；未抢占成功的实例严禁调用 `MessageSender`。
4. **Trace 异步关联而不伪造父子 Span**：入队时记录 `producer_trace_id`；中继发送新建独立 `relayTraceId`，并通过消息头 `omniMessageId` + `omniProducerTraceId` 传给消费者，在日志与 Loki 中用 `msgId` 串联生产 → 中继 → 消费三条 Trace，且绝不在 Prometheus 指标标签中塞入 `tenantId`、`businessKey` 或 `payload`。

### 5.2 常见问题速查

| 故障现象 | 根因排查方向 | 标准处置 |
|---|---|---|
| 消息长期停留在 `PENDING (0)` | 1. 服务的 `deliveryEnabled` 被关闭；2. `mqRelayHandler` 未注册到 XXL-JOB；3. 领域 `TenantLine` 误拦 `sys_mq_message` | 核对运行时 `deliveryEnabled`、XXL-JOB 执行器心跳与 `TenantTablePolicy` 排除表 |
| 消息进入 `DEAD_LETTER (3)` | Broker 不可达、`broker_type` 无匹配策略或序列化异常 | 查看 `last_error` 修复根因后，调用 `/resend` 重置为 `PENDING` 或 `/skip` 确认放弃 |
| 消费者报 `DuplicateKeyException` | Broker 至少一次重投同一 `msgId` | 属正常幂等拦截；`OperLogConsumer` 及各领域 Inbox 仅吞主键冲突异常，其他异常必须重新抛出触发重试 |

---

## 延伸阅读

- [认识异步消息与可靠性](./mq-principles.md)
- [事务性 Outbox 落库](./mq-outbox.md)
- [指数退避与幂等消费](./mq-relay.md)
- [死信管理与手工恢复](./mq-practice.md)
- [MQ 可靠性工程事实](../mq-reliability.md)
