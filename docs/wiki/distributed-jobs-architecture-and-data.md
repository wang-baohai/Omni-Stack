# 8. 分布式定时任务四层架构、跨服务执行器与双库一致性

前面 7 篇从生活化的闹钟比喻讲到 XXL-JOB 触发机制、系统任务与个人任务双轨模型及工作台实操。本文作为 **分布式定时任务专题（WIKI-13）** 的全景架构参考，按 **L4 业务架构 → L5 应用架构 → L6 数据架构 → L7 技术架构** 完整收口全平台的系统调度地图、双库补偿状态机与二次开发铁律。

---

## 一、L4 业务架构：系统任务 × 个人任务双轨能力矩阵

在企业级平台中，把“平台后台运维任务”与“业务员给自己设的提醒/导出任务”塞进同一张调度表会带来灾难性的权限失控。Omni-Stack 将调度能力彻底拆为两条物理与权限隔离的轨道：

| 对比维度 | 轨道 A：系统任务（System Job） | 轨道 B：个人任务（User Job / 我的任务） |
|---|---|---|
| **目标读者与归属** | 平台运维与各业务微服务后台批处理（归属具体服务） | 普通租户员工在工作台自助创建的定时提醒与业务助手（归属 `tenantId + createBy`） |
| **注册方式** | 代码声明 `@XxlJob` + `@SystemJobMeta` 双注解，启动时自动扫描注册 | 用户在「我的工作台」填表单，由 `omni-base` 写本地库并调用 `XxlJobAdminClient` 注册 |
| **权限守卫** | 后台管理接口强校验 `job:system-job:list/manage` | **严禁添加 `@PreAuthorize`**；全部端点强制逐行 `MyJobController.verifyOwnership(id, tenantId, username)` |
| **XXL-JOB Handler** | 每个任务拥有独立 `handlerName`（按服务执行器 AppName 隔离） | **所有个人任务共用唯一入口 `userJobExecuteHandler`**，靠 JSON `executorParam` 中的 `jobType` 路由 |
| **日志落位** | 直接查询 XXL-JOB Admin 调度日志 | 落地至 `omni_base.sys_user_job_log`，按父任务归属权展示在工作台 |

### 全平台内置系统任务全景目录

| 所属服务 | 执行器 Handler（`@XxlJob`） | 调度职责与业务意义 |
|---|---|---|
| **14 个 Outbox 服务**（通用） | `mqRelayHandler` | 每 10 秒（`0/10 * * * * ?`）扫描各自库 `sys_mq_message`，驱动 Transactional Outbox 异步可靠投递 |
| **`omni-base`（8101）** | `operLogArchiveHandler` | 定时归档冷数据操作日志，控制热表体积并保障审计查询性能 |
| **`omni-inventory`（8109）** | `warehouseReceiptRetryHandler` | 扫描处于待收货/异常挂起状态的仓储质检接续事件，自动重试恢复 |
| **`omni-finance`（8110）** | `creditReconciliationJobHandler`、`creditTempLimitExpiryJobHandler` | 定期核对客商信控资金池余额一致性，自动回收已过期的临时授信额度 |
| **`omni-flight`（8115）** | `flightScheduleGenerateHandler` | 按航季模板自动滚动生成未来 14 天动态航班实例与业载基线 |
| **`omni-pricing`（8116）** | `guideGenerateJobHandler`、`quotaFlightAdjustJobHandler`、`quotaCheckCalcJobHandler` | 自动批量生成运价指南表、随航班变更重算协议配额、按周期核算代理协议考核量 |

---

## 二、L5 应用架构：XXL-JOB Admin 与微服务执行器协同拓扑

调度中心（XXL-JOB Admin 3.3.1）只负责“到点发 HTTP 触发指令与收集回调日志”，**绝不承载任何业务代码，也不是个人任务归属权的权威源**；所有业务执行分散在引入了 `omni-common-job` 的各微服务进程内：

```mermaid
flowchart TB
    subgraph Admin["XXL-JOB Admin (3.3.1 调度中心)"]
        Sched["Cron 调度引擎 / 路由策略 / 故障转移"]
        RegCenter["执行器注册表 (xxl_job_group)"]
        AdminAPI["Admin HTTP API (Cookie 会话认证)"]
    end

    subgraph Base["omni-base (8101 · 调度治理与个人任务枢纽)"]
        SysCtrl["SystemJobController<br/>job:system-job:*"]
        MyCtrl["MyJobController<br/>verifyOwnership() 逐行归属校验"]
        UserSvc["UserJobServiceImpl<br/>远端先行 / 精确补偿"]
        Exec["userJobExecuteHandler (共享入口)"]
        Router["UserJobHandlerRegistry<br/>按 type_code 路由到 Spring Bean"]
    end

    subgraph CommonJob["omni-common-job（各业务服务引入）"]
        Client["XxlJobAdminClient<br/>volatile 内存 Cookie + 自动重登"]
        Scanner["SystemJobRegistry<br/>扫描 @XxlJob + @SystemJobMeta"]
        AutoReg["XxlJobAutoConfiguration<br/>启动自动注册缺失任务（保留旧 Cron）"]
    end

    subgraph Services["业务执行器集群（独立 AppName）"]
        S1["omni-finance / omni-inventory<br/>信控对账 · 仓储质检重试"]
        S2["omni-flight / omni-pricing<br/>14天排班 · 运价指南与配额核算"]
        S3["14 服务 mqRelayHandler<br/>Outbox 异步消息中继"]
    end

    MyCtrl --> UserSvc --> Client --> AdminAPI
    SysCtrl --> Client
    Scanner --> AutoReg --> Client
    Sched -->|"HTTP 触发 userJobExecuteHandler + JSON UserJobMessage"| Exec --> Router
    Sched -->|"按 AppName + handlerName 精准触发"| S1
    Sched -->|"按 AppName + handlerName 精准触发"| S2
    Sched -->|"按 AppName 隔离触发"| S3
```

---

## 三、L6 数据架构：`omni_base` 业务表 × `xxl_job` 调度库双库 ER 模型

个人任务横跨 **`omni_base`（业务归属权威）** 与 **`xxl_job`（调度运行引擎）** 两个物理库，靠 `xxl_job_id` 精确锚定，严禁按任务名称模糊匹配：

```mermaid
erDiagram
    sys_user_job_type ||--o{ sys_user_job : "defines_type_and_schema"
    sys_user_job ||--o{ sys_user_job_log : "records_executions"
    sys_user_job ||--|| xxl_job_info : "bound_by_xxl_job_id"
    xxl_job_group ||--o{ xxl_job_info : "routes_executor"
    xxl_job_info ||--o{ xxl_job_log : "triggers_callbacks"

    sys_user_job_type {
        bigint id PK
        varchar type_code UK "全局唯一，须与 @Component Bean 名精确一致"
        varchar type_name
        json param_template "JSON Schema 表单定义"
        tinyint status "全局共享目录，无 tenant_id"
    }
    sys_user_job {
        bigint id PK
        bigint tenant_id "强制租户隔离"
        varchar create_by "verifyOwnership 归属核心"
        varchar job_type FK "对应 type_code"
        varchar cron_expr
        json job_params
        int xxl_job_id "远端调度任务 ID"
        tinyint status "1=启用, 0=暂停"
    }
    sys_user_job_log {
        bigint id PK
        bigint tenant_id
        bigint job_id FK
        tinyint status "1=成功, 0=失败"
        text execute_result
        datetime execute_time
    }
    xxl_job_info {
        int id PK
        int job_group FK
        varchar executor_handler "固定 userJobExecuteHandler 或系统 handler"
        text executor_param "UserJobMessage JSON (含 jobId/tenantId/jobType)"
        varchar schedule_conf "Cron 表达式"
        tinyint trigger_status "1=运行, 0=停止"
    }
```

### 三张本地表的租户边界

| 表名 | 是否有 `tenant_id` | 权限与查询守卫 |
|---|---|---|
| `sys_user_job_type` | **无**（平台级共享目录） | 仅维护接口需要 `job:user-job-type:*`；全租户用户读取启用类型列表 |
| `sys_user_job` | **有**（强制归属） | 列表与统计固定当前 `tenantId + createBy`；单条操作全部经 `verifyOwnership()` 校验 |
| `sys_user_job_log` | **有**（随 `UserJobMessage` 写入） | 工作台入口先校验父任务 `sys_user_job` 归属权，再按 `job_id` 查询明细日志 |

---

## 四、L7 技术架构：跨库一致性、Cookie 安全与防静默路由红线

### 4.1 个人任务 CRUD 跨双库一致性状态机

由于 `omni_base` 与 `xxl_job` 分属两个独立数据库且通过 HTTP 交互，无法使用本地 ACID 事务，因此 `UserJobServiceImpl` 遵循严格的 **“远端先行 + 精确补偿 + 未知保留”** 原则：

```mermaid
flowchart LR
    subgraph Create["新建个人任务"]
        C1["1. 插入 sys_user_job<br/>生成本地 jobId"] --> C2["2. 调 Admin API 注册<br/>executorParam 含 tenantId+jobId"]
        C2 -->|"成功"| C3["3. 回填 xxl_job_id"]
        C2 -->|"注册/回填失败"| C4["4. 按组+handler+param 精确反查清理远端"]
        C4 -->|"确认远端无残留"| C5["删除本地行，杜绝孤儿任务"]
        C4 -->|"远端状态未知"| C6["保留本地关联并报错<br/>待对账，禁止盲目删库或重创"]
    end

    subgraph Mutate["编辑 / 启停 / 删除已关联任务"]
        M1["1. 先调用 XXL-JOB Admin API"] -->|"远端失败"| M2["保留本地旧值与关联，直接报错"]
        M1 -->|"远端成功（删除需分页核验无残留）"| M3["2. 提交本地 sys_user_job 变更"]
    end
```

### 4.2 五条核心工程铁律

1. **双注解缺一不可**：新增系统任务必须同时标注 `@XxlJob("handlerName")` 与 `@SystemJobMeta(...)`，缺少任一注解将导致 `SystemJobRegistry` 扫描不到该任务，从而无法在管理台展示与自动注册。
2. **个人任务处理器 Bean 名精确对齐**：实现 `UserJobHandler` 的 Spring `@Component("xxx")` Bean 名称必须与 `sys_user_job_type.type_code` 一字不差；拼写不一致会导致 `UserJobHandlerRegistry` 运行期静默找不到处理器并记失败日志。
3. **单入口多路由 + 显式租户**：`UserJobMessage` 固定携带 `{ jobId, tenantId, jobType, jobName, jobParams }`；处理器在执行业务逻辑时必须显式消费 `message.getTenantId()`，严禁读取 HTTP 线程上下文，且业务副作用必须幂等（Cron 自动触发与用户手动点击“立即执行”可能并发重叠）。
4. **`volatile` 内存会话 Cookie**：`XxlJobAdminClient` 登录 XXL-JOB Admin 获得的会话 Cookie 仅驻留 JVM 内存（`volatile`），绝不落盘、不写入配置或日志；遇到 `code != 200` 或 `not login` 时自动重登并重试一次。
5. **日期时间统一格式**：所有调度触发时间、执行日志与查询条件统一使用 `yyyy-MM-dd HH:mm:ss`，前端 `el-date-picker` 强制声明 `value-format="YYYY-MM-DD HH:mm:ss"`。

---

## 延伸阅读

- [从零认识分布式调度](./distributed-jobs-principles.md)
- [系统与个人双轨架构](./distributed-jobs-project.md)
- [调度中心实景操作](./distributed-jobs-admin.md)
- [失败恢复与任务扩展](./distributed-jobs-recovery.md)
- [定时任务系统工程事实](../scheduling.md)
