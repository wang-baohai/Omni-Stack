# 0. Common 能力全景：为什么拆成 10 个公共库及四层架构

很多研发团队建微服务脚手架时，最容易犯的第一个错误是创建一个大而全的 `company-common` 胖模块——把 MyBatis、Redis、WebFlux、Flowable、XXL-JOB、RocketMQ 全塞进去。结果网关被迫引入了阻塞式 Servlet 和数据库驱动，业务服务被迫背上 Flowable 引擎的几十张表，任何小改动都触发全仓库重编。

本文作为 **Common 能力专题（WIKI-08）** 的总纲篇，按 **L1 零基础入门 → L2 请求与事件生命周期 → L3 设计思路 → L4 业务架构 → L5 应用架构 → L6 数据与契约模型 → L7 技术架构**，讲透 Omni-Stack 为什么要把公共能力精准拆分为 **10 个高内聚公共库**，以及每个微服务该按什么红线按需引入。

---

## 一、L1 零基础入门：为什么不能做“一个胖 common”？

用建筑打比方：
- **`omni-common-core`** 是**建筑标准图纸与接口规格**（只规定插座尺寸和电压标准，本身不含任何水泥钢筋，连 Spring 框架都不依赖）；
- 其余 **9 个集成库** 是**专业机电模块**（水暖、强电、弱电、消防、电梯各自独立封装），每栋业务大楼（微服务）按自己实际需要插拔。

如果强行合并成 1 个胖模块，会立刻触发三大工程事故：
1. **Servlet vs WebFlux 线程模型冲突**：`omni-gateway` 运行在 Netty 非阻塞事件循环上，一旦误引阻塞式 `omni-common-redis` 或 Spring MVC，高并发下 Netty 线程会被瞬间饿死；
2. **审批引擎污染业务库**：如果把 Flowable 放进通用库，14 个业务服务启动时全都会尝试连接引擎表，彻底破坏“仅 `omni-workflow` 承载引擎”的边界；
3. **循环依赖与构建雪崩**：任何纯 DTO/异常改动都会迫使全部 18 个服务重编重测。

---

## 二、L2 端到端生命周期：一次请求与异步事件如何穿越 Common 模块

```mermaid
sequenceDiagram
    autonumber
    participant GW as omni-gateway<br/>(common-redis-reactive)
    participant Sec as omni-common-service<br/>(预认证 / 身份 / DataScope / XSS)
    participant Web as omni-common<br/>(TraceId / Jackson / 统一异常)
    participant AOP as omni-common-operlog<br/>(@OperLog 脱敏切面)
    participant DB as omni-common-mybatis<br/>(TenantLine → DataPermission → 分页)
    participant Outbox as omni-common-mqlog<br/>(ReliableMessageRelay)
    participant Job as omni-common-job<br/>(XXL-JOB 执行器)

    GW->>Sec: 1. 核验 JWT + 响应式黑名单，注入 X-Gateway-Assertion
    Sec->>Web: 2. 校验断言签名，绑定 ServiceIdentityContext & MDC traceId
    Web->>AOP: 3. 进入 Controller（经 Jackson 统一反序列化与 XSS 清洗）
    AOP->>DB: 4. 业务执行：自动拼接 tenant_id 与行级 DataScope
    DB->>Outbox: 5. 同事务写入 sys_mq_message (PENDING)
    AOP-->>Outbox: 6. 记录脱敏后的操作日志事件
    Outbox-->>Web: 7. 返回标准 R(T) 响应并在 finally 清理 ThreadLocal
    Job->>Outbox: 8. 后台 mqRelayHandler 每 10s 异步投递至 RocketMQ
```

---

## 三、L3 设计思路：纯契约内核 + Spring Boot 4 自动装配

Omni-Stack 的 Common 层严格遵守三条设计哲学：

1. **内核零框架依赖**：`omni-common-core` 生产依赖不含 Spring，仅提供 `R<T>`、`PageResult<T>`、`BaseEntity`、统一错误码与四大 SPI（`XssConfigProvider`、`ReliableMessageRelay`、`UserJobHandler`、内部调用契约），任何模块引入都不会引发依赖传递污染。
2. **约定优于配置（`AutoConfiguration.imports`）**：10 个模块中有 **8 个集成库**通过 Spring Boot 4 标准 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 实现开箱即用，且关键 Bean（如 `MybatisPlusInterceptor`、`MessageSender`）使用 `@ConditionalOnMissingBean`，允许业务服务优雅覆写。
3. **响应式与阻塞式严格分治**：`omni-common-redis`（Servlet 阻塞式）与 `omni-common-redis-reactive`（WebFlux 响应式）物理拆成两个独立 Artifact，从 Maven 依赖层面杜绝混用。

---

## 四、L4 业务架构：10 个 Common 公共库能力矩阵

| 模块 | 能力分组 | 核心职责 | 典型消费服务与禁区 |
|---|---|---|---|
| [`omni-common-core`](./common-core.md) | 纯契约内核 | `R<T>`、`PageResult<T>`、`BaseEntity`、业务异常、XSS/MQ/Job/内部调用 SPI | 全部 Servlet 服务；**生产零 Spring 依赖** |
| [`omni-common`](./common.md) | Web 与横切底座 | Jackson 统一序列化（含日期 `yyyy-MM-dd HH:mm:ss`）、全局异常处理、`TraceIdFilter`、三层 XSS 防护、Feign 重试、可选观测 | 除 Gateway 外的全部 Servlet 微服务 |
| [`omni-common-mybatis`](./common-mybatis.md) | 持久化底座 | MyBatis-Plus 3.5.16、MySQL 驱动、默认分页插件（可被服务覆写） | 全部 17 个带数据库的业务与底座服务 |
| [`omni-common-redis`](./common-redis.md) | 阻塞缓存 | Servlet 阻塞式 `RedisTemplate`、JSON 序列化、`RedisUtils` | **仅限 Servlet 服务；严禁 Gateway 引入** |
| [`omni-common-redis-reactive`](./common-redis-reactive.md) | 响应式缓存 | WebFlux 响应式 Redis 依赖与超时默认 YAML（无自定义自动装配） | **专供 `omni-gateway`（WebFlux）** |
| [`omni-common-service`](./common-service.md) | 领域服务安全套件 | 网关 HMAC 预认证、`ServiceIdentityContext`、内部 API 校验、`TenantLine`/`DataScope` 装配、Auth 客户端、XSS 远端回源 | **14 个领域业务服务直接引入**；`auth/base/workflow/gateway` 保留独立配置 |
| [`omni-common-operlog`](./common-operlog.md) | 操作审计 | `@OperLog` 切面、变更前后快照 Diff、`OperLogSanitizer` 27 字段脱敏、Outbox 优先生产者 | 13 个业务服务；**`omni-auth` 严禁引入**（安全审计走 `sys_audit_log`） |
| [`omni-common-job`](./common-job.md) | 分布式调度 | XXL-JOB 3.3.1 执行器、`XxlJobAdminClient`、`@SystemJobMeta` 扫描与自动注册 | 凡需注册系统任务或 Outbox 中继的微服务 |
| [`omni-common-mqlog`](./common-mqlog.md) | 可靠异步消息 | `ReliableMessageTemplate`、CAS 状态机中继、`RocketMqMessageSender`、管理查询端点、Outbox 指标 | **14 个接入 Outbox 的服务** |
| [`omni-common-workflow`](./common-workflow.md) | 流程引擎封装 | Flowable 8.0.0 自动配置与审批核心 SPI | **仅供 `omni-workflow` 独占；其他 17 服务严禁引入** |

---

## 五、L5 应用架构：Maven Reactor 依赖分层与红线隔离图

```mermaid
flowchart TB
    subgraph L0["Layer 0：纯契约内核（无其他 com.omni 依赖）"]
        Core["omni-common-core"]
        Job["omni-common-job"]
        RReactive["omni-common-redis-reactive"]
    end

    subgraph L1["Layer 1：单职责能力集成库"]
        Common["omni-common"]
        MyBatis["omni-common-mybatis"]
        Redis["omni-common-redis"]
        OperLog["omni-common-operlog"]
        MqLog["omni-common-mqlog<br/>(optional common-job)"]
        WF["omni-common-workflow"]
    end

    subgraph L2["Layer 2：领域服务组合套件"]
        Svc["omni-common-service<br/>(身份/租户/DataScope/XSS/内部调用)"]
    end

    subgraph Consumers["Layer 3：四类微服务消费者"]
        GW["omni-gateway (WebFlux)<br/>仅依赖 common-redis-reactive"]
        WFSvc["omni-workflow (8103)<br/>独占 common-workflow"]
        AuthSvc["omni-auth (8100)<br/>严禁 common-operlog"]
        Domain["14 个业务领域服务<br/>引入 common-service + 按需 mqlog/job/operlog"]
    end

    Core --> Common
    Core --> MyBatis
    Core --> Redis
    Core --> OperLog
    Core --> MqLog
    Core --> WF
    Job -.optional.-> MqLog

    Core --> Svc
    Common --> Svc
    MyBatis --> Svc
    Redis --> Svc

    RReactive --> GW
    WF --> WFSvc
    MyBatis --> AuthSvc
    Redis --> AuthSvc
    MqLog --> AuthSvc
    Svc --> Domain
    MqLog --> Domain
    Job --> Domain
    OperLog --> Domain
```

> [!WARNING]
> **Maven 构建顺序与依赖铁律**：执行后端构建时必须在仓库根或 `omni-backend/` 下通过 `./mvnw clean install` 由 Maven Reactor 按真实依赖拓扑先安装 `omni-common-core`，再安装其余 9 个公共库，最后编译业务微服务。严禁在 `omni-gateway` 中引入任何 Servlet / 阻塞 Redis 模块，也严禁在业务服务中引入 `omni-common-workflow`。

---

## 六、L6 数据与契约架构：全平台统一数据信封与基础实体模型

所有通过 Common 层接入的微服务共用四份核心数据契约，保证前端与跨服务调用无需为每个模块写一套适配逻辑：

| 契约类型 | 核心类 / 结构 | 强制约束 |
|---|---|---|
| **统一 HTTP 响应信封** | `R<T> { code, message, data, timestamp }` | 全部 Controller 必须返回 `R<T>`；分页响应固定为 `R<PageResult<T>>`；前端类型仅在 `src/types/api.ts` 定义一份 |
| **标准审计基类** | `BaseEntity { id, createTime, updateTime, createBy, updateBy, deleted, version }` | 全部 `Serializable` 类强制声明 `serialVersionUID`；时间统一 `yyyy-MM-dd HH:mm:ss` |
| **可靠消息发件箱** | `sys_mq_message`（Liquibase `common/0001-mq-schema.yaml`） | 显式 `tenant_id`、六态 CAS、`producer_trace_id`，全平台 14 库统一 Schema |
| **操作日志载荷** | `OperLogMessage { eventId, tenantId, module, before, after, diff }` | 落库前经 `OperLogSanitizer` 脱敏，`eventId` 保证 `omni-base` 消费幂等 |

---

## 七、L7 技术架构：五大核心 SPI 扩展点与接入自检

新业务微服务接入 Omni-Stack 时，只需实现以下标准 SPI 即可自动获得全套底座能力，无需复制粘帖拦截器或过滤器代码：

| 扩展目标 | 实现接口 / 注解 | 自动装配效果 |
|---|---|---|
| **三层 XSS 防护** | 实现 `XssConfigProvider` SPI（或引入 `omni-common-service` 复用 Auth 回源） | `omni-common` 自动注册请求过滤器 + Jackson 反序列化清洗 |
| **多租户自动过滤** | 声明 `TenantTablePolicy` Bean + 开启 `omni.service.tenant.enabled=true` | `ServicePersistenceAutoConfiguration` 自动挂接 `TenantLineInnerInterceptor`（并排除 `sys_mq_message`） |
| **行级数据权限** | 声明领域 `MultiDataPermissionHandler` + 开启 `omni.service.data-scope.enabled=true` | 强制排在 `PaginationInnerInterceptor` 之前执行，防止分页总数泄露 |
| **新 MQ Broker 适配** | 实现 `MessageSender` 策略接口（按 `broker_type` 路由） | 无需修改任何 `MqMessageRelayService` 中继与退避逻辑 |
| **新定时任务接入** | 系统任务双标 `@XxlJob` + `@SystemJobMeta`；个人任务实现 `UserJobHandler` 且 Bean 名等于 `type_code` | 启动自动扫描注册并纳入平台统一任务治理台 |

---

## 下一步阅读

按模块深入源码与配置细节：
- [omni-common-core](./common-core.md) · [omni-common](./common.md) · [omni-common-service](./common-service.md)
- [omni-common-mybatis](./common-mybatis.md) · [omni-common-redis](./common-redis.md) · [omni-common-redis-reactive](./common-redis-reactive.md)
- [omni-common-operlog](./common-operlog.md) · [omni-common-job](./common-job.md) · [omni-common-mqlog](./common-mqlog.md) · [omni-common-workflow](./common-workflow.md)
