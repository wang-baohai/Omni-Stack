# 5. 主数据四层架构与数据模型（业务 / 应用 / 数据 / 技术）

前几篇分别从入门、设计动因、权威边界与事件收敛讲清了主数据治理的“为什么”。本篇站在架构师视角，将 `omni-master`（8108）及 BP-MDM-2026 客商信控一体化体系完整展开为 **业务架构 → 应用架构 → 数据架构 → 技术架构** 四层全景视图。

## 一、业务架构（L4）：能力地图与正交治理边界

Omni-Stack 将主数据业务能力收敛为 **4 个核心治理域 + 1 条不可让渡的财务信控边界**：

```mermaid
flowchart TB
    subgraph CAP["omni-master 四大业务能力域"]
        C1["法人主体域<br/>我方法人 / 本位币 / INT-* 内部客商"]
        C2["标准物料 SKU 域<br/>统一编码 / 受控单位字典 / 换算"]
        C3["统一客商 BP 域<br/>通用主体 / 双角色 / 法人视图 / 6 类子资源 / 集团群组"]
        C4["治理与收敛域<br/>预判重 / 策略引擎 / 字段 Diff 审批 / 来源映射冲突复核"]
    end
    subgraph EXT["跨域协作与明确非归属边界"]
        E1["CRM / SRM<br/>保留各自线索/门户/绩效与行级归属"]
        E2["omni-finance<br/>独占信控资金池与 Append-Only 流水账本"]
        E3["omni-workflow<br/>承接两阶段准入与敏感变更 BPMN 审批"]
    end
    C3 --- E1
    C3 --- E2
    C4 --- E3
```

### 客商正交三态准入矩阵

为防止“审批退回”与“业务停用”或“黑名单拉黑”状态互相覆盖，系统采用**正交三态**独立建模：

| 维度 | 状态枚举 | 业务语义 | 是否阻断交易下单 |
|---|---|---|---|
| `approval_status` | `DRAFT` / `PENDING` / `APPROVED` / `REJECTED` | 准入或变更审批进度 | 非 `APPROVED` 不可激活交易 |
| `business_status` | `ACTIVE` / `SUSPENDED` / `INACTIVE` | 日常经营启停姿态 | 非 `ACTIVE` 拦截新单 |
| `blacklisted` | `0`（正常）/ `1`（拉黑） | 独立风控黑名单标记 | 为 `1` 时强拦截所有新销售/采购单 |
| 法人视图 `cooperation_status` | `ACTIVE` / `SUSPENDED` / `TERMINATED` | 针对单一我方法人的合作姿态 | 仅在对应法人下拦截，不影响其他法人 |

## 二、应用架构（L5）：枢纽辐射与同步/异步拓扑

- **同步通道（守交易防线）**：`omni-sales` 确认报价、`omni-procurement` 下达采购订单前，经内部 OpenFeign 实时调用 `omni-master` 校验客商角色、法人绑定与黑名单状态；`omni-sales` 同步调用 `omni-finance` 按 `sourceActionId` 幂等冻结信控额度。
- **异步通道（主数据收敛）**：`omni-crm`（`crm-domain-event`）、`omni-srm`（`srm-domain-event`）、`omni-procurement` 通过各自库 `sys_mq_message` Transactional Outbox 投递变更，`omni-master` 经 `md_sync_inbox` 唯一键去重收敛；主档变更再经 `master-domain-event` 反向广播给下游缓存与只读标记。
- **前端复用架构**：`omni-frontend` 将 `PartnerCreateWizard`、`PartnerOverviewDrawer`、`PartnerFieldDiffViewer` 抽离为跨模块复用组件，CRM 客户页、SRM 供应商页与主数据中心共享同一套客商 360 体验。
- **可裁剪自治边界**：当项目按轻量预设（如仅 `crm` 预设）部署不含 `omni-master` 时，`omni-crm` 的主数据客户端采用可选注入并自动降级自治，绝不破坏轻量预设启动。

## 三、数据架构（L6）：SAP BP 三层 ER 与唯一性生成列守卫

```mermaid
erDiagram
    md_legal_entity ||--o| md_partner : "syncs INT-* internal"
    md_partner ||--o{ md_partner_role : "has roles (CUSTOMER/SUPPLIER)"
    md_partner ||--o{ md_partner_legal_entity : "company code view"
    md_legal_entity ||--o{ md_partner_legal_entity : "scopes"
    md_partner ||--o{ md_partner_address : "addresses"
    md_partner ||--o{ md_partner_tax_profile : "tax profiles"
    md_partner ||--o{ md_partner_bank_account : "bank accounts"
    md_partner ||--o{ md_partner_qualification : "qualifications"
    md_partner ||--o{ md_partner_ext_code : "external codes"
    md_partner_group ||--o{ md_partner_group_member : "contains"
    md_partner ||--o{ md_partner_group_member : "joins"
    md_partner ||--o{ md_source_mapping : "maps CRM/SRM IDs"
    md_partner ||--o{ md_partner_change_request : "approval diff"
```

### 核心表归属与数据不变量

| 表名 | 所属服务 | 关键唯一守卫与数据不变量 |
|---|---|---|
| `md_partner` | `omni-master` | `active_credit_code_guard` 存储生成列（仅 `deleted=0` 且境内主体的规范化大写去空信用代码参与唯一约束，软删不占唯一键）；`active_internal_entity_guard` 守卫内部客商唯一性 |
| `md_partner_role` | `omni-master` | `(tenant_id, partner_id, role_code)` 唯一；跨域只能增改己方角色，不得删他域角色 |
| `md_partner_legal_entity` | `omni-master` | `active_ple_guard = partner_id:legal_entity_id:role_code` 唯一；携带 `owner_user_id` / `owner_unit_id` 与 `version` 乐观锁 |
| `md_partner_address` / `tax_profile` / `ext_code` | `omni-master` | 生成列守卫同用途最多一条默认地址、最多一条默认税务档案、外码按 `ext_system:legal_entity_id:ext_code` 租户唯一 |
| `md_source_mapping` / `md_sync_inbox` | `omni-master` | `(tenant_id, source_domain, source_type, source_id)` 唯一映射；`event_id` 唯一索引确保 MQ 消费绝对幂等 |
| `fin_credit_pool` / `fin_credit_ledger` | `omni-finance` | **信控资金池归属财务而非主数据**，使下单冻结、开票 FIFO 占用、红冲、核销释放与应收账单落在同一 MySQL ACID 本地事务，且 `fin_credit_ledger` 严格 Append-Only 不可改写 |

## 四、技术架构（L7）：安全隔离、脱敏、并发锁与治理防线

1. **多租户与行级法人隔离**：`omni-master` 启用 MyBatis-Plus `TenantLine` 拦截全部 `md_*` 表（排除 `sys_mq_message`）；对法人核算视图 `md_partner_legal_entity` 与变更单 `md_partner_change_request` 叠加 `MasterDataPermissionHandler` 按授权法人与行级范围过滤，而公共头表 `md_partner` / `md_sku` 保持租户内共享可读。
2. **PII 敏感信息脱敏守卫**：`MasterPiiMasker` 统一拦截联系人手机号与 `md_partner_bank_account.account_no`，仅持有 `master:pii:view` 权限的账号可申请查看明文并留存审计轨迹，普通查询默认脱敏。
3. **零 Flowable 侵入审批协调**：`omni-master` 不引入 Flowable 引擎依赖，而是通过内部 OpenFeign 启动 `omni-workflow` 中的 `partner_onboarding_two_stage` 与 `partner_change_approval` 流程，消费 `workflow.process.completed.v1` 事件后原子应用字段级 Diff。
4. **并发与防漂移**：客商与法人视图更新采用 `version` 乐观锁防并发覆盖；来源映射与事件收件箱均依赖数据库唯一索引抗重试抖动；全量字段与跨服务契约由 `omni-cli` 质量门禁持续巡检防漂移。

## 延伸阅读

- 查看权威架构决策原文（中文规范）：[跨域客商与信控架构决策](../design/partner-mdm-architecture.md) · [主数据治理规范](../design/mdm-governance.md)
- 查看主数据工程事实查表：[主数据（omni-master）](../master.md)
- 回到界面实操：[主数据与参照数据治理教程](usage-master.md)
