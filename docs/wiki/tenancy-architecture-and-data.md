# 7. 多租户与数据隔离四层架构与 17 库隔离矩阵

前面 6 篇从生活化的“共享大楼与门禁”讲到 MyBatis-Plus 拦截器源码、网关签名断言、行级数据范围与后台异步上下文。本文作为 **多租户与数据隔离专题（WIKI-06）** 的全景架构参考，将整个平台按 **L4 业务架构 → L5 应用架构 → L6 数据架构 → L7 技术架构** 完整收口，并补齐全栈 **18 个常驻服务 / 17 个业务数据库** 的真实隔离策略矩阵与新租户开通编排。

---

## 一、L2 端到端业务流：新租户从开通到首笔隔离写入

很多团队把“多租户”误解为“给表加一个 `tenant_id` 字段”。但在真实 SaaS 与集团化部署里，一家新企业从注册开通到第一笔业务单据落盘，必须经历 **开通编排 → 登录选租户 → 网关签发断言 → 拦截器自动拼装 → 跨服务事件显式传递** 五个闭环阶段：

```mermaid
sequenceDiagram
    autonumber
    actor Admin as 平台超级管理员
    participant Auth as omni-auth (8100)
    participant Outbox as sys_mq_message / RocketMQ
    participant Domain as 订阅模块 (Base/Workflow/CRM/SRM/Procurement)
    participant GW as omni-gateway (8102)
    participant Biz as 业务域服务 (8104~8117)

    Admin->>Auth: POST 创建新租户（指定模板租户）
    Auth->>Auth: 置为 PROVISIONING，克隆角色/sys_permission/默认管理员
    Auth->>Outbox: 同事务写入 tenant.provision-requested.v1
    Outbox-->>Domain: 异步投递初始化事件
    Domain->>Domain: 幂等初始化默认配置与路由，写回执
    Domain->>Outbox: 发布 tenant.provision-result.v1
    Auth->>Auth: 校验所有必选收据（sys_tenant_provision_receipt）→ 置为 ACTIVE
    Note over Auth: 未达 ACTIVE（PROVISIONING/FAILED）的新租户登录直接返回 409
    Admin->>GW: 租户管理员登录获取含 tenant_id 的 JWT
    GW->>GW: 验签+查黑名单，剥离客户端外来头，签发 X-Gateway-Assertion
    GW->>Biz: 透传 X-Tenant-Id + X-Gateway-Assertion
    Biz->>Biz: GatewayPreAuthenticationFilter → ServiceIdentityFilter → TenantLine + DataPermission
    Biz-->>GW: 仅返回当前租户且当前行级范围内的记录，finally 清理 ThreadLocal
```

> [!IMPORTANT]
> **7 大 ERP 业务模块的新租户开账边界**：根据 `scaffold/catalog/modules.yaml`，`auth / base / workflow / crm / srm / procurement` 通过 `tenant.provision-requested.v1` 自动完成异步初始化；而 `master / inventory / finance / sales / manufacturing / project / hr` 显式声明为 `none`（不自动注入业务种子），新租户进入 `ACTIVE` 后，必须由租户管理员按「主数据法人 → 会计科目/账簿 → 仓库/物料 → 审批路由」的正式开账顺序配置业务基线。

---

## 二、L4 业务架构：四道租户与数据权限防线

多租户隔离不是单一开关，而是四道层层收窄的业务防线：

| 防线层级 | 业务语义 | 拦截的对象 | 典型失效风险 |
|---|---|---|---|
| **防线 1：租户开通门禁** | 仅 `provisioning_status = 'ACTIVE'` 的租户允许登录与签发令牌 | 未完成初始化或初始化失败的租户 | 半初始化租户提前写入脏业务数据 |
| **防线 2：企业边界隔离（Tenant）** | 甲公司与乙公司数据绝对不可互见 | `TenantLineInnerInterceptor` 或显式 `WHERE tenant_id = ?` | 租户上下文缺失回退默认值，或漏加 `tenant_id` 导致串库 |
| **防线 3：组织与个人行级范围（DataScope）** | 同一企业内按 `SELF / DEPT / DEPT_AND_BELOW / CUSTOM / TENANT / ALL` 控制可见行 | `ServiceDataScopeAspect` + 领域 `DataPermissionHandler` | 销售员看到跨部门大客户，或跨权限把角色宽范围混用 |
| **防线 4：业务归属与职责分离（Ownership & SoD）** | 本人待办、我的资产、个人任务与审批回避规则 | `verifyOwnership()` / `current_user_id` / SoD 申请人回避 | 同部门同事误操作他人草稿或自己审批自己提交的单据 |

---

## 三、L5 应用架构：跨服务租户上下文传递拓扑

不同入口（浏览器请求、内部 Feign 调用、MQ 消费者、XXL-JOB 执行器）建立租户上下文的组件路径截然不同，必须严格区分：

```mermaid
flowchart TB
    subgraph Entry["四类入口通道"]
        E1["浏览器 / SPA 请求<br/>Bearer JWT"]
        E2["微服务内部调用<br/>X-Internal-Token + X-Tenant-Id"]
        E3["RocketMQ 消费者<br/>Event Payload 显式 tenantId"]
        E4["XXL-JOB 执行器<br/>UserJobMessage.tenantId / 全租户扫描"]
    end

    subgraph GW["网关防篡改层 (omni-gateway)"]
        G1["AuthFilter (order=-100)<br/>剥离外来头 + 验签 JWT + 签发 HMAC 断言"]
        G2["TenantHeaderValidationFilter (order=100)<br/>拦截 /api/** 缺失 X-Tenant-Id → HTTP 400"]
    end

    subgraph Svc["领域服务安全与持久化链 (omni-common-service)"]
        S1["GatewayPreAuthenticationFilter<br/>校验 X-Gateway-Assertion (±300s)"]
        S2["ServiceIdentityFilter<br/>绑定 ServiceIdentityContext (finally 清理)"]
        S3["@ServiceDataScope 切面<br/>按 permissionCode 向 omni-auth 解析真实范围"]
        S4["MyBatis-Plus 拦截链<br/>TenantLine → DataPermission → OptimisticLock → Pagination"]
    end

    E1 --> G1 --> G2 --> S1 --> S2 --> S3 --> S4
    E2 --> S2
    E3 -->|"显式传参或按事件租户建立上下文"| S4
    E4 -->|"系统任务跨租户扫描 / 个人任务校验归属"| S4
```

### 关键架构差异（不可一概而论）

1. **14 个接入 `omni-common-service` 的领域服务**：统一使用 `GatewayPreAuthenticationFilter` → `ServiceIdentityFilter` → `ServicePersistenceAutoConfiguration` 拦截器链，缺少合法 `ServiceIdentityContext` 时直接失败关闭（Fail-Closed）。
2. **`omni-auth`（8100）**：不挂载通用 `TenantLine` 插件；登录与核心查询通过显式 `WHERE tenant_id = #{tenantId}` SQL 约束，并维护自有 `DataPermissionHandler` 与 `sys_tenant_provision_receipt` 编排表。
3. **`omni-base`（8101）**：字典、操作日志、MQ 查询、个人任务均按显式 `tenantId` 参数或请求头过滤；`MyJobController` 采用逐行 `verifyOwnership()` 校验 `createBy == currentUser`，而非 `@PreAuthorize`。
4. **`omni-workflow`（8103）**：独立配置 `Tenant → Optimistic → Pagination` 链，仅拦截 `wf_*` 业务表；Flowable 原生 `ACT_*` 表走引擎内置租户字段，原始 JDBC `SELECT ... FOR UPDATE` 发布锁须由业务层显式带租户校验。
5. **`omni-gateway`（8102）**：基于 WebFlux + `omni-common-redis-reactive`，不直连业务库，只负责 JWT 校验、响应式黑名单检查、剥离客户端伪造头与 HMAC 断言签发。

---

## 四、L6 数据架构：全栈 18 服务 / 17 业务库隔离策略矩阵与 ER 模型

### 4.1 18 个常驻服务租户与 DataScope 权威矩阵

下表对齐仓库实际配置（`application.yml`、`TenantTablePolicy` 与各领域 `DataPermissionHandler`）：

| 服务 | 业务库 | `TenantLine` 状态与拦截前缀 | 明确排除表（不走 TenantLine） | `data-scope` 与行级过滤映射 |
|---|---|---|---|---|
| `omni-auth` | `omni_auth` | 显式 SQL `tenant_id`（无全局插件） | `sys_tenant`、`oauth2_registered_client`（全局目录） | 自有处理器；在线用户结合 Redis + DB 核对租户与组织 |
| `omni-base` | `omni_base` | 显式 `tenantId` 参数/请求头过滤 | `sys_user_job_type`（共享类型目录）、`sys_mq_message` | 个人任务逐行 `verifyOwnership()`；日志与 MQ 强制按租户过滤 |
| `omni-gateway` | 无业务库 | 仅做 JWT + `TenantHeaderValidationFilter` | — | 无库；剥离外来身份头并签发 `X-Gateway-Assertion` |
| `omni-workflow` | `omni_workflow` | 独立拦截器，仅拦 `wf_*` | `ACT_*`（Flowable 引擎表）、`sys_mq_message` | 按租户 + 发起人/当前处理人（assignee）精确过滤 |
| `omni-crm` | `omni_crm` | `enabled=true`，仅拦 `crm_*` | `sys_mq_message` | `enabled=true`；`owner_user_id` / `owner_unit_id` |
| `omni-srm` | `omni_srm` | `enabled=true`，仅拦 `srm_*` | `sys_mq_message` | `enabled=true`；供应商/评估主表 `owner_*`，子表经主表继承；门户严禁写入内部 owner |
| `omni-procurement` | `omni_procurement` | `enabled=true`，仅拦 `proc_*` | `sys_mq_message` | `enabled=true`；请购单用 `requester_*`，RFQ/PO/GR 用 `owner_*`，明细继承；物料/分类租户共享 |
| `omni-asset` | `omni_asset` | `enabled=true`，仅拦 `ast_*` | `sys_mq_message` | `enabled=true`；管理视图 `owner_*`；我的资产固定 `current_user_id`；调拨/处置/盘点经 `ast_asset` 继承 |
| `omni-master` | `omni_master` | `enabled=true`，仅拦 `md_*` | `sys_mq_message` | `enabled=true`；`MasterDataPermissionHandler` 按授权法人与行范围过滤客商法人绑定与变更单 |
| `omni-inventory` | `omni_inventory` | `enabled=true`，仅拦 `inv_*` | `sys_mq_message` | `enabled=false`；由功能权限、仓库/法人边界与单据状态机控制 |
| `omni-finance` | `omni_finance` | `enabled=true`，仅拦 `fin_*` | `sys_mq_message` | `enabled=true`；`FinanceDataPermissionHandler` 拦截 6 张信控与结算参数表，按授权法人过滤（含共享池 `*`） |
| `omni-sales` | `omni_sales` | `enabled=true`，仅拦 `sales_*` | `sys_mq_message` | `enabled=false`；由功能权限、法人边界与销售四重防线控制 |
| `omni-manufacturing` | `omni_manufacturing` | `enabled=true`，仅拦 `manufacturing_*` | `sys_mq_message` | `enabled=false`；由功能权限、工厂/法人与工单状态控制 |
| `omni-project` | `omni_project` | `enabled=true`，仅拦 `prj_*` | `sys_mq_message` | `enabled=true`；结合项目成员表过滤可见项目/任务；跨服务盈利经 HMAC 签名 `ProjectProfitDelegation` 传递 |
| `omni-hr` | `omni_hr` | `enabled=true`，仅拦 `hr_*` | `sys_mq_message` | `enabled=true`；`@HrAnyDataScope` 多权限并集；薪资三表限 `ALL/TENANT`；非 HR 角色收窄为本人及直属下属 |
| `omni-flight` | `omni_flight` | `enabled=true`，仅拦 `flt_*` | `sys_mq_message` | `enabled=false`；航班/机场/机型为航司租户级公共运力底座，由功能权限控制 |
| `omni-pricing` | `omni_pricing` | `enabled=true`，仅拦 `prc_*` | `sys_mq_message` | `enabled=false`；运价/协议/配额/号段由功能权限 + 代理人代码边界控制 |
| `omni-booking` | `omni_booking` | `enabled=true`，仅拦 `bkg_*` | `sys_mq_message` | `enabled=true`；支持内部员工具体组织/负责人范围及代理人门户按 `agent_code` 强制隔离 |

### 4.2 租户、组织树与行级数据权限核心数据模型（ER）

```mermaid
erDiagram
    sys_tenant ||--o{ sys_tenant_provision_receipt : "tracks_init_by"
    sys_tenant ||--o{ sys_org_unit : "owns_org_tree"
    sys_tenant ||--o{ sys_user : "owns_accounts"
    sys_tenant ||--o{ sys_role : "defines_roles"
    sys_tenant ||--o{ sys_permission : "clones_perm_tree"
    sys_user ||--o{ sys_user_role : "assigned"
    sys_role ||--o{ sys_user_role : "granted_to"
    sys_role ||--o{ sys_role_permission : "grants"
    sys_role ||--o{ sys_role_data_scope_unit : "custom_scope_units"
    sys_user ||--o{ sys_user_role_scope : "workflow_org_binding"

    sys_tenant {
        bigint id PK
        varchar tenant_code UK
        varchar provisioning_status "PROVISIONING/ACTIVE/FAILED"
    }
    sys_tenant_provision_receipt {
        bigint id PK
        bigint tenant_id FK
        varchar module_code
        varchar status "SUCCESS/FAILED"
    }
    sys_org_unit {
        bigint id PK
        bigint tenant_id FK
        bigint parent_id
        varchar org_path "hierarchy_prefix"
        tinyint status
    }
    sys_role {
        bigint id PK
        bigint tenant_id FK
        varchar role_code
        varchar data_scope "SELF/DEPT/DEPT_AND_BELOW/CUSTOM/TENANT/ALL"
    }
    sys_role_data_scope_unit {
        bigint role_id FK
        bigint unit_id FK
    }
```

### 4.3 多租户缓存键与非数据库隔离契约

| 介质与场景 | 键名 / 隔离契约 | 失效与回源规则 |
|---|---|---|
| 字典选项缓存 | `dict:type:{tenantId}:{typeCode}` | 字典增删改立即按 `tenantId + typeCode` 失效；前端 `useDictOptions` 同样含租户维 |
| XSS 防护开关与规则 | `xss:enabled:{tenantId}`、`xss:rules:{tenantId}` | `XssConfigServiceImpl` 写操作强制主动删除两键，严禁依赖 TTL 自然过期 |
| JWT 令牌黑名单 | 按 `jti`（全局唯一令牌 ID）存储 | 登出或踢人即时写入，剩余 TTL 对齐令牌过期时间 |
| 在线用户态 | `online:{userId}`（值 `username\|jti`） | 查询与踢人必须回源用户表校验租户归属与组织范围 |
| Transactional Outbox | `sys_mq_message.tenant_id` 显式字段 | `ReliableMessageRelay.send(binding, payload, tenantId)` 强制显式传参；Relay 扫描跨租户，管理查询严格按 `tenantId` 过滤 |

---

## 五、L7 技术架构：拦截链顺序、线程清理与高频坑位守卫

### 5.1 MyBatis-Plus 拦截器硬性注册顺序

在所有启用数据权限的 Servlet 服务中，`MybatisPlusInterceptor` 内部顺序必须满足：

```text
1. TenantLineInnerInterceptor   (先加 tenant_id = ?)
2. DataPermissionInterceptor    (再加 owner_user_id / owner_unit_id / 授权法人条件)
3. OptimisticLockerInnerInterceptor (写操作校验 version)
4. PaginationInnerInterceptor   (最后统计 COUNT 与改写 LIMIT)
```

若 `PaginationInnerInterceptor` 注册在 `DataPermissionInterceptor` 之前，分页 `COUNT(*)` 将丢失行级过滤条件，导致页面显示“共 500 条记录”但当前页只有 3 条数据，甚至泄露租户数据总量。

### 5.2 ThreadLocal 内存泄漏与线程复用污染防护

Servlet 容器（Tomcat/Undertow）与异步线程池会复用工作线程，以下所有上下文持有者均强制采用 `try { set(); proceed(); } finally { clear(); }` 范式：
- `ServiceIdentityContext`（当前可信用户与租户）
- `ServiceDataScopeContext`（当前方法解析的 `InternalDataScopeDTO`）
- `TenantInfoHolder`（`omni-workflow` 租户上下文）

### 5.3 跨租户与子表继承的四大代码红线

1. **禁止向无 owner 列的子表强行拼接 `owner_user_id`**：如 `srm_supplier_contact`、`proc_po_line`、`ast_transfer_item` 等子表必须通过 `EXISTS (SELECT 1 FROM parent ...)` 或主聚合查询继承可见性，严禁为了图省事盲目补列。
2. **禁止 `TenantLine` 拦截 `sys_mq_message`**：后台 `mqRelayHandler` 无浏览器租户上下文，若拦截 `sys_mq_message` 将导致租户 2、3、4 的异步消息永远停留在 `PENDING` 状态。
3. **禁止在异步/定时任务中隐式读取 ThreadLocal 租户**：所有 MQ 载荷与 `UserJobMessage` 必须显式序列化 `tenantId`，消费者与任务执行器须校验 `tenantId > 0` 后再落地。
4. **禁止把客户端传入的 `X-Tenant-Id` 当作可信来源**：任何绕过 Gateway 直接访问下游服务的尝试都会被 `GatewayPreAuthenticationFilter` 的 HMAC 断言校验拦截（返回 401/403）。

---

## 延伸阅读

- [多租户入门与隔离](./tenancy-principles.md)
- [行级数据范围控制](./tenancy-permissions.md)
- [缓存、MQ 与任务租户](./tenancy-background.md)
- [认证授权与控制台四层架构](./auth-console-architecture-and-data.md)
