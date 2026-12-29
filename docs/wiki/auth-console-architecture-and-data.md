# 3. 统一认证与控制台四层架构与数据模型

在读完认证入门与 OAuth2 设计思路后，本篇从全局架构视角统一梳理 **认证中心（`omni-auth`）+ 网关鉴权层（`omni-gateway`）+ 控制台底座（`omni-base`）+ 云控制台前端（`omni-frontend`）** 的业务、应用、数据与技术四层完整架构，为后续源码拆解与排障提供一张总地图。

## 一、业务架构（L4）：身份、权限与控制台三大能力域

```mermaid
flowchart TB
    subgraph ID["身份认证域 (omni-auth :8100)"]
        I1["密码 + 一次性验证码登录"]
        I2["企业 SSO (OAuth2 授权码 + PKCE)"]
        I3["设备码授权 / GitHub & Gitee 社交登录"]
        I4["公开自助注册 / 供应商与货运代理门户鉴权"]
    end
    subgraph RBAC["权限与治理域 (omni-base :8101)"]
        R1["用户 / 组织部门 / 岗位归属"]
        R2["角色 / 菜单树 / 细粒度功能权限"]
        R3["字典编码 / 系统配置 / XSS 防护策略"]
    end
    subgraph CON["云控制台体验域 (omni-frontend :3000)"]
        C1["4 视角工作台（概览/目录/审批/任务）"]
        C2["动态路由守卫 + v-permission 按钮显隐"]
        C3["独立外部供应商/代理人门户隔离"]
    end
    ID --> RBAC --> CON
```

## 二、应用架构（L5）：零信任边界与网关断言传递

1. **统一入口零信任校验**：所有外部浏览器与第三方请求均须经过 `omni-gateway`（8102，WebFlux 响应式架构，依赖 `omni-common-redis-reactive`，严禁混用阻塞式 Redis 客户端）。
2. **网关验签与签名断言注入**：网关通过 `omni-auth` 暴露的 JWKS 公钥本地校验 RS256 JWT 签名，同时异步核查 Redis 令牌黑名单 `token:blacklist:{jti}`；校验通过后清除客户端伪造的任意 `X-User-*`/`X-Tenant-*` 请求头，重新写入经过共享密钥签名的可信身份断言头转发至下游微服务。
3. **内部路径硬阻断**：网关通过 `no://op + 404` 拦截所有外部对 `/api/internal/**` 的直接探测；服务间内部调用须携带 `X-Internal-Token` 且仅在容器内网可达。
4. **认证审计与操作日志解耦**：`omni-auth` 严禁引入 `omni-common-operlog` 与 `@OperLog`，全部登录、登出、锁定、授权行为统一落库至安全审计表 `sys_audit_log`，后台“登录日志”页只是其只读投影视图。

## 三、数据架构（L6）：核心身份权限 ER 与 Redis 状态结构

```mermaid
erDiagram
    sys_tenant ||--o{ sys_user : "isolates"
    sys_tenant ||--o{ sys_role : "defines"
    sys_tenant ||--o{ sys_org_unit : "organizes"
    sys_user ||--o{ sys_user_role : "assigned"
    sys_role ||--o{ sys_user_role : "grants"
    sys_role ||--o{ sys_role_permission : "binds"
    sys_permission ||--o{ sys_role_permission : "defines menu/api"
    sys_user ||--o{ sys_user_role_scope : "scoped approver"
    sys_role ||--o{ sys_user_role_scope : "role"
    sys_org_unit ||--o{ sys_user_role_scope : "unit scope"
    oauth2_registered_client ||--o{ oauth2_authorization : "issues code/token"
    sys_user ||--o{ sys_audit_log : "security events"
```

### 核心数据表与 Redis 键契约

| 存储载体 | 表名 / Redis 键 | 所属服务 | 核心职责与约束 |
|---|---|---|---|
| MySQL `omni_auth` | `sys_user` / `sys_role` / `sys_permission` | `omni-auth` | 用户主体（租户内用户名唯一）、角色与菜单/API 权限编码（`resource:action`） |
| MySQL `omni_auth` | `sys_user_role` / `sys_role_permission` | `omni-auth` | 多对多授权映射，登录签发 JWT 时聚合写入 `roles` 与 `scope` 声明 |
| MySQL `omni_auth` | `sys_user_role_scope` | `omni-auth` | 绑定 `(tenant_id, user_id, role_id, unit_id, scope_mode)`，供工作流引擎解析组织范围审批候选人 |
| MySQL `omni_auth` | `oauth2_registered_client` / `oauth2_authorization` / `oauth2_authorization_consent` | `omni-auth` | Spring Authorization Server JDBC 持久化存储，承载 PKCE 授权码与同意记录 |
| MySQL `omni_auth` | `sys_audit_log` | `omni-auth` | 不可篡改安全审计事件（登录成功/失败、锁定、退出、授权），支撑登录记录只读投影 |
| Redis | `captcha:{uuid}` | `omni-auth` | 一次性图形验证码（默认 TTL 300s），校验时采用原子 `GETDEL` 杜绝重放 |
| Redis | `token:blacklist:{jti}` | `omni-auth` / `omni-gateway` | 主动退出或吊销后的令牌黑名单，TTL 对齐令牌剩余有效期 |
| Redis | `xss:enabled:{tenantId}` / `xss:rules:{tenantId}` | `omni-base` | 租户级 XSS 开关与规则缓存，写操作主动失效防多节点漂移 |

## 四、技术架构（L7）：安全链、防伪造与排障自检

1. **双认证链隔离**：普通 REST 接口走无状态 Bearer JWT 资源服务器链；OAuth2 授权端点（`/oauth2/authorize`）与 `/api/auth/session-login` 走独立有状态 `HttpSession` 链（认证成功强制轮换 Session ID 防会话固定），两者互不替代。
2. **下游防直连伪造**：全部业务服务通过 `omni-common-service` 自动注册 `GatewayPreAuthenticationFilter`，强制验证网关签名断言头；缺失或验签失败直接拒绝信任（`WARN` 日志 + 401/403），即使容器内网误暴露业务端口也无法伪造 `X-User-Id`。
3. **Consent 跨站校验**：`SasConsentOriginFilter` 对带 `Origin` 头的 `/oauth2/authorize` 授权确认 POST 请求校验协议/主机/端口一致性，不匹配直接返回 `403`。
4. **高频排障三步定位**：
   - **401 未认证**：先查 JWT 是否过期或已进 `token:blacklist:{jti}`，再核对网关与业务服务的断言签名密钥是否一致；
   - **403 无权限**：解码 JWT 的 `scope` 与 `roles` 核对目标 Controller `@PreAuthorize` 权限码（注意角色变更后须重新登录换发新 JWT）；
   - **OAuth2 回调失败**：核对 `oauth2_registered_client` 的 `redirect_uri` 与 PKCE `verifier`/`state` 是否被提前消费。

## 延伸阅读

- 查看认证源码拆解：[4. 框架源码与协议校验](authentication-framework.md) · [5. 密码与验证码登录](authentication-password.md) · [6. 企业 SSO 与 PKCE](authentication-oauth2.md)
- 查看云控制台治理：[云控制台 RBAC 与平台基础治理](console-rbac-and-governance.md) · [工作台 4 视角 IA 演进](workspace-ia-evolution.md)
- 查看认证工程事实：[核心认证与权限流程](../core-flows.md)
