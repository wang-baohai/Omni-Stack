# 7. 统一日志四层架构、三轨治理矩阵与数据模型

前面 6 篇把运行日志、操作日志与安全审计的区别、容器日志采集链路、差异脱敏与实操排障逐一拆开。本文作为 **统一日志专题（WIKI-11）** 的全景架构参考，按 **L4 业务架构 → L5 应用架构 → L6 数据架构 → L7 技术架构** 完整收口三类日志的分工矩阵、冷热归档与零敏感泄漏守卫。

---

## 一、L2 端到端业务流：一次业务写请求如何同时产出三轨日志

很多新人疑惑“既然已经有容器控制台日志，为什么还要做 `@OperLog` 和 `sys_audit_log`？”下面用一条完整的业务变更与认证请求路径，说明三轨日志在一次交互中的不同职责与落盘链路：

```mermaid
sequenceDiagram
    autonumber
    actor User as 租户操作员
    participant GW as omni-gateway (8102)
    participant Auth as omni-auth (8100)
    participant Biz as 业务服务 (如 omni-crm :8104)
    participant Alloy as Alloy → Loki
    participant Base as omni-base (8101)

    User->>GW: 1. 密码/SSO 登录
    GW->>Auth: 转发认证请求
    Auth->>Auth: 写 sys_audit_log（安全审计事实）<br/>严禁使用 @OperLog
    Auth-->>Alloy: stdout 输出 ECS JSON 运行日志（含 traceId）
    User->>GW: 2. 修改客户等级（带 Bearer JWT）
    GW->>Biz: 透传 X-Tenant-Id + traceparent
    Biz->>Biz: 业务方法执行 + @OperLog 切面捕获变更前/后快照
    Biz->>Biz: OperLogSanitizer 脱敏敏感字段 → 写入本地 Outbox
    Biz-->>Alloy: stdout 输出 ECS JSON 运行日志（含 traceId）
    Biz-->>Base: RocketMQ 异步投递 operlog-out-0 → operlog-topic
    Base->>Base: OperLogConsumer 按 eventId 幂等落库 sys_oper_log
```

---

## 二、L4 业务架构：三轨日志治理矩阵与服务覆盖范围

| 日志轨道 | 业务定位与受众 | 存储载体与保留策略 | 当前服务覆盖范围与硬约束 |
|---|---|---|---|
| **轨道 1：运行日志（Runtime Log）** | 面向研发与运维排障：异常栈、耗时、依赖调用上下文 | 容器 stdout → Alloy 按 `OMNI_COMPOSE_PROJECT` 筛选 → Loki（本地默认 7 天） | 全部 18 个微服务 + 迁移器统一输出 **ECS 8.11 结构化 JSON** |
| **轨道 2：操作日志（Operation Log）** | 面向业务管理员与内控审计：谁在什么时间改了哪条单据的哪些字段 | `@OperLog` 切面 → Outbox → RocketMQ → `omni_base.sys_oper_log`（配冷热归档） | 13 个 POM 引入 `omni-common-operlog`（9 个已声明 `@OperLog`：`base / crm / srm / procurement / asset / master / inventory / finance / sales`，以及 `workflow / flight / pricing / booking` 具备库能力）；`manufacturing / project / hr` 暂未引入 |
| **轨道 3：安全审计日志（Security Audit）** | 面向安全合规与风控：登录成功/失败、登出、踢人、令牌吊销、社交绑定 | `omni_auth.sys_audit_log`（登录记录是其只读投影视图） | **`omni-auth` 专属且严格禁止引入 `omni-common-operlog` 与 `@OperLog`**，避免认证流与业务操作日志语义混淆 |

---

## 三、L5 应用架构：三条互不干扰的采集与搬运流水线

```mermaid
flowchart TB
    subgraph Pipe1["流水线 A：运行日志（零业务侵入）"]
        A1["各微服务 Logback ECS JSON stdout<br/>TraceIdFilter 维护 MDC traceId"] --> A2["Docker 容器日志"]
        A2 --> A3["Grafana Alloy<br/>按 com.docker.compose.project=OMNI_COMPOSE_PROJECT 过滤"]
        A3 --> A4["Grafana Loki (存储与 LogQL 查询)"]
    end

    subgraph Pipe2["流水线 B：操作日志（AOP + Outbox 异步解耦）"]
        B1["Controller @OperLog 切面<br/>变更前/后快照 + Diff"] --> B2["OperLogSanitizer<br/>27 个敏感字段 + 手机/邮箱/凭据脱敏"]
        B2 --> B3["OperLogProducer<br/>优先 ReliableMessageRelay 写 Outbox，无中继时降级 StreamBridge"]
        B3 --> B4["RocketMQ operlog-topic"]
        B4 --> B5["omni-base OperLogConsumer<br/>eventId 唯一约束幂等写 sys_oper_log"]
        B5 --> B6["operLogArchiveHandler (XXL-JOB)<br/>定期冷热归档"]
    end

    subgraph Pipe3["流水线 C：认证安全审计（Auth 独立闭环）"]
        C1["omni-auth 登录 / OAuth2 / 踢人事件"] --> C2["直接写 omni_auth.sys_audit_log"]
        C2 --> C3["控制台「登录日志」只读投影查询"]
    end
```

### 架构解耦要点

- **业务零阻塞**：`OperLogProducer.send()` 内部捕获并降级记录发送异常（`log.warn`），操作日志投递失败绝不会回滚或阻塞主业务接口返回。
- **跨项目零串扰**：Alloy 通过 `com.docker.compose.project` 标签精确过滤当前 Compose 项目容器，不会误采宿主机上其他 Docker 项目的容器日志。
- **Trace 自动对齐**：`TraceIdFilter` 在每个请求入口将 W3C `traceId` 写入 MDC 并在 `finally` 清理；开启追踪时与 Tempo 链路共享同一 `traceId`，实现从 Grafana 日志一键跳转到分布式链路。

---

## 四、L6 数据架构：ECS 运行日志契约 × 操作/审计库表 ER 模型

```mermaid
erDiagram
    sys_oper_log ||--o| sys_oper_log_archive : "archived_by_xxl_job"
    sys_audit_log ||--o| login_log_projection : "readonly_view"

    sys_oper_log {
        bigint id PK
        bigint tenant_id "强制租户查询隔离"
        varchar event_id UK "OperLogConsumer 幂等唯一键"
        varchar module_name
        varchar business_type "CREATE/UPDATE/DELETE/EXPORT"
        varchar operator_name
        varchar request_uri
        text before_snapshot "脱敏后的变更前 JSON"
        text after_snapshot "脱敏后的变更后 JSON"
        text diff_summary "字段级变更差异"
        tinyint status "1=成功, 0=失败"
        varchar trace_id "关联 Loki / Tempo"
        datetime oper_time "yyyy-MM-dd HH:mm:ss"
    }
    sys_oper_log_archive {
        bigint id PK
        bigint tenant_id
        varchar event_id UK
        datetime oper_time
        datetime archived_at
    }
    sys_audit_log {
        bigint id PK
        bigint tenant_id
        varchar event_type "LOGIN_SUCCESS/LOGIN_FAIL/LOGOUT/KICK"
        bigint user_id
        varchar username
        varchar client_ip
        varchar user_agent
        tinyint success
        datetime created_at
    }
```

### 运行日志 ECS 8.11 标准字段契约

| ECS 字段 | 含义与来源 | 安全约束 |
|---|---|---|
| `@timestamp` | ISO-8601 精确时间戳 | 统一 UTC / 本地配置时区，便于跨容器按时间轴对齐 |
| `service.name` | Spring 应用名（如 `omni-finance`） | 低基数固定值，作为 Loki 主流标签 |
| `log.level` | `INFO / WARN / ERROR` | 生产默认 `INFO`，禁止长期开启 `DEBUG` 刷爆磁盘 |
| `trace.id` / `span.id` | Micrometer / OTel MDC 注入 | 存在兼容 `X-Trace-Id` 不代表 Tempo 必然采样 |
| `message` / `error.stack_trace` | 结构化日志正文与异常栈 | **严禁打印密码、JWT、Cookie、Authorization、完整请求体或原始密钥** |

---

## 五、L7 技术架构：脱敏白名单防线、幂等消费与吞吐保护

### 5.1 `OperLogSanitizer` 写前脱敏机制

`OperLogSanitizer` 在序列化进入 Outbox/MQ **之前** 即完成字段级与文本正则清洗，确保明文隐私既不落 Outbox 表、也不进 RocketMQ Broker、更不进 `sys_oper_log`：
- **27 个内置屏蔽字段**（大小写不敏感匹配）：涵盖认证凭据（`password / passwd / pwd / credential / authorization / token / accesstoken / refreshtoken / secret / clientsecret`）与个人/商业隐私（`idcard / identityno / address / content / remark(s) / note(s) / description / customername / contactname / leadname / companyname / fullname / opportunityname / subject / reason`）。
- **正则二级兜底**：自动遮蔽手机号、邮箱与常见 Bearer/Secret 片段。
- **二次开发红线**：新增包含 PII 或财务机密的业务字段时，必须同步扩展脱敏规则并补充单元测试负例。

### 5.2 四条工程实现铁律

1. **禁止 `System.out.println` 与 `e.printStackTrace()`**：所有后端代码强制使用 `@Slf4j` 参数化占位符，确保每条日志都按 ECS JSON 格式被 Alloy 正确解析并带上 `traceId`。
2. **`omni-auth` 禁止 `@OperLog`**：认证行为必须走 `sys_audit_log`，确保即使 `omni-base` 或 RocketMQ 不可用，安全登录审计依然 100% 落本地权威库。
3. **仅吞 `DuplicateKeyException`**：`OperLogConsumer` 消费 `operlog-topic` 时靠 `event_id` 唯一索引防重；遇到主键冲突说明是至少一次重投，静默 ACK 即可，遇到数据库连接失败等其他异常必须原样抛出交由 Broker 重试。
4. **冷热分离保护热表**：`omni-base` 通过 `operLogArchiveHandler` 系统定时任务将超期操作日志迁移至归档表，避免千万级日志拖慢日常租户查询与备份速度。

---

## 延伸阅读

- [区分运行/操作/审计日志](./logging-principles.md)
- [容器日志与链路采集](./logging-pipeline.md)
- [操作日志差异与脱敏](./logging-audit.md)
- [日志查询与原因追踪](./logging-practice.md)
- [可观测性四层架构与三支柱模型](./observability-architecture-and-data.md)
