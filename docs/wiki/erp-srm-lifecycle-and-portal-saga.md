# SRM 供应商全生命周期、门户 Saga 与四层架构

在制造业与现代供应链里，**SRM（供应商关系管理）是整个采供链的地基**。如果一家不合格供应商未经准入审核就能收单，或者供应商自己在门户里注册时篡改了内部采购员的归属权限，后面的采购下单（`omni-procurement`）、收货入库（`omni-inventory`）与付款结算（`omni-finance`）都会埋下严重舞弊风险。

本文作为 **ERP 专题（WIKI-14）** 中供应商治理域的深度架构篇，按 **L1–L7** 完整拆解 `omni-srm`（8105）的生命周期状态机、**门户入驻跨服务 Saga**、评估风险模型与子表数据权限继承哲学。

---

## 一、L1–L3 概念定位、门户入驻 Saga 业务流与设计取舍

### 1.1 SRM 与采购、资产的清晰分工

- **`omni-srm`（8105）负责**：供应商档案与资质/银行账户、邀请入驻、供应商自助门户（`/supplier-portal`）、准入审批对接、绩效评估模板与打分、动态风险评分与黑名单淘汰，以及承接采购询价的报价提交；
- **明确边界**：采购请购/PO/收货归 `omni-procurement`，固定资产台账归 `omni-asset`，审批引擎归 `omni-workflow`。

### 1.2 供应商门户自助入驻跨服务 Saga 业务流

普通注册账号默认只有 `USER` 角色，既不能直接看到内部后台，也不该在未通过邀请核验时冒充正式供应商。`omni-srm` 与 `omni-auth` 通过幂等 Saga 完成安全升权与建档：

```mermaid
sequenceDiagram
    autonumber
    actor Buyer as 内部采购员
    actor Vendor as 外部供应商账号 (USER 角色)
    participant SRM as omni-srm (8105)
    participant Auth as omni-auth (8100)
    participant WF as omni-workflow (8103)

    Buyer->>SRM: 1. 生成供应商邀请函（返回一次性 inviteToken，库内仅存 SHA-256）
    Vendor->>SRM: 2. 携带 inviteToken + 幂等 client requestId + 信用代码提交入驻
    SRM->>SRM: 3. 校验邀请函未过期/未超额（version 原子递增使用量）<br/>校验 active_user_guard 防同一账号并发重复入驻
    SRM->>SRM: 4. 创建 srm_supplier（内部 owner 留空！）+ srm_supplier_enrollment
    SRM->>Auth: 5. Saga 步：内部 API 为该账号授予 SUPPLIER 角色
    SRM->>SRM: 6. 建立 srm_supplier_portal_user 绑定 (tenant_id + user_id 唯一)
    SRM->>WF: 7. 发起 supplier-onboarding 准入审批流
    WF-->>SRM: 8. RocketMQ 回传 workflow.process.completed.v1 (srm_event_inbox 幂等)
    SRM->>SRM: 9. 审批通过 → 供应商转正为 APPROVED，可参与报价与下单
```

> [!CAUTION]
> **门户身份与内部归属绝不混写**：供应商门户账号 ID **只能**写入 `srm_supplier_portal_user`，**严禁**写入 `srm_supplier.owner_user_id / owner_unit_id`！门户新入驻供应商的内部负责人初始为空，待内部采购管理员认领或指派后再赋予内部 owner，从根源杜绝外部供应商越权读写内部组织数据。

---

## 二、L4 业务架构：6 大业务聚合与生命周期状态机

| 业务聚合 | 核心职责 | 关键业务规则 |
|---|---|---|
| **供应商主档（Supplier）** | 准入、分类分级、暂停/恢复、拉黑/恢复、淘汰与负责人转移 | 社会信用代码（`credit_code`）规范化后租户内唯一；最多 1 个有效主要联系人 + 1 个默认银行账户 |
| **绩效评估（Evaluation）** | 评估模板、评分维度、周期性评估单与分项打分 | 评估单 `owner` 继承自供应商且随供应商转派同事务同步，不改写历史评分内容 |
| **动态风险（Risk）** | 风险指标类型、评分标准、阈值配置、指标录入与综合风险评估 | 风险配置表属租户共享资源，通过功能权限控制，不套用内部 owner 过滤 |
| **邀请与门户（Portal）** | 一次性邀请令牌、入驻 Saga 账本、门户账号绑定 | 默认 `USER` 角色仅能发起入驻；访问门户档案与评估必须同时满足 `SUPPLIER` 角色 + 有效 `srm_supplier_portal_user` 绑定 |
| **协同报价（Quotation）** | 接收 `omni-procurement` 询价邀请，由门户提交报价快照与明细 | 报价请求账本永久留痕，金额严格使用十进制字符串传输防精度丢失 |
| **幂等收件箱（Inbox）** | 接收 Workflow 审批完成与采购协同事件 | `srm_event_inbox` 按事件唯一键去重 |

---

## 三、L5 应用架构：跨服务协作拓扑与零 Flowable 原则

```mermaid
flowchart TB
    UI["omni-frontend<br/>内部 SRM 菜单 + /supplier-portal"] --> GW["omni-gateway :8102"]
    GW -->|"/api/srm/**"| SRM["omni-srm :8105<br/>管理口 19905 · 执行器 9905"]
    SRM -->|"OpenFeign + X-Internal-Token"| Auth["omni-auth :8100<br/>SUPPLIER 角色授予 / DataScope"]
    SRM -->|"内部启动 supplier-onboarding"| WF["omni-workflow :8103"]
    PROC["omni-procurement :8106"] <-->|"供应商校验 / 询价报价协同"| SRM
    ASSET["omni-asset :8107"] -->|"查询 APPROVED 供应商候选"| SRM
    SRM --> DB[("omni_srm MySQL")]
    WF -->|"workflow.process.completed.v1"| MQ["RocketMQ"] --> SRM
```

- `omni-srm` 严禁引入 `omni-common-workflow`；审批运行时完全由 `omni-workflow` 托管。
- 与 `omni-procurement`、`omni-asset` 均采用内部受控 HTTP + Outbox/Inbox 异步事件协作，不建跨库外键。

---

## 四、L6 数据架构：18 张核心表 ER 模型与唯一约束守护

```mermaid
erDiagram
    srm_supplier ||--o{ srm_supplier_contact : "contacts"
    srm_supplier ||--o{ srm_supplier_qualification : "qualifications"
    srm_supplier ||--o{ srm_supplier_bank_account : "bank_accounts"
    srm_supplier ||--o{ srm_evaluation : "evaluated_by"
    srm_supplier ||--o{ srm_risk_indicator : "tracks_indicators"
    srm_supplier ||--o{ srm_risk_assessment : "assesses_risk"
    srm_supplier ||--o{ srm_supplier_enrollment : "enrolled_via"
    srm_supplier ||--o{ srm_supplier_portal_user : "bound_portal_user"
    srm_supplier ||--o{ srm_quotation : "submits_quotes"
    srm_evaluation_template ||--o{ srm_evaluation_dimension : "dimensions"
    srm_evaluation_template ||--o{ srm_evaluation : "uses_template"
    srm_evaluation ||--o{ srm_evaluation_item : "scores"
    srm_quotation ||--o{ srm_quotation_line : "quote_lines"

    srm_supplier {
        bigint id PK
        bigint tenant_id
        varchar supplier_no UK
        varchar credit_code UK "normalized_unique_in_tenant"
        varchar status "DRAFT/PENDING/APPROVED/SUSPENDED/BLACKLISTED/ELIMINATED"
        bigint owner_user_id "internal_only_nullable_for_portal"
        bigint owner_unit_id
        int version
    }
    srm_supplier_invite {
        bigint id PK
        bigint tenant_id
        varchar token_sha256 UK "never_store_raw_token"
        int used_count
        int max_uses
        int version "atomic_usage_increment"
    }
    srm_supplier_portal_user {
        bigint id PK
        bigint tenant_id UK
        bigint user_id UK
        bigint supplier_id FK
        tinyint status
    }
```

### 精巧的数据库守卫设计
1. **唯一默认联系人与默认银行卡**：利用 `tenant_id + primary_supplier_guard` 生成列唯一索引，在数据库层保证同一供应商至多 1 个主联系人与 1 个默认账户，不依赖脆弱的内存锁。
2. **邀请令牌零明文存储**：原始 `inviteToken` 仅在创建响应中返回一次，库内只存 `SHA-256` 摘要；核销时通过带 `version` 的条件更新原子递增已使用次数。
3. **单账号活动入驻守卫**：`srm_supplier_enrollment` 同时以 `(tenant_id, request_id)` 幂等、以 `active_user_guard` 防止同一用户并发提交多份未完结入驻单。

---

## 五、L7 技术架构：子表继承 DataScope 与嵌套上下文恢复

### 5.1 为什么子表绝不能盲目追加 `owner_user_id`？

SRM 只有 **两个授权根**：`srm_supplier` 与 `srm_evaluation` 持有 `owner_user_id / owner_unit_id`；而联系人、资质、银行账户、风险指标、报价主表均通过 `EXISTS (SELECT 1 FROM srm_supplier ...)` 继承父表可见范围，评估分项通过 `srm_evaluation` 继承，报价明细通过 `srm_quotation → srm_supplier` 二级继承。

这避免了“供应商移交负责人时要连带刷爆 8 张子表的 owner 字段”的灾难性写放大与数据不一致。

### 5.2 拦截链与上下文嵌套保护

- **拦截链固定顺序**：`TenantLine(仅 srm_*) → DataPermission → OptimisticLock → Pagination`，且 `sys_mq_message` 明确排除。
- **嵌套上下文安全恢复**：当内部逻辑临时切换至门户上下文或特定权限域时，`SrmPermissionScopeExecutor` 与 `SrmPortalScope` 在 `finally` 中严格恢复上一层旧范围，再由最外层过滤器和切面负责最终 `clear()`，确保线程池复用零残留。

---

## 延伸阅读

- [SRM 与供应商门户图文使用教程](./usage-srm.md)
- [采购全链路架构与审批边界](./erp-procurement-p2p-boundaries.md)
- [审批工作流四层架构与数据模型](./workflow-architecture-and-data.md)
- [SRM 工程事实文档](../srm.md)
