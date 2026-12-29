# 0. Common Libraries Overview: Why Split Into 10 Shared Modules & Four-Layer Architecture

When engineering teams build a microservice scaffold, the most common first mistake is creating a single monolithic `company-common` fat module — stuffing MyBatis, Redis, WebFlux, Flowable, XXL-JOB, and RocketMQ into one JAR. The immediate fallout: the reactive gateway pulls in blocking Servlet and JDBC drivers, business services inherit dozens of Flowable engine tables, and every minor DTO change triggers a full-repository rebuild.

As the master overview for the **Common Capabilities series (WIKI-08)**, this article walks through **L1 Fundamentals -> L2 Request & Event Lifecycle -> L3 Design Rationale -> L4 Business Architecture -> L5 Application Architecture -> L6 Data & Contract Model -> L7 Technical Architecture**, explaining why Omni-Stack cleanly splits shared infrastructure into **10 cohesive common libraries** and the exact dependency rules every microservice must follow.

---

## 1. L1 Fundamentals: Why Avoid a Single "Fat Common" Module?

Using a building analogy:
- **`omni-common-core`** is the **architectural standard and interface blueprint** (it specifies outlet dimensions and voltage standards without carrying a single brick or steel beam — it does not even depend on Spring).
- The remaining **9 integration libraries** are **specialized MEP modules** (plumbing, power, networking, fire safety, elevators — each independently encapsulated) that every microservice plugs in strictly on demand.

Collapsing them into one fat module immediately triggers three engineering incidents:
1. **Servlet vs. WebFlux Thread-Model Collision**: `omni-gateway` runs on a non-blocking Netty event loop. Pulling in blocking `omni-common-redis` or Spring MVC starves Netty threads under concurrency.
2. **Workflow Engine Polluting Business Databases**: Putting Flowable inside a shared common JAR causes all 14 business services to probe workflow engine tables on startup, destroying the rule that only `omni-workflow` hosts Flowable.
3. **Cyclic Dependencies & Build Avalanches**: Any pure DTO or exception tweak forces all 18 services to recompile and retest.

---

## 2. L2 End-to-End Lifecycle: How One Request & Async Event Cross the Common Stack

```mermaid
sequenceDiagram
    autonumber
    participant GW as omni-gateway<br/>(common-redis-reactive)
    participant Sec as omni-common-service<br/>(Pre-Auth / Identity / DataScope / XSS)
    participant Web as omni-common<br/>(TraceId / Jackson / Global Exception)
    participant AOP as omni-common-operlog<br/>(@OperLog Sanitizing Aspect)
    participant DB as omni-common-mybatis<br/>(TenantLine → DataPermission → Pagination)
    participant Outbox as omni-common-mqlog<br/>(ReliableMessageRelay)
    participant Job as omni-common-job<br/>(XXL-JOB Executor)

    GW->>Sec: 1. Verify JWT + reactive blacklist, inject X-Gateway-Assertion
    Sec->>Web: 2. Verify assertion signature, bind ServiceIdentityContext & MDC traceId
    Web->>AOP: 3. Enter Controller (unified Jackson deserialization & XSS sanitization)
    AOP->>DB: 4. Execute domain logic: auto-inject tenant_id & row-level DataScope
    DB->>Outbox: 5. Write sys_mq_message (PENDING) inside the same local transaction
    AOP-->>Outbox: 6. Enqueue sanitized operation-log event
    Outbox-->>Web: 7. Return standard R(T) envelope and clear ThreadLocal in finally
    Job->>Outbox: 8. Background mqRelayHandler delivers to RocketMQ every 10s
```

---

## 3. L3 Design Rationale: Pure-Contract Core + Spring Boot 4 Auto-Configuration

Omni-Stack's Common layer adheres to three strict design principles:

1. **Zero Framework Dependencies in the Core**: `omni-common-core` carries no Spring production dependencies. It defines `R<T>`, `PageResult<T>`, `BaseEntity`, unified error codes, and four SPIs (`XssConfigProvider`, `ReliableMessageRelay`, `UserJobHandler`, and internal-call contracts) so any module can depend on it with zero transitive pollution.
2. **Convention over Configuration (`AutoConfiguration.imports`)**: **8 of the 10 modules** wire themselves automatically via Spring Boot 4's `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`, while key beans (`MybatisPlusInterceptor`, `MessageSender`) use `@ConditionalOnMissingBean` so services can override them cleanly.
3. **Strict Separation of Reactive vs. Blocking Redis**: `omni-common-redis` (blocking Servlet) and `omni-common-redis-reactive` (reactive WebFlux) are separate Maven artifacts, making accidental mixing impossible at build time.

---

## 4. L4 Business Architecture: Capability Matrix of the 10 Common Libraries

| Module | Capability Group | Core Responsibilities | Typical Consumers & Forbidden Usage |
|---|---|---|---|
| [`omni-common-core`](./common-core.en.md) | Pure-Contract Core | `R<T>`, `PageResult<T>`, `BaseEntity`, business exceptions, XSS/MQ/Job/internal-call SPIs | All Servlet services; **zero Spring runtime dependencies** |
| [`omni-common`](./common.en.md) | Web & Cross-Cutting Base | Unified Jackson serialization (`yyyy-MM-dd HH:mm:ss`), global exception handler, `TraceIdFilter`, 3-layer XSS defense, Feign retries, optional observability | All Servlet microservices except Gateway |
| [`omni-common-mybatis`](./common-mybatis.en.md) | Persistence Base | MyBatis-Plus 3.5.16, MySQL driver, default pagination plugin (overridable per service) | All 17 database-backed business & platform services |
| [`omni-common-redis`](./common-redis.en.md) | Blocking Cache | Blocking Servlet `RedisTemplate`, JSON serialization, `RedisUtils` | **Servlet services only; strictly forbidden in Gateway** |
| [`omni-common-redis-reactive`](./common-redis-reactive.en.md) | Reactive Cache | Reactive WebFlux Redis dependencies & default timeout YAML (no custom auto-config) | **Dedicated to `omni-gateway` (WebFlux)** |
| [`omni-common-service`](./common-service.en.md) | Domain Service Security Suite | Gateway HMAC pre-auth, `ServiceIdentityContext`, internal API verification, `TenantLine`/`DataScope` wiring, Auth client, remote XSS config fallback | **Directly used by 14 domain services**; `auth/base/workflow/gateway` keep standalone configs |
| [`omni-common-operlog`](./common-operlog.en.md) | Operation Audit | `@OperLog` aspect, before/after snapshot diff, `OperLogSanitizer` 27-field masking, Outbox-first producer | 13 business services; **strictly forbidden in `omni-auth`** (auth uses `sys_audit_log`) |
| [`omni-common-job`](./common-job.en.md) | Distributed Scheduling | XXL-JOB 3.3.1 executor, `XxlJobAdminClient`, `@SystemJobMeta` scanning & auto-registration | Any microservice registering system jobs or the Outbox relay |
| [`omni-common-mqlog`](./common-mqlog.en.md) | Reliable Async Messaging | `ReliableMessageTemplate`, CAS state-machine relay, `RocketMqMessageSender`, admin query endpoints, Outbox metrics | **14 Outbox-enabled services** |
| [`omni-common-workflow`](./common-workflow.en.md) | Workflow Engine Wrapper | Flowable 8.0.0 auto-configuration & core approval SPIs | **Exclusive to `omni-workflow`; strictly forbidden in the other 17 services** |

---

## 5. L5 Application Architecture: Maven Reactor Layers & Dependency Guardrails

```mermaid
flowchart TB
    subgraph L0["Layer 0: Pure-Contract & Leaf Modules (No Other com.omni Deps)"]
        Core["omni-common-core"]
        Job["omni-common-job"]
        RReactive["omni-common-redis-reactive"]
    end

    subgraph L1["Layer 1: Single-Responsibility Integration Libraries"]
        Common["omni-common"]
        MyBatis["omni-common-mybatis"]
        Redis["omni-common-redis"]
        OperLog["omni-common-operlog"]
        MqLog["omni-common-mqlog<br/>(optional common-job)"]
        WF["omni-common-workflow"]
    end

    subgraph L2["Layer 2: Domain Service Composite Suite"]
        Svc["omni-common-service<br/>(Identity / Tenant / DataScope / XSS / Internal Calls)"]
    end

    subgraph Consumers["Layer 3: Four Classes of Microservice Consumers"]
        GW["omni-gateway (WebFlux)<br/>Depends only on common-redis-reactive"]
        WFSvc["omni-workflow (8103)<br/>Sole consumer of common-workflow"]
        AuthSvc["omni-auth (8100)<br/>Strictly excludes common-operlog"]
        Domain["14 Business Domain Services<br/>common-service + opt-in mqlog/job/operlog"]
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
> **Maven Build Order & Dependency Guardrails**: Always build the backend from the repository root or `omni-backend/` via `./mvnw clean install` so the Maven reactor installs `omni-common-core` first, followed by the remaining 9 common libraries, before compiling microservices. Never add Servlet or blocking Redis libraries to `omni-gateway`, and never add `omni-common-workflow` to any business service.

---

## 6. L6 Data & Contract Architecture: Unified Platform Envelopes & Base Models

Every microservice integrating the Common layer shares four standardized data contracts so the frontend and inter-service callers never need per-module adapters:

| Contract Type | Core Class / Schema | Mandatory Constraints |
|---|---|---|
| **Unified HTTP Envelope** | `R<T> { code, message, data, timestamp }` | Every Controller returns `R<T>`; paginated endpoints return `R<PageResult<T>>`; frontend types live exclusively in `src/types/api.ts` |
| **Standard Audit Base Entity** | `BaseEntity { id, createTime, updateTime, createBy, updateBy, deleted, version }` | Every `Serializable` class declares `serialVersionUID`; all timestamps format as `yyyy-MM-dd HH:mm:ss` |
| **Transactional Outbox Table** | `sys_mq_message` (Liquibase `common/0001-mq-schema.yaml`) | Explicit `tenant_id`, 6-state CAS machine, `producer_trace_id`; identical schema across 14 service databases |
| **Operation Log Payload** | `OperLogMessage { eventId, tenantId, module, before, after, diff }` | Sanitized by `OperLogSanitizer` before persistence; `eventId` guarantees idempotent consumption in `omni-base` |

---

## 7. L7 Technical Architecture: Five Core SPI Extension Points & Onboarding Checklist

When onboarding a new business microservice to Omni-Stack, implement these standard SPIs to inherit the full platform foundation without copying filter or interceptor boilerplate:

| Extension Goal | Interface / Annotation to Implement | Auto-Configuration Outcome |
|---|---|---|
| **Three-Layer XSS Defense** | Implement `XssConfigProvider` SPI (or include `omni-common-service` to reuse Auth fallback) | `omni-common` auto-registers the servlet filter + Jackson sanitizing deserializer |
| **Automatic Multi-Tenancy** | Declare a `TenantTablePolicy` bean + set `omni.service.tenant.enabled=true` | `ServicePersistenceAutoConfiguration` wires `TenantLineInnerInterceptor` (excluding `sys_mq_message`) |
| **Row-Level Data Permissions** | Declare a domain `MultiDataPermissionHandler` + set `omni.service.data-scope.enabled=true` | Automatically ordered ahead of `PaginationInnerInterceptor` to prevent pagination count leaks |
| **New MQ Broker Adapter** | Implement the `MessageSender` strategy interface (routed by `broker_type`) | Zero changes required to `MqMessageRelayService` relay or backoff logic |
| **New Scheduled Jobs** | Annotate system jobs with `@XxlJob` + `@SystemJobMeta`; implement `UserJobHandler` with Bean name matching `type_code` | Auto-discovered and registered at startup into the unified scheduling console |

---

## Next Reading

Dive into each library's source code and configuration details:
- [omni-common-core](./common-core.en.md) · [omni-common](./common.en.md) · [omni-common-service](./common-service.en.md)
- [omni-common-mybatis](./common-mybatis.en.md) · [omni-common-redis](./common-redis.en.md) · [omni-common-redis-reactive](./common-redis-reactive.en.md)
- [omni-common-operlog](./common-operlog.en.md) · [omni-common-job](./common-job.en.md) · [omni-common-mqlog](./common-mqlog.en.md) · [omni-common-workflow](./common-workflow.en.md)
