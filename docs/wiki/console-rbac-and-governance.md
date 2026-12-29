# 1. 云控制台 RBAC 与平台基础治理（omni-base）

登录认证只回答了“你是谁”，而登录之后**左侧能看到哪些菜单、页面里能点哪些按钮、部门组织如何划分、全局字典与安全策略怎么下发、恶意脚本如何拦截**，全部由平台底座控制台服务 `omni-base`（8101）协同前端云控制台统一治理。

## 一、零基础概念：RBAC、组织树与三层防线

| 核心概念 | 大白话解释 | 为什么必须这样设计 |
|---|---|---|
| **RBAC（基于角色的访问控制）** | 不直接把几百个权限逐个贴给员工，而是先打包成“角色”（如采购经理、航控员），再把角色授给员工 | 员工转岗或离职只需换角色，绝不会留下僵尸权限 |
| **菜单权限 vs 按钮/接口权限** | 菜单权限控制左侧能打开哪个页面；按钮权限（如 `pricing:agreement:approve`）控制页面按钮显示与后端接口放行 | 隐藏按钮只是体验优化，真正的安全红线在服务端 `@PreAuthorize` |
| **系统配置与字典缓存** | 全站下拉选项与业务开关统一维护，并缓存在 Redis 供所有微服务秒级读取 | 避免每个服务硬编码常量，改一次字典全网立即生效 |
| **三层 XSS 防御** | 从响应头、请求参数过滤器到 JSON 反序列化清洗三层夹击恶意 `<script>` 注入 | 防止恶意输入在其他同事打开列表时执行窃取凭证脚本 |

## 二、端到端授权与安全请求业务流

```mermaid
sequenceDiagram
    participant U as 浏览器 (omni-frontend)
    participant GW as 网关 (omni-gateway :8102)
    participant AUTH as 认证中心 (omni-auth :8100)
    participant BASE as 控制台底座 (omni-base :8101)
    participant BIZ as 业务微服务 (8103~8117)

    U->>AUTH: 1. 登录获取 RS256 JWT（内含 roles 与 scope 权限码）
    U->>BASE: 2. 拉取动态菜单树与字典枚举（按角色与租户裁剪）
    U->>U: 3. 前端动态注册路由，v-permission 按权限码显隐按钮
    U->>GW: 4. 发起写操作请求（携带 Bearer JWT）
    GW->>GW: 5. 校验 JWT 签名/黑名单，注入签名断言头与安全响应头
    GW->>BIZ: 6. 转发至目标业务服务
    BIZ->>BIZ: 7. XssFilter + Jackson 清洗 → @PreAuthorize 鉴权 → @OperLog 留痕
```

## 三、核心设计思路与工程红线

### 3.1 前端 `v-permission` 为何用 `display:none` 而非 `removeChild`？
在 Vue 3 响应式渲染树中，如果自定义指令直接用 DOM `removeChild` 删掉无权按钮，当组件响应式重渲染或切换状态时，Vue 的虚拟 DOM Diff 可能找不到原挂载锚点而抛出运行时错误或错位渲染。Omni-Stack 明确规定 `v-permission` 统一使用 `display:none` 隐藏元素，同时强制要求**所有写接口在后端 Controller 声明 `@PreAuthorize("hasAuthority('resource:action')")`**，前后端双保险。

### 3.2 新用户默认 `USER` 角色容错原则
无论是管理员后台新建用户、公开自助注册（`POST /api/auth/register`）还是 GitHub/Gitee 社交登录自动建号（带 `gh_` / `ge_` 前缀防重名），所有建号路径都必须调用 `assignDefaultRole()` 赋予基础 `USER` 角色；且角色分配异常只记录告警日志、不阻断用户创建主流程，避免因角色配置短暂波动导致全站无法注册。

### 3.3 三层 XSS 防御与缓存一致性
1. **Gateway 响应头层**：`SecurityHeadersFilter` 为全部响应注入 `X-Content-Type-Options: nosniff`、`X-Frame-Options: DENY` 与 `Referrer-Policy`；
2. **Servlet 过滤层 + Jackson 反序列化层**：`omni-common` 自动装配 XSS Filter 与 JSON 字符串清洗反序列化器，任何新接入的微服务只需实现 `XssConfigProvider` SPI 即可零代码继承三层防护；
3. **写即失效一致性**：控制台在 `XssConfigServiceImpl` 切换总开关或增删 XSS 规则时，**必须主动清除 Redis 键 `xss:enabled:{tenantId}` 与 `xss:rules:{tenantId}`**，严禁依赖 TTL 自然过期造成多节点策略不一致。

## 四、与工作台 4 视角信息架构的协同

`omni-base` 负责底层用户、角色、菜单、组织、字典与安全策略的“权威存储与鉴权供给”；前端云控制台则在此之上构建了 **概览 / 应用目录 / 待办审批 / 个人任务** 4 视角工作台（详见本专题后续 3 篇工作台 IA 剖析），实现“平台治理集中化、业务操作去中心化”。

## 继续阅读

- 下一篇：[2. 工作台 4 视角 IA 演进](workspace-ia-evolution.md) · [3. 统一抽屉与首屏零阻塞](workspace-navigation-and-perf.md) · [4. 4 卡治理与零 PII 遥测](workspace-signal-governance-telemetry.md)
- 查看统一认证与控制台四层全景与数据模型：[3. 统一认证与控制台四层架构与数据模型](auth-console-architecture-and-data.md)
