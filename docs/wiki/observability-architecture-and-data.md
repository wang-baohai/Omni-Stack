# 7. 可观测性四层架构、端口隔离与三支柱数据模型

前面 7 篇从“为什么装一个看板不够”讲到指标、分布式追踪、日志关联、Alertmanager 告警与实操排障。本文作为 **可观测专题（WIKI-10）** 的全景收口篇，按 **L4 业务架构 → L5 应用架构 → L6 数据架构 → L7 技术架构** 完整梳理 Omni-Stack 的可观测蓝图、管理端口物理隔离、7 大内置 Grafana 看板与低基数指标契约。

---

## 一、L2 端到端故障排查流：从告警触发到代码行定位

可观测性的终极价值不是画满屏幕曲线，而是在线上抖动时把排查路径压缩到 **3 分钟内闭环**：

```mermaid
sequenceDiagram
    autonumber
    participant Prom as Prometheus (评估 alerts.yml)
    participant AM as Alertmanager UI (四语 :9093)
    actor OnCall as 值班工程师
    participant Graf as Grafana (7 大看板)
    participant Tempo as Grafana Tempo (Trace)
    participant Loki as Grafana Loki (ECS Log)

    Prom->>AM: 1. 触发告警（如 Outbox 死信 / 5xx 飙升 / P95 超限）
    AM-->>OnCall: 2. 路由分组通知（可查中文/英/日/韩原生界面）
    OnCall->>Graf: 3. 打开 Platform Overview → 下钻 Service RED / MQ & Outbox
    Graf-->>OnCall: 4. 锁定异常服务、路由模板与故障时间窗
    OnCall->>Tempo: 5. 按错误状态或高延迟筛选 Trace，定位慢 Span/失败下游
    Tempo-->>OnCall: 6. 复制 traceId（异步消息另查 msgId + producerTraceId）
    OnCall->>Loki: 7. 按 service.name + traceId 精确定位 ECS JSON 异常栈与业务上下文
```

---

## 二、L4 业务架构：SLO 契约与 7 大内置 Grafana 看板地图

### 2.1 7 个只读自动化看板的业务职责

`observability/grafana/dashboards/` 通过 Provisioning 启动自动加载 7 张只读看板，覆盖从基础设施到 ERP/MQ/工作流核心业务链路：

| 看板名称 | 面向角色 | 核心观测维度与业务面板 |
|---|---|---|
| **Platform Overview** | 值班总控 / 架构师 | 全平台服务在线状态（UP/DOWN）、全局 QPS、5xx 错误率、核心延迟总览 |
| **Service RED** | 业务研发 / SRE | **20 个面板**（3 个通用 Rate/Errors/Duration 面板 + **17 个 ERP 专项观测面板**：采购质检/退货、库存归零尾差、期初开账与整体切换、盘点待处理/处置、制造质检/工序成本、工资批次/付款、银行对账、外部税务核对/过账、项目盈利归集） |
| **JVM and Pools** | 性能调优工程师 | 堆内存/GC 停顿、线程与死锁、HikariCP 数据库连接池活跃与等待数 |
| **Feign Clients** | 微服务研发 | 内部跨服务同步调用成功率、耗时分布与熔断降级态势 |
| **MQ and Outbox** | 平台与业务运维 | **5 个面板**：Outbox 待发/失败/死信堆积、最旧未发消息年龄、`omni_inbox_operations_total` 与仓储质检接续恢复状态 |
| **Workflow** | 流程与行政运营 | 流程启动/审批吞吐、待办积压（`omni_workflow_approval_backlog`）、单次审批与端到端耗时 |
| **Database Migrations** | 发布与 DBA | 一次性迁移器 `omni-db-migrator` 经 Pushgateway 上报的迁移结果、耗时与 Schema 版本 |

### 2.2 生产 SLO 校准框架

`observability/prometheus/alerts.yml` 中的 `5%`、`1s`、`2s`、`85%` 仅作为本地演示示例阈值。上线前每个核心用户旅程必须独立签署 SLO 卡片：定义 **有效请求 SLI**（排除健康检查与客户端主动取消）、**30 天错误预算**（按请求数计，不与时间可用率直接混算），并绑定 **快燃（1h / 14.4x）+ 慢燃（6h / 6x）** 双窗口燃烧率告警。

---

## 三、L5 应用架构：业务端口 vs 管理端口隔离与采集拓扑

```mermaid
flowchart TB
    subgraph Apps["18 个微服务 + 1 个迁移器（容器内业务端口统一 8080）"]
        A1["常驻微服务管理端口<br/>MANAGEMENT_SERVER_PORT: 19900–19917<br/>/actuator/prometheus (仅内网开放)"]
        A2["Micrometer / OTel Tracer<br/>OTLP HTTP (默认关闭，显式开启采样)"]
        A3["Logback ECS JSON → stdout"]
        A4["omni-db-migrator (一次性任务)<br/>退出前推送迁移指标"]
    end

    subgraph Collectors["采集与汇聚层（observability profile 按需启用）"]
        Prom["Prometheus<br/>拉取 199xx 管理口 + Node/cAdvisor"]
        PGW["Pushgateway<br/>接收一次性迁移器指标"]
        OTel["OpenTelemetry Collector<br/>4318 接收/批处理 Trace"]
        Alloy["Grafana Alloy<br/>按 OMNI_COMPOSE_PROJECT 过滤容器日志"]
    end

    subgraph StorageUI["存储、展示与四语告警"]
        Tempo["Grafana Tempo<br/>本地保留 24h"]
        Loki["Grafana Loki<br/>本地保留 7d"]
        Grafana["Grafana<br/>7 大只读看板 + Explore"]
        AM["Alertmanager + 原生四语 UI (:9093)<br/>/zh-CN /en-US /ja-JP /ko-KR"]
    end

    A1 -->|"内网定期抓取"| Prom
    A4 -->|"Push"| PGW --> Prom
    A2 --> OTel --> Tempo --> Grafana
    A3 --> Alloy --> Loki --> Grafana
    Prom --> Grafana
    Prom -->|"评估 alerts.yml"| AM
```

### 架构隔离硬约束

1. **业务端口与管理端口物理分离**：所有微服务容器内业务口为 `8080`（宿主机映射 `8100–8117`），Actuator 管理口固定为独立端口 **`19900–19917`**，**绝不经过 Gateway、绝不映射到宿主机公网**，仅在 Docker 内网供 Prometheus 抓取。
2. **默认零额外开销（Opt-in）**：观测后端由 Compose `observability` profile 控制，应用侧默认 `OTLP_EXPORT_ENABLED=false` 且 `TRACING_SAMPLING_PROBABILITY=0.0`，不启动观测栈时零阻塞、零连接告警。
3. **原生四语 Alertmanager UI（ADR-0006）**：从官方 v0.30.1 Elm 源码构建四语静态界面并代理同一 `alertmanager:9093` 后端，语言切换保留 Hash 路由与筛选条件，且 API/状态枚举与上游完全兼容。

---

## 四、L6 数据架构：三支柱关联模型与低基数指标红线

### 4.1 Metrics × Traces × Logs 关联模型（ER）

```mermaid
erDiagram
    TRACE_SPAN ||--o{ LOG_ENTRY : "correlates_by_trace_id"
    TRACE_SPAN ||--o| OUTBOX_MESSAGE : "records_producer_trace_id"
    OUTBOX_MESSAGE ||--o{ RELAY_CONSUMER_SPAN : "correlates_by_msg_id"
    METRIC_SERIES ||--o{ ALERT_EVENT : "evaluated_by_promql"

    METRIC_SERIES {
        string metric_name "omni_* / http_server_requests_seconds"
        string service_name "低基数固定枚举"
        string uri_template "路由模板，禁止原始带ID URL"
        string result_enum "封闭枚举: success/failed/retry"
    }
    TRACE_SPAN {
        string trace_id PK "W3C traceparent 32-hex"
        string span_id PK
        string parent_span_id
        string service_name
        int duration_ms
    }
    LOG_ENTRY {
        datetime timestamp
        string service_name
        string trace_id FK
        string msg_id "异步消息关联键"
        string message "已脱敏 ECS JSON"
    }
    OUTBOX_MESSAGE {
        string msg_id PK
        string producer_trace_id FK
        string destination "bindingName"
    }
```

### 4.2 指标标签白名单与严禁高基数清单

Prometheus 时序数据库最大的稳定性杀手是**高基数标签爆炸（Cardinality Explosion）**。Omni-Stack 对自定义指标实施严格准入：

| 分类 | 允许使用的低基数标签（白名单） | **严禁放入标签的高基数字段（红线）** |
|---|---|---|
| **通用维度** | `service.name`、`environment`、`instance` | `tenantId`、`userId`、`username` |
| **HTTP 维度** | `method`、路由模板（如 `/api/finance/vouchers/{id}`）、`status` | 原始 URL（含具体单号/ID）、请求体、客户端 IP |
| **业务与 MQ 维度** | `destination`、代码封闭枚举的 `operation / result / status / direction / currency`、受控 `schema version` | `businessKey`、单据号、外部发票号、消息体 `payload`、动态 SQL、表名或连接串 |

> [!TIP]
> **怎么既查统计趋势又查具体单据？**
> 黄金分工是：**Metrics 管聚合计数与告警（低基数），Logs & Traces 管具体单据与细节（按 `service.name + traceId / msgId / 单据号` 在 Loki 下钻）**。例如财务票据对账面板只统计 `omni_finance_tax_reconciliation_total{result="aligned|review_required"}`，发现异常后再凭 `inputSha256` 和 `traceId` 去 Loki 查单笔票据明细。

---

## 五、L7 技术架构：W3C 传播、异步断链桥接与生产加固清单

### 5.1 同步 W3C 传播与异步 MQ 三段式追踪

- **同步链路**：跨 Gateway 与 Feign 调用统一采用标准 **W3C `traceparent`** 协议头传播上下文；`X-Trace-Id` 仅作为向后兼容的响应头，供前端报错弹窗展示给用户报障。
- **异步链路**：MQ 投递跨越等待、重试与死信恢复，不宜强行伪造长达数小时的同步父子 Span。系统在入队时保存 `producer_trace_id`，中继时新建独立 `relayTraceId` 并通过 `omniMessageId` + `omniProducerTraceId` 消息头传给消费者，由 `msgId` 无缝桥接三段独立 Trace。

### 5.2 本地验证 vs 生产加固核对清单

| 加固维度 | 本地开箱配置（仅供开发验证） | 生产上线强制改造 |
|---|---|---|
| **容器日志采集权限** | Alloy 只读挂载 Docker socket | 改为受限日志代理/DaemonSet 与最小权限独立采集节点 |
| **凭据与访问控制** | Grafana 默认本地账号，内网无 TLS | `.env`/Secret 注入强口令、启用 SSO/TLS，管理口与观测组件严禁暴露公网 |
| **Pushgateway 安全** | 内网无认证推送 | 开启 TLS + 基础认证/IP 白名单，仅允许迁移器推送 |
| **数据保留与采样** | Prometheus 7d、Loki 7d、Tempo 24h | 按容量规划配置远端对象存储、尾部采样（Tail Sampling）与分服务采样率 |

---

## 延伸阅读

- [可观测性入门](./observability-principles.md)
- [指标体系与业务面板](./observability-metrics.md)
- [分布式追踪与异步关联](./observability-tracing.md)
- [告警与四语 Alertmanager](./observability-alerts.md)
- [可观测性运行与维护事实](../observability.md)
