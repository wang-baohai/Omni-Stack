# CRM 销售管道、六层安全防线与四层架构

在大型企业数字化版图中，CRM（客户关系管理）位于整条「从线索到回款（L2C / O2C）」的最前端。如果销售线索、客户档案与商机金额在售前阶段就缺乏归属边界、权限隔离和阶段审计，后面的销售订单（`omni-sales`）、信用控制（`omni-finance`）和货代分级（`omni-booking`）就会失去可信源头。

本文作为 **ERP 专题（WIKI-14）** 中客户关系域的深度架构篇，按 **L1 概念与边界 → L2 业务流 → L3 设计思路 → L4 业务架构 → L5 应用架构 → L6 数据架构 → L7 技术架构**，完整拆解 `omni-crm`（8104）的设计蓝图与六层纵深安全防线。

---

## 一、L1–L3 概念定位、端到端业务流与设计边界

### 1.1 为什么 CRM 只管“售前到赢单”，不管合同、订单和开票？

Omni-Stack 刻意把 **售前漏斗（CRM）** 与 **履约结算（Sales / Finance）** 解耦：
- **`omni-crm`（8104）负责**：线索捕获与去重 → 跟进活动 → 线索转化 → 客户/联系人 360 档案 → 商机阶段推进 → 赢单/输单归档，以及面向航空货运的代理评级支撑；
- **明确不在 CRM 范围内**：销售订单、发货出库、三单匹配、发票开具、收款核销（分别归属 `omni-sales` 与 `omni-finance`）。

这种边界避免了“CRM 表里长出半个 ERP 订单系统”，也让 CRM 保持轻盈敏捷的销售管道演进节奏。

### 1.2 端到端业务流：线索转化的原子闭环

```mermaid
flowchart LR
    L["1. 线索录入 (crm_lead)<br/>按 tenant_config 去重策略检查"] --> A["2. 销售跟进 (crm_activity)<br/>多态关联 Lead/Customer/Opp"]
    A --> C["3. 线索转化 (crm_lead_conversion)<br/>单事务幂等生成客户+联系人+可选商机"]
    C --> Cust["4. 客户 360 档案<br/>crm_customer + crm_contact"]
    C --> Opp["5. 商机推进 (crm_opportunity)<br/>按 crm_pipeline_stage 阶段流转"]
    Opp --> Hist["6. 不可变阶段历史<br/>crm_opportunity_stage_history"]
    Opp --> Result["7. 赢单 / 输单闭环<br/>（同步至下游客商与销售域）"]
```

---

## 二、L4 业务架构：7 大聚合能力与权限职责分工

| 业务聚合 | 核心业务能力 | 适用岗位与权限控制 |
|---|---|---|
| **线索管理（Lead）** | 线索录入、重复检测（`leadDuplicatePolicy`）、公海/负责人流转、一次幂等转化 | 市场/电销/SDR；行级受 `owner_user_id / owner_unit_id` 约束 |
| **客户与联系人（Customer）** | 客户档案、多联系人、客户 360 聚合视图、货运代理评级协同 | 销售代表/大客户经理；普通 PUT 禁止直改 `owner` |
| **商机与管道（Opportunity & Pipeline）** | 多销售管道配置、阶段概率与预计金额预测、阶段推进与赢/输单审计 | 销售经理/业务总监；管道与阶段配置属租户共享资源 |
| **跟进活动（Activity）** | 电话/拜访/邮件计划、完成与取消，通过 `root_type + root_id` 多态挂载 | 写前强制校验目标根记录存在、同租户且当前用户有权访问 |
| **归属审计（Ownership Audit）** | 负责人移交全量落入不可变表 `crm_owner_change_log` | 防止离职交接或撞单纠纷扯皮 |

---

## 三、L5 应用架构：独立微服务边界与零引擎侵入

```mermaid
flowchart LR
    UI["omni-frontend<br/>views/crm/**"] --> GW["omni-gateway :8102<br/>JWT 验签 + X-Gateway-Assertion"]
    GW -->|"/api/crm/** (不 StripPrefix)"| CRM["omni-crm :8104<br/>管理口 19904 · 执行器 9904"]
    CRM -->|"OpenFeign + X-Internal-Token"| Auth["omni-auth :8100<br/>用户/组织/DataScope/XSS 配置"]
    CRM --> DB[("omni_crm MySQL")]
    CRM --> Redis[("Redis DB 0<br/>共享 Auth XSS 缓存键")]
    CRM --> Outbox["sys_mq_message<br/>(mqRelayHandler 投递)"] --> MQ["RocketMQ"]
    MQ --> Base["omni-base :8101<br/>@OperLog 操作日志汇聚"]
```

- **不引入 `omni-common-workflow`**：严禁把 Flowable 引擎塞进 CRM；CRM 专注售前管道与内部状态流转。
- **不跨库读 `omni_auth`**：只持久化 `userId / unitId` 数值，展示名与组织范围统一通过 OpenFeign 内部受控接口解析。

---

## 四、L6 数据架构：10 张核心业务表 ER 模型与字段规范

```mermaid
erDiagram
    crm_pipeline ||--o{ crm_pipeline_stage : "defines_stages"
    crm_lead ||--o| crm_lead_conversion : "converted_once_into"
    crm_lead_conversion }o--|| crm_customer : "creates_or_links"
    crm_lead_conversion }o--|| crm_contact : "creates_or_links"
    crm_lead_conversion }o--o| crm_opportunity : "optionally_creates"
    crm_customer ||--o{ crm_contact : "has_contacts"
    crm_customer ||--o{ crm_opportunity : "owns_opportunities"
    crm_opportunity ||--o{ crm_opportunity_stage_history : "logs_stage_changes"
    crm_customer ||--o{ crm_owner_change_log : "audits_owner_transfer"

    crm_lead {
        bigint id PK
        bigint tenant_id
        varchar lead_no UK
        bigint owner_user_id
        bigint owner_unit_id
        int version
        tinyint deleted
    }
    crm_customer {
        bigint id PK
        bigint tenant_id
        varchar customer_no UK
        bigint owner_user_id
        bigint owner_unit_id
        int version
    }
    crm_opportunity {
        bigint id PK
        bigint tenant_id
        varchar opportunity_no UK
        bigint customer_id FK
        bigint stage_id FK
        decimal amount "DECIMAL(18,2)"
        varchar currency_code "ISO 4217"
        bigint owner_user_id
        bigint owner_unit_id
        int version
    }
    crm_activity {
        bigint id PK
        bigint tenant_id
        varchar root_type "LEAD/CUSTOMER/OPPORTUNITY"
        bigint root_id
        bigint owner_user_id
    }
```

### 字段与编号硬约束
- **编号生成**：`lead_no / customer_no / opportunity_no` 基于数据库自增/雪花 ID 生成，租户内唯一，严禁 `SELECT MAX(id) + 1`。
- **金额与时间**：金额固定 `DECIMAL(18,2)` / `BigDecimal`，币种使用 ISO 4217 三位码；时间统一 `yyyy-MM-dd HH:mm:ss`。
- **禁止普通 PUT 偷改核心状态**：常规更新接口一律忽略或拒绝直接修改 `owner_user_id`、`status`、`stage_id`，必须走专用的负责人移交、线索转化与阶段推进命令端点。

---

## 五、L7 技术架构：六层纵深安全防线与失败关闭（Fail-Closed）

CRM 是多租户 + 行级数据权限（DataScope）的标准标杆实现，任何一条请求都必须穿过六道不可绕过的安全关口：

```text
1. Gateway RS256 JWT 校验 + 剥离外来头 + 签发 X-Gateway-Assertion
2. omni-common-service: GatewayPreAuthenticationFilter + ServiceIdentityFilter
3. Controller: @PreAuthorize("crm:xxx:action") 功能权限校验
4. Aspect: @ServiceDataScope(permissionCode) 调 Auth 实时解析当前操作的有效范围
5. MyBatis-Plus 拦截链: TenantLine(仅 crm_*) → DataPermission(owner_*) → OptimisticLock → Pagination
6. Service 写防线: CrmRecordAccessGuard 显式核对行级写归属 + 乐观锁 version
```

### 失败关闭铁律（绝不降级放行）
- 缺失合法租户上下文 → 直接 `401`；
- 缺失有效 DataScope → SQL 自动注入 `1 = 0`（`id = -1`，零记录可见）；
- `omni-auth` 不可用 → 直接返回 `503`，**严禁降级为无过滤全表查询**；
- 外部请求严禁裸调用 `selectById / updateById / deleteById`，且 `sys_mq_message` 明确排除在两层权限拦截之外以保障 Outbox 中继正常扫描。

---

## 延伸阅读

- [CRM 销售管道图文使用教程](./usage-crm.md)
- [多租户与数据隔离四层架构](./tenancy-architecture-and-data.md)
- [ERP 全景地图与七服务业财闭环](./erp-architecture-panorama.md)
- [CRM 工程事实文档](../crm.md)
