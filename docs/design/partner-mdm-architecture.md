# 企业级客商主数据与业财信控一体化架构（BP-MDM-2026）

> **文档状态**：权威架构真相文档（Architecture Truth），对应 `BP-MDM-2026` 客商主数据与业财信控基线。
> **适用范围**：`omni-master`、`omni-crm`、`omni-srm`、`omni-sales`、`omni-procurement`、`omni-finance`、`omni-workflow`、`omni-auth`、`omni-frontend` 与 `scaffold/catalog/modules.yaml`。
> **文档定位**：本文件保留 BP-MDM-2026 的架构决策、目标边界与演进依据；现行表结构、枚举与接口以迁移和代码为准，面向使用者的教程归 `docs/wiki/**`，现行工程事实归 `docs/<module>.md`。D7 冻结条款已废止，不再限制 Wiki 的修订与截图补拍。
> **变更纪律**：字段、表归属、事件名或状态语义变更时，同步修订本文件、`docs/plans/partner-mdm-upgrade/` 的相关记录与对应工程事实；不得将历史设计快照当作现行实现证明。

---

## 1. 架构总纲：Hub-and-Spoke + SAP BP 三层视图

### 1.1 三条不可让渡的底座铁律

| 铁律 | 含义 | 在本重构中的体现 |
| --- | --- | --- |
| **微服务独立 Schema 隔离** | 每个服务只写自己的库表，跨服务只走内部 Feign 与 MQ 事件 | `omni-master` 拥有 `md_*`；`omni-crm` 保留 `crm_customer`；`omni-srm` 保留 `srm_supplier`；`omni-finance` 独占 `fin_credit_*` |
| **`@ServiceDataScope` 行级权限与可裁剪预设** | 行级数据权限按聚合根声明映射，轻量预设不得被强耦合模块破坏 | 新表按服务登记对应的 `DataScopeTablePolicy`（Master 为 `MasterDataPermissionHandler`，Finance 为 `FinanceDataPermissionHandler`）；`omni-crm` 对 `omni-master` 的调用一律走可选客户端（未启用 `master` 时降级自治） |
| **同步守防线 + 异步 Outbox 收敛 + Append-Only 账本** | 交易关键校验同步拦截，主数据收敛异步幂等，资金流水不可变 | 下单/采购确认前同步校验主数据准入；`md_sync_inbox` 幂等消费；`fin_credit_ledger` 只追加不改写 |

### 1.2 四层目标架构

```mermaid
flowchart TB
    subgraph L3["Layer 3 · 业务域自治与前端工作台"]
        CRM["omni-crm\n线索/商机/跟进/客户行级权限"]
        SRM["omni-srm\n门户Saga/绩效/风险/报价"]
        UI["omni-frontend\nPartnerOverviewDrawer / CreateWizard 统一复用"]
    end

    subgraph L12["Layer 1 & 2 · 客商主数据中枢 omni-master"]
        GEN["通用主体层 md_partner\n境内外/信用代码/正交三态/内部客商"]
        SUB["公共底座子资源\n地址/开票/银行/资质/外码/集团群组"]
        LE["法人核算视图 md_partner_legal_entity\n客商 × 我方法人 × 角色/核算码"]
        GOV["治理引擎\nmd_partner_policy / 变更草稿 / 字段Diff / 工商核验SPI"]
    end

    subgraph WF["统一审批运行时 omni-workflow"]
        BPMN["Flowable BPMN\n两阶段准入审 / 敏感变更审 / 临时额度审"]
    end

    subgraph L4["Layer 4 · 业财执行与信控不可变账本"]
        SAL["omni-sales\n报价/下单（准入+黑名单+逾期+信控冻结）"]
        PROC["omni-procurement\n询价/采购订单（法人绑定+黑名单）"]
        FIN["omni-finance\n三层账期/自定义汇率/信控池/FIFO分摊/AR核销/巡检"]
    end

    CRM -- "Outbox → RocketMQ crm-domain-event" --> GEN
    SRM -- "Outbox → RocketMQ srm-domain-event" --> GEN
    GEN -- "Outbox → master-domain-event" --> SAL
    GEN -- "Outbox → master-domain-event" --> FIN
    GEN --- SUB
    GEN --- LE
    GOV -- "内部 Feign 幂等启动" --> BPMN
    BPMN -- "workflow.process.completed.v1" --> GOV
    BPMN -- "workflow.process.completed.v1" --> FIN
    SAL -- "同步守防线：准入 + 黑名单 + 信控" --> LE
    SAL -- "内部 Feign 冻结/解冻（sourceActionId 幂等）" --> FIN
    PROC -- "同步守防线：准入 + 黑名单" --> LE
    UI --> L12
    UI --> L3
    UI --> L4
```

### 1.3 关键架构决策：信控资金池归属 `omni-finance`

`fin_ar_invoice`、`fin_ar_balance`、`fin_credit_note`、`fin_receipt_allocation`、`fin_exchange_rate`、`WorkflowStartClient` 与 `omni-common-job` 全部位于 `omni-finance`。将 `fin_credit_pool` / `fin_credit_ledger` / `fin_credit_invoice_alloc` 落在 `omni-finance`，使**下单冻结、开票 FIFO 占用、红冲精准冲正、收款核销释放、取消回滚**与应收账单处于**同一个本地 MySQL ACID 事务**，彻底消除跨库分布式事务。

`omni-sales` 不持有任何信控余额，只通过内部 Feign 以 `sourceActionId` 幂等调用冻结/解冻；`omni-master` 不持有资金，只持有客商主体与准入属性。

---

## 2. SAP BP 三层视图边界

### 2.1 第一层：通用法律主体层（General Data）

**权威表**：`md_partner`（+ 扩展列）、`md_partner_role`。

职责：一个**法律主体**在平台内唯一存在的身份。它是跨 CRM/SRM/财务的唯一收敛点。

| 字段组 | 字段（示意，最终以迁移为准） | 说明 |
| --- | --- | --- |
| 身份 | `partner_code`、`partner_name`、`short_name`、`normalized_name`、`mnemonic_code` | `normalized_name` 仅作辅助匹配，**不得**作为唯一判重依据 |
| 地域 | `domicile_type`（`DOMESTIC` / `OVERSEAS`） | 仅境内主体参与统一社会信用代码唯一约束 |
| 税籍 | `credit_code`（统一社会信用代码） | 境内建档判重**第一优先级**；大写去空后写入生成列守卫 |
| 类型 | `partner_type`（`COMPANY` / `PERSON` / `GOV` 等） | 与角色正交，不承载业务准入 |
| 治理三态 | `approval_status`、`business_status`、`blacklisted` | 见第 5 章正交三态 |
| 内部客商 | `is_internal`、`linked_legal_entity_id` | 我方法人自动同步为“内部客商”，`is_internal=1` 时禁止外部渠道建档与工商核验；`partner_category=INTERNAL` 同样标识内部客商分类 |
| 通用审计 | `tenant_id`、`status`、`version`、`deleted`、`create_time`、`update_time`、`create_by`、`update_by` | 全表强制 |

唯一性守卫：

```sql
-- 境内主体信用代码唯一（最终版见 master/0008-md-partner-hardening.yaml；软删行守卫为 NULL，不参与唯一约束）
active_credit_code_guard VARCHAR(64)
  GENERATED ALWAYS AS (
    CASE WHEN deleted = 0
          AND domicile_type = 'DOMESTIC'
          AND credit_code IS NOT NULL
          AND credit_code <> ''
         THEN UPPER(REPLACE(REPLACE(REPLACE(REPLACE(TRIM(credit_code), ' ', ''), '\t', ''), '\r', ''), '\n', '')) END
  ) STORED
UNIQUE KEY uk_md_partner_domestic_credit (tenant_id, active_credit_code_guard)
```

`0008` 同时回填大写且去除全部空白（含制表符和换行）的 `credit_code`，并把停用主体的 `business_status` 回填为 `INACTIVE`。内部客商唯一键改为基于 `active_internal_entity_guard`（仅未删除行保留 `linked_legal_entity_id`），软删后可重新关联同一法人。

**角色层 `md_partner_role`**：`(tenant_id, partner_id, role_code)` 唯一，`role_code ∈ {CUSTOMER, SUPPLIER}`。一个法律主体可同时是客户与供应商；角色启停与主体状态、黑名单**正交**。

### 2.2 第二层：BP 角色层（BP Role）

| 角色码 | 语义 | 下游准入含义 |
| --- | --- | --- |
| `CUSTOMER` | 可被销售（报价/下单/开票） | `omni-sales` 确认报价前必须校验角色存在且 `md_partner_role.status = 1` |
| `SUPPLIER` | 可被采购（询价/采购订单/收货） | `omni-procurement` 下单前必须校验角色存在且启用 |

角色层的硬约束：

1. 角色是**能力声明**，不表达“当前是否可交易”；可交易性由 `business_status` + `blacklisted` + 法人绑定 + 信控共同裁决（第 5.3 节准入矩阵）。
2. 角色由来源事件驱动建立（CRM → `CUSTOMER`，SRM → `SUPPLIER`），也可由主数据治理台人工授予；跨域不得互相删除对方角色。
3. 下游业务表（`crm_customer` / `srm_supplier` / `sal_order` / `proc_purchase_order`）**只引用 `partner_id`**，不得复制税籍作为权威来源。

### 2.3 第三层：我方法人核算视图（Company Code View）

**权威表**：`md_partner_legal_entity`。

语义：同一法律主体在**我方法人**下的核算与合作姿态。这是 SAP `Company Code View` 在 Omni-Stack 的落地形态，也是“多法人经营”的唯一权威载体。

| 字段组 | 字段（示意） | 说明 |
| --- | --- | --- |
| 关系键 | `tenant_id`、`partner_id`、`legal_entity_id`、`legal_entity_code`、`role_code` | 未删除行按 `active_ple_guard = partner_id:legal_entity_id:role_code` 唯一（`0008` 生成列守卫）；一个客商在一个法人下同一角色只有一条有效核算视图 |
| 合作状态 | `cooperation_status`（`ACTIVE` 合作 / `SUSPENDED` 暂停 / `TERMINATED` 终止） | 法人×角色维度的合作姿态，独立于主体三态；不是买单/协议模式字段 |
| 核算与结算 | `settlement_mode`（`PREPAID` / `CREDIT`）、`payment_term_code`、`default_currency`、`key_account_code`、`finance_account_code` | 决定预付或账期、默认付款条件与核算引用；`default_currency` 为三位币种代码，金额仍以十进制字符串传输 |
| 信控与归属 | `credit_pool_mode`（`ENTITY_SINGLE` / `ENTITY_SHARED` / `GROUP_SHARED`）、`owner_user_id`、`owner_unit_id` | 决定单法人/法人群共享/集团共享资金池路由，并承载行级数据权限归属 |
| 审计 | `version`、`deleted`、`create_time`、`update_time`、`create_by`、`update_by` | 并发更新以 `version` 乐观锁；`0008` 增加法人编码与归属索引 |

**法人变更自动同步**：`LegalEntityServiceImpl` 创建或更新我方法人后调用 `syncInternalPartnerForLegalEntity`，在同一服务事务内维护 `md_partner` 的内部客商（`is_internal = 1`、`linked_legal_entity_id` 指向该法人，状态随法人启停为 `ACTIVE` / `INACTIVE`），并通过 `publishInternalPartnerSynced` 发事件。`md_partner_legal_entity` 是客商×我方法人×角色的核算绑定，由 `PartnerLegalEntityServiceImpl` 按需建立或变更合作状态，不是“法人一变即自动为所有客商生成”的投影表。

### 2.4 公共子资源底座（OFBiz Party 吸收）

| 表 | 语义 | 关键约束 |
| --- | --- | --- |
| `md_partner_address` | 地址用途 `address_type`：`REGISTERED` 注册 / `BILLING` 开票 / `SHIPPING` 收货 / `MAILING` 寄票 | 默认标记列为 `default_flag`；`default_type_guard` 生成列配合唯一键，同客商同用途最多一条未删除的默认地址 |
| `md_partner_tax_profile` | 开票抬头/税号/开户行/开票备注 | `default_flag` + `deleted = 0` 的 `default_tax_guard` 唯一约束（`0008`），每个伙伴最多一个默认税务档案 |
| `md_partner_bank_account` | 收付款账户，`account_usage`（`RECEIPT` / `PAYMENT` / `BOTH`）、`currency_code` | `account_no` 经 `MasterPiiMasker` 脱敏展示，不将银行账号作为普通明文返回 |
| `md_partner_qualification` | 资质证照与有效期 | 过期驱动风险提示，不自动拉黑 |
| `md_partner_ext_code` | 多外码 `ext_system`：`SAP` / `ORACLE_EBS` / `TAX_CTRL` / `CRM_LEGACY` / `FINANCE` | 未删除行按 `active_ext_guard = ext_system:legal_entity_id:ext_code` 在租户内唯一（`0008`），`legal_entity_id` 默认 0 表示不限定法人；替代散落硬编码映射 |
| `md_partner_group` + `md_partner_group_member` | 集团/关联共享群组；组类型 `CORPORATE_GROUP` / `CREDIT_SHARING` / `AFFILIATED` | `0008` 以未删除生成列守卫群组编码和组内成员唯一；为集团共享信控路由提供成员关系，拉黑扩散目标不等同于已自动扩散 |

子资源一律 `partner_id` 外键、`tenant_id` 同构、软删；**不承载**业务单据状态。

### 2.5 领域自治扩展层边界

保留 `crm_customer` 与 `srm_supplier` 作为**领域自治扩展层**，不物理合表（D8 第 1 条）：

| 关注点 | 权威归属 | 领域表职责 |
| --- | --- | --- |
| 法律主体身份、税籍、角色 | `omni-master` | 只保存 `partner_id` 引用 + 必要快照 |
| 销售行级归属、商机/跟进 | `omni-crm` | `crm_customer` 自有 `owner_user_id` / `owner_unit_id` / 生命周期 |
| 供应商门户、绩效、风险、报价 | `omni-srm` | `srm_supplier` 自有门户关联、评估与风险评分 |
| 黑名单“是否阻断交易” | `omni-master` 为权威 | CRM/SRM 侧仅保留**正交黑名单标记列**用于本地只读筛选，写入必须回到 master |

禁止事项：

1. 下游服务不得直接写 `md_partner*` 任何表；
2. `crm_customer` / `srm_supplier` 的税号不得作为跨域判重权威（仅用于本地提示与事件载荷）；
3. 前端不得各自实现客商抽屉，统一复用 `components/partner/PartnerOverviewDrawer.vue`。

---

## 3. 表归属矩阵

| 层 | 服务 | 权威表 | 唯一写入方 | 迁移目录 |
| --- | --- | --- | --- | --- |
| 通用主体 | `omni-master` | `md_partner`、`md_partner_role`、`md_legal_entity` | `omni-master` | `database/changelog/master/` |
| 公共子资源 | `omni-master` | `md_partner_address`、`md_partner_tax_profile`、`md_partner_bank_account`、`md_partner_qualification`、`md_partner_ext_code`、`md_partner_group`、`md_partner_group_member` | `omni-master` | `database/changelog/master/` |
| 法人视图 | `omni-master` | `md_partner_legal_entity` | `omni-master` | `database/changelog/master/` |
| 治理与同步 | `omni-master` | `md_partner_policy`、`md_partner_change_request`、`md_partner_change_log`、`md_match_review`、`md_source_mapping`、`md_sync_inbox` | `omni-master` | `database/changelog/master/` |
| CRM 自治 | `omni-crm` | `crm_lead`、`crm_customer`、`crm_contact`、`crm_opportunity`、`crm_activity`、`crm_pipeline*` | `omni-crm` | `database/changelog/crm/` |
| SRM 自治 | `omni-srm` | `srm_supplier`、`srm_supplier_portal_user`、`srm_enrollment`、`srm_supplier_evaluation*`、`srm_supplier_risk*`、`srm_quote*` | `omni-srm` | `database/changelog/srm/` |
| 销售执行 | `omni-sales` | `sal_quote`、`sal_quote_line`、`sal_order`、`sal_order_line`、`sal_fulfillment` | `omni-sales` | `database/changelog/sales/` |
| 采购执行 | `omni-procurement` | `proc_material`、`proc_requisition*`、`proc_rfq*`、`proc_purchase_order*`、`proc_goods_receipt*` | `omni-procurement` | `database/changelog/procurement/` |
| 财务与信控 | `omni-finance` | `fin_ar_invoice`、`fin_ar_invoice_line`、`fin_ar_balance`、`fin_credit_note`、`fin_receipt`、`fin_receipt_allocation`、`fin_payment*`、`fin_exchange_rate`、`fin_credit_pool`、`fin_credit_ledger`、`fin_credit_invoice_alloc`、`fin_credit_limit_request`、`fin_credit_reconciliation_log`、`fin_payment_term`、`fin_partner_settlement_rule`、`fin_partner_fx_rate` | `omni-finance` | `database/changelog/finance/` |
| 审批运行时 | `omni-workflow` | `wf_*` + Flowable 引擎表（`ACT_*`） | `omni-workflow` | `database/changelog/workflow/` |
| 权限 | `omni-auth` | `sys_permission`、`sys_role`、`sys_role_permission`、`sys_user_role` | `omni-auth`（种子） | `database/changelog/auth/` |
| Outbox | 各发送方服务 | `sys_mq_message`（DDL 唯一所有者 `database/changelog/common/0001-mq-schema.yaml`） | 各服务本地事务 | 不新建 |

归属铁律：

1. **一表一写者**：任何表只有一个服务写入；跨服务只读走内部 Feign 契约接口。
2. **`tenant_id` 全表强制**：新增表必须包含 `tenant_id` 并进入租户拦截白/黑名单策略（`MasterTenantTablePolicy` 等）。
3. **`sys_mq_message` 不走租户拦截**：中继任务跨租户扫描是设计意图。
4. **前向迁移号基线（以 `handoff.md` 为准）**：`auth ≥ 0047`、`master ≥ 0005`、`crm ≥ 0004`、`srm ≥ 0004`、`finance ≥ 0039`、`workflow ≥ 0006`。

---

## 4. 事件契约清单

统一原则：**跨服务主数据收敛一律 Outbox 异步**（`ReliableMessageRelay.send(binding, payload, tenantId)` 显式传 `tenantId`），**交易准入校验一律同步 Feign**。

### 4.1 入站事件（→ `omni-master`）

| 来源服务 | Topic | 事件类型 | 消费函数 / 消费组 | 核心载荷 |
| --- | --- | --- | --- | --- |
| `omni-crm` | `crm-domain-event` | `CRM_CUSTOMER_CREATED`、`CRM_CUSTOMER_UPDATED`、`CRM_CUSTOMER_DELETED` | `crmCustomerSync` / `omni-master-crm-sync-group` | `eventId`、`tenantId`、`customerId`、`customerNo`、`name`、`taxNo`（即信用代码）、`status`、`deleted` |
| `omni-srm` | `srm-domain-event` | `srm.supplier.approved.v1`、`srm.supplier.updated.v1`、`srm.supplier.suspended.v1`、`srm.supplier.blacklisted.v1`、`srm.supplier.eliminated.v1` | `srmSupplierSync` / `omni-master-srm-sync-group` | `eventId`、`tenantId`、`supplierId`、`supplierNo`、`name`、`taxNo`、`status`、`deleted` |
| `omni-procurement` | `procurement-domain-event` | `PROC_MATERIAL_UPSERTED` | `procurementMaterialSync` / `omni-master-proc-sync-group` | `eventId`、`tenantId`、`materialId`、`materialCode`、`materialName`、`unit`、`categoryCode` |

消费侧不变量：

1. 三个消费函数**必须使用三个独立消费组**（不得共用组，否则 RocketMQ 负载均衡会互相抢占导致漏消费）；
2. 事务内首写 `md_sync_inbox`（`uk_md_sync_inbox_tenant_event(tenant_id, event_id)`），`DuplicateKeyException` 即幂等跳过；
3. 进入 `importSources` 前绑定 `ServiceIdentityContext(tenantId)`，`finally` 强制清理；
4. 未知/空白 `eventId`、缺失 `tenantId` 一律丢弃并 `log.warn`，不得落库。

### 4.2 出站事件（`omni-master` → `master-domain-event`）

| Binding | Topic | 事件类型 | 触发时机 | 载荷 |
| --- | --- | --- | --- | --- |
| `master-domain-out-0` | `master-domain-event` | `master.partner.updated.v1` | 伙伴主体/角色/法人视图/黑名单/准入状态发生**对外可见**变更，且事务提交成功前写入 Outbox | 信封：`eventId`、`eventType`、`eventVersion`、`occurredAt`（`yyyy-MM-dd HH:mm:ss`）、`tenantId`、`producer`、`aggregateType`、`aggregateId`；载荷：`partnerId`、`partnerCode`、`partnerName`、`creditCode`（非空时出现）、`status`、`roles[]` |

> **版本演进**：`WP-BP-01-S03` 落地首批字段（上述信封 + 伙伴身份与角色）。`approvalStatus`、`businessStatus`、`blacklisted` 在 `WP-BP-03` 正交三态落库后随 `eventVersion=2` 追加，消费者必须按 `eventVersion` 容忍缺省字段。

命名空间预留（**必须**先修订本文件才能新增）：

- `master.partner.created.v1`、`master.partner.merged.v1`（归并/复核裁决）；
- `master.change-request.approved.v1` / `master.change-request.rejected.v1`（敏感变更审批回执）；
- `master.policy.changed.v1`（租户策略切换）。

### 4.3 Workflow 事件契约

| Topic | 事件类型 | 消费方 | 用途 |
| --- | --- | --- | --- |
| `workflow-domain-event` | `workflow.process.completed.v1` | `omni-master`（变更单协调器）、`omni-finance`（临时额度） | 审批结论回写 `approval_status` / 解锁临时额度；消费必须按 `processInstanceId` 幂等 |

Flowable **只存在于 `omni-workflow`**（D8 第 2 条）；`omni-master` / `omni-finance` 仅通过内部 Feign 启动流程，绝不嵌入引擎。

### 4.4 事件信封与传输不变量

1. **信封字段**：`eventId`（全局唯一，雪花/UUID）、`eventType`、`eventVersion`、`tenantId`、`occurredAt`（`yyyy-MM-dd HH:mm:ss`）、`source`、`payload`。
2. **金额/比例**：一律**十进制字符串**（如 `"12500.00"`），禁止 JSON number；比值同理保留字符串或明确标度的整数。
3. **时间**：一律 `yyyy-MM-dd HH:mm:ss`，不带时区后缀。
4. **Outbox 原子性**：事件写入与业务写库在**同一本地事务**；`ReliableMessageRelay.send` 必须显式传 `Long tenantId`，禁止 ThreadLocal 隐式解析。
5. **兼容性**：消费者必须容忍未知字段；删除字段需 `eventVersion` 升版并保留一个 WP 周期的双写窗口。
6. **禁止**在事件载荷中携带敏感字段（银行账号明文、证件号全量）。

---

## 5. 正交三态治理状态机

### 5.1 三轴定义

| 轴 | 字段 | 取值 | 语义 |
| --- | --- | --- | --- |
| **审核态** | `approval_status` | `DRAFT` / `PENDING` / `APPROVED` / `REJECTED` / `SUSPENDED` | 主数据本身是否通过准入/变更审批 |
| **运行态** | `business_status` | `ACTIVE` / `INACTIVE` / `ARCHIVED` | 是否允许发起新的交易（不影响在途单据） |
| **风险态** | `blacklisted`（+ `blacklist_reason`、`blacklisted_time`） | `0` / `1` | 是否被显式禁止交易；实际落库为 `md_partner.blacklisted`、`blacklist_reason`、`blacklisted_time`，拉黑/恢复写 `md_partner_change_log`，来源由 `change_source = BLACKLIST_CMD` 记录 |

**正交**意味着：任一轴的变更不得隐式改写另两轴。例如“拉黑”不修改 `approval_status`；“停用”不清空黑名单；审批驳回不删除已存在的历史角色。

### 5.2 状态转移图

```mermaid
stateDiagram-v2
    [*] --> DRAFT: 草稿建档
    DRAFT --> PENDING: 提交准入审批
    PENDING --> APPROVED: 资质+财务两阶段通过
    PENDING --> REJECTED: 任一阶段驳回
    REJECTED --> DRAFT: 修订后重提
    APPROVED --> SUSPENDED: 合规/风险暂扣
    SUSPENDED --> APPROVED: 解除暂扣
    APPROVED --> DRAFT: 敏感变更改版（草稿单）
```

转移约束：

1. `DRAFT → PENDING` 必须存在至少一条法人核算视图与完整税籍（境内主体 `credit_code` 非空且唯一）；
2. `PENDING` 期间**允许在途业务继续**：变更草稿写入 `md_partner_change_request`，生效版读取仍走 `APPROVED` 快照；
3. `REJECTED` 必须记录 `reject_reason` 与审批实例 ID；
4. `SUSPENDED` 与 `blacklisted=1` 不同：暂扣可保留历史额度与在途单据，拉黑则**立即阻断新交易**。

### 5.3 交易准入矩阵（下游唯一裁决表）

| `approval_status` | `business_status` | `blacklisted` | 新建交易 | 在途单据 |
| --- | --- | --- | --- | --- |
| `APPROVED` | `ACTIVE` | `0` | **允许**（仍需角色 + 法人绑定 + 信控） | 正常推进 |
| `APPROVED` | `ACTIVE` | `1` | **拒绝 403** | 允许完成/取消，禁止新增行 |
| `APPROVED` | `INACTIVE` | `0` | **拒绝 409** | 允许收尾 |
| `PENDING` / `DRAFT` | 任意 | 任意 | **拒绝 409**（策略可放宽为“仅询价”） | 允许 |
| `REJECTED` | 任意 | 任意 | **拒绝 409** | 允许取消 |
| `SUSPENDED` | 任意 | 任意 | **拒绝 409** | 允许收尾，禁止冻结新增额度 |
| 任意 | `ARCHIVED` | 任意 | **拒绝 409** | 只读 |

角色与法人维度的附加校验（**全部满足**才放行）：

1. `md_partner_role` 存在且 `status = 1`（销售要 `CUSTOMER`，采购要 `SUPPLIER`）；
2. 存在未删除的 `md_partner_legal_entity`（`legal_entity_id` = 当前下单法人），其 `cooperation_status = ACTIVE`；该表没有独立的 `approval_status` / `business_status` / `blacklisted` 三态列，主体审核、运行与风险态以 `md_partner` 为权威，合作启停/终止由 `cooperation_status` 独立表达；
3. 财务侧存在可用信控额度（见第 6 章），且无逾期未清应收（账期硬拦截在 WP-BP-04 落地）。

实现注记：`blacklist` 与 `restoreBlacklist` 只切换主体风险态，保留 `business_status`；内部客商禁止拉黑（409），已拉黑再拉黑或恢复非黑名单伙伴返回 409。`ARCHIVED` 等目标态是治理语义约束，不能据此声称数据库已存在对应写入路径或所有下游已实现完整矩阵。

### 5.4 变更草稿与在途业务不中断

| 表 | 语义 |
| --- | --- |
| `md_partner_change_request` | 一次治理变更申请：`request_no`、`client_request_id`、`partner_id`、`change_type`（`ONBOARDING` / `PROFILE_UPDATE` / `RENAME` / `FINANCE_SUPPLEMENT`）、`status`（`DRAFT` / `SUBMITTED` / `APPROVING` / `APPROVED` / `REJECTED` / `CANCELLED`）、`before_snapshot_json`、`after_snapshot_json`、`diff_json`、`finance_supplement_json`、`process_instance_id`、`workflow_start_status`、`submitted_user_id`、`submitted_unit_id`、`legal_entity_code`、`reject_reason` |
| `md_partner_change_log` | 字段级追加式审计：`change_request_id`、`process_instance_id`、`change_source`（`DIRECT` / `WORKFLOW_APPROVAL` / `BLACKLIST_CMD` / `SYNC` / `CANCEL_CMD`）、`field_name`、`old_value`、`new_value`、`operator_user_id`、`operator_name`、`reason`、`operated_time` |

规则：

1. **生效版与草稿分离**：`md_partner` 保存生效值；草稿以申请表的 `before_snapshot_json` / `after_snapshot_json` / `diff_json` 持久化，没有独立的 `md_partner_change_diff` 表。命中审批的变更在 `WORKFLOW_APPROVAL` 回调中合入主档、写入 `md_partner_change_log` 并发 Outbox；`EXEMPT`、内部客商免审或未命中重审字段时可直写生效版并记录 `DIRECT`；
2. **字段级权限**：提交人改 `partnerName` 需要 `master:partner:rename`；改 `creditCode` / `taxNo` / `bankAccountNo` 等需要 `master:partner:tax-change`。`0008` 为变更单增加 `client_request_id`、提交人/组织、关联法人编码及未删除唯一守卫，`0009` 补齐 `CANCEL_CMD` 约束，撤回命令在字段日志记 `changeRequestStatus` 变化与原因；
3. Diff 可审计：申请上的前后快照与 `md_partner_change_log` 均只追加，不原地改写历史；撤回或审批驳回不静默删除申请；
4. 两阶段审批：策略 `approval_mode` 取 `EXEMPT` / `SINGLE_STAGE` / `TWO_STAGE`，实际流程类别由 `workflow_category`（如 `partner_onboarding` / `partner_change`）选择已发布模型；阶段二财务补录 `financeSupplement` 持久化到申请，审批通过后由 `omni-master` 消费工作流结论并合入。前端与模型定义必须使用这些实际枚举，而非初稿的 `ADMISSION` / `SENSITIVE` / `NON_SENSITIVE`。

### 5.5 租户可配置策略（`md_partner_policy`）

策略表取代板块硬编码。最终 DDL（`0007`）是**强类型列**，不是 `(tenant_id, policy_key)` 的 KV 表；`0008` 增加 `active_policy_guard = business_segment:role_code:partner_category` 生成列，使未删除策略按 `(tenant_id, active_policy_guard)` 唯一。`PartnerPolicyServiceImpl.resolve` 读取租户内启用策略，按业务板块、角色码、客商分类的匹配精度评分并选最具体项（未匹配可返回 `null`，由调用方显式处理）。

| 实际列 | 默认值 / 可选值 | 作用 |
| --- | --- | --- |
| `business_segment`、`role_code`、`partner_category` | 如 `DEFAULT`、`ALL`、`DIRECT` / `AGENT` / `INTERNAL` | 策略匹配键；`resolve` 以板块权重高于角色、角色高于分类 |
| `approval_mode` | `SINGLE_STAGE`；可选 `EXEMPT` / `SINGLE_STAGE` / `TWO_STAGE` | 治理审批模式；具体阶段由流程模型与财务补录实现 |
| `workflow_category` | `partner_onboarding` | 选择已发布工作流模型类别 |
| `required_before_submit_json` | 空数组 | 提交前必须齐备的字段键列表，由治理服务逐项校验 |
| `reapproval_trigger_fields_json` | 列表 | 变更字段与之有交集时触发重新审批 |
| `exempt_internal_partner` | `1` | 内部客商 onboarding 是否豁免审批 |
| `credit_control_enabled` | `1` | 该策略是否启用信控控制 |
| `status`、`version`、`deleted` | `1` / `0` / `0` | 启停、乐观锁与软删；生成列保证有效策略不重复 |

初稿的 `admission.require_two_phase`、`sensitive.fields`、`credit.pool_sharing` 等键不属于当前落库结构；集团共享模式属于 `md_partner_legal_entity.credit_pool_mode`（`ENTITY_SINGLE` / `ENTITY_SHARED` / `GROUP_SHARED`），实际下单/开票控制还须结合信控引擎与当前调用链核验。策略更新走受权 API；`master.policy.changed.v1` 是预留事件，不应当作已发布事实。

---

## 6. 信控账本不变量（Append-Only）

### 6.1 三表职责

| 表 | 语义 | 可变性 |
| --- | --- | --- |
| `fin_credit_pool` | 资金池当前额度快照：授信、押金、担保、预收缓冲、临时额度、已冻结、已占用、可用 | **可变**（必须 `SELECT ... FOR UPDATE` + `version` 乐观锁） |
| `fin_credit_ledger` | 不可变流水：每次冻结/占用/冲正/释放/回滚/额度调整一行，含 `before_snapshot_json` / `after_snapshot_json` 余额快照 | **只追加**（禁止 UPDATE/DELETE，纠错用反向流水） |
| `fin_credit_invoice_alloc` | 发票与流水的分摊明细（含 `credit_occupied` / `prepaid_occupied`），支撑精准红冲与收款取消回滚 | 只追加 + 冲正标记 |

### 6.2 资金池维度与共享模式

`fin_credit_pool(tenant_id, pool_scope, legal_entity_code, partner_id, partner_group_id, currency_code)`：

- `ENTITY_SINGLE`：`partner_id + legal_entity_code + currency_code` 唯一；
- `ENTITY_SHARED`：同一客商在指定角色/多法人下共享一个池；
- `GROUP_SHARED`：`partner_group_id` 非空，集团成员共享，成员迁移通过无损迁移流水 `MIGRATE_OUT`/`MIGRATE_IN` 处理（不修改历史）。

### 6.2.1 预收余额与应收账款会计口径（方案 A — 信控缓冲口径）

- `fin_credit_pool.prepaid_balance` **仅作信控可用额缓冲**，不直接抵扣 `fin_ar_balance.outstanding_amount`（应收账款维持全额挂账）。
- **开票占用（`occupyOnInvoice`）**：先释放对应订单冻结（如有），再优先冻结/扣减 `prepaid_balance` 记入 `fin_credit_invoice_alloc.prepaid_occupied`，差额记入 `occupied_amount` / `credit_occupied`。
- **收款释放（`releaseOnReceipt`）**：按发票分摊比例优先释放 `occupied_amount` 并将对应 `prepaid_occupied` 还原回 `prepaid_balance`。
- **收款取消回滚（`rollbackOnReceiptCancel`）**：`POST /api/finance/ar/receipt/{id}/cancel`（权限 `finance:receipt:cancel`）在同一事务回滚 AR 核销、写入 `RECEIPT_ROLLBACK` 流水重新占用额度（预收余额不足时返回 409）并红字冲销总账凭证。
- **贷项红冲（`reverseOnCreditNote`）**：按 `fin_credit_invoice_alloc` 比例原路冲回 `occupied_amount` 与 `prepaid_balance`（`creditDelta = 0`）。

### 6.3 不变量（实现与测试必须逐条覆盖）

| 编号 | 不变量 |
| --- | --- |
| **I1 余额恒等** | `available = credit_limit + deposit + guarantee + prepaid + temp_limit − frozen − occupied`，任意时刻成立且 `available ≥ 0` |
| **I2 只追加** | `fin_credit_ledger` 与 `fin_credit_invoice_alloc` 永不 UPDATE/DELETE；所有修正以反向流水表达 |
| **I3 幂等动作键** | `fin_credit_ledger.source_action_id` 唯一；同一业务动作重复调用返回首次结果，不重复扣减 |
| **I4 行锁先行** | 任一写操作必须先 `SELECT ... FOR UPDATE` 锁定 `fin_credit_pool` 行，再校验再写流水 |
| **I5 同事务** | 冻结/占用/冲正/释放与对应 `fin_ar_invoice` / `fin_ar_balance` / `fin_credit_note` / `fin_receipt_allocation` 变更在同一本地事务 |
| **I6 冻结≠占用** | 下单只增加 `frozen`；开票才把 `frozen` 转 `occupied`；取消订单释放 `frozen`；核销释放 `occupied` |
| **I7 红冲精准** | 红冲按 `fin_credit_invoice_alloc` 的 FIFO 明细**原路冲正**，不得整池重算 |
| **I8 对账闭环** | XXL-JOB 巡检必须证明：`Σledger = pool 快照`、`Σalloc = 已开票占用`、`无负可用额`、`无跨租户串池`；差异写入告警并进入人工处置，**禁止自动改数** |
| **I9 临时额度到期** | 临时额度到期任务仅回收 `temp_limit`，不触碰本金；回收必须留流水 |
| **I10 并发 409** | 并发冲突（乐观锁失败/行锁超时/幂等键冲突）统一返回 `409`，由调用方以原 `sourceActionId` 幂等重试 |

### 6.4 动作序列

```mermaid
sequenceDiagram
    participant SAL as omni-sales
    participant FIN as omni-finance
    participant WF as omni-workflow
    SAL->>FIN: freeze(partnerId, legalEntityId, amount, sourceActionId)
    FIN->>FIN: 行锁 + 校验可用额 + 写 FROZEN 流水（同事务）
    FIN-->>SAL: poolId / ledgerId / available
    Note over SAL: 确认下单成功（逾期/黑名单已在守防线拦截）
    FIN->>FIN: issueInvoice → FROZEN→OCCUPIED + FIFO alloc（同事务）
    FIN->>FIN: writeOff(receipt) → 释放 OCCUPIED / 优先预收（同事务）
    FIN->>FIN: creditNote(红冲) → 按 alloc 原路冲正（同事务）
    WF-->>FIN: workflow.process.completed.v1（临时额度审批通过）
    FIN->>FIN: temp_limit 增加 + 流水（幂等）
    SAL->>FIN: unfreeze(sourceActionId) 取消/销退
```

---

## 7. 同步守防线与降级语义

| 场景 | 守防线 | 失败语义 |
| --- | --- | --- |
| 销售确认报价/下单 | `masterClient.partner(tenantId, partnerId)` 校验 `status`、`CUSTOMER` 角色、法人绑定、黑名单、三态 | `403`（黑名单/停用）或 `409`（未准入/映射缺失） |
| 采购下单 | 校验 `SUPPLIER` 角色 + 法人绑定 + 黑名单 | `403` / `409` |
| 下单信控 | `financeClient.freeze(...)` 幂等 | 额度不足 `409`，冲突 `409` 重试 |
| 下单账期 | `fin_ar_balance` 逾期检查 | 逾期硬拦截 `409`（WP-BP-04） |
| 停用/删除主数据 | 内部引用统计（销售在途单、未清应收） | 存在引用 `409`，提示先处理单据 |
| 主数据映射缺失 | `MASTER_MAPPING_MISSING:<DOMAIN>:<TYPE>:<id>` 稳定错误码 | 严格拦截，前端引导直达来源映射页 |
| 工商核验提供方不可用 | 外部核验 SPI 或主数据可选客户端降级 | 可选客户端缺席时按自治预设边界跳过；核验不可用时不得伪造通过结果，提交审批前仍执行实际 `required_before_submit_json` 校验与已发布策略约束 |

**轻量预设降级（R3）**：`crm` 预设未启用 `master` 时，`MasterReferenceCheckClient` 等可选客户端必须 `@ConditionalOnProperty` 关闭并跳过校验，保持独立预设免审自治可用；启用时必须严格校验。

---

## 8. 数据权限与安全边界

1. **新表行级权限**：各服务通过 `DataScopeTablePolicy` 实现登记自己的表，不是统一登记到 `DataPermissionHandlerImpl`。当前 `MasterDataPermissionHandler` 拦截 `md_partner_legal_entity`（SELF/DEPT/DEPT_AND_BELOW/CUSTOM 归属条件，受限时叠加 `MasterLegalEntityScopeAspect` 的法人 ID 范围）与 `md_partner_change_request`（提交人或提交组织）；`MasterLegalEntityScopeAspect` 对受限用户的 `@ServiceDataScope` 入口生效，无匹配策略的查询需显式系统范围或补充绑定。`FinanceDataPermissionHandler` 覆盖第 13 节的六张表，由 `FinanceLegalEntityScopeAspect` 为受限入口绑定授权法人编码；`ServicePersistenceAutoConfiguration` 将 `DataPermissionInterceptor` 注册在 `PaginationInnerInterceptor` 之前。其他 `md_*` / `fin_*` 表不因名称前缀自动获得行级或法人过滤。
2. **内部端点**：`/api/internal/**` 仅供服务间调用，必须走内部鉴权头（`X-Tenant-Id` / 内部签名）并禁止经网关暴露；内部契约返回 `R<T>`，分页 `R<PageResult<T>>`。
3. **写端点**：一律 `@PreAuthorize("hasAuthority('master:partner:update')")` 形式；权限码命名 `resource:action`，种子写 `scripts/sql/seed/auth.sql` 并刷新 `database/seed/manifest.yaml` SHA-256。
4. **前端**：写按钮一律 `v-permission`；抽屉/向导统一复用 `components/partner/`；四语（zh/en/jp/kr）词条 100% 齐备。
5. **金额与时间**：JSON 金额十进制字符串；时间 `yyyy-MM-dd HH:mm:ss`；`el-date-picker` 使用 `value-format="YYYY-MM-DD HH:mm:ss"`。
6. **审计**：主数据增删改与黑名单操作必须可追溯（`@OperLog` 或 `sys_audit_log` 事件），`omni-auth` 不引入 `@OperLog`。

---

## 9. 迁移与前向演进纪律

1. **纯前向迁移**：只新增 changeSet，不改历史 changeSet；所有表变更走 `database/changelog/<module>/` 并纳入对应 `db.changelog-*.yaml`。
2. **迁移号基线**（`handoff.md` 已锁定）：`auth 0047+`、`master 0005+`、`crm 0004+`、`srm 0004+`、`finance 0039+`、`workflow 0006+`。
3. **种子校验**：涉及 `scripts/sql/seed/**` 的改动必须同步刷新 `database/seed/manifest.yaml` 的 SHA-256 与行数断言，L2 由 `omni-db-migrator` 实测通过。
4. **脚手架防漂移**：`scaffold/catalog/modules.yaml` 必须在同一 Step 同步 `mq.producers` / `mq.consumers` / `xxl` / `optionalModules`，并以 `catalog.test.js` 静态扫描守护。
5. **部署纪律（D3）**：每个 WP 最后一个 Step 才执行迁移 + 受影响服务**原地单版本替换**（记录旧镜像 ID → build → `up -d --no-deps --force-recreate --no-build` → 校验运行容器 `Image` 等于 `:latest` → 删除旧镜像 + prune）。**零双栈、零回退、零悬空镜像**。
6. **R1 存量兼容**：`0006` 等迁移必须为存量 `md_partner` 回填默认法人绑定，策略未强启信控时安全放行，保证既有试点用例与全量单测零破坏。

---

## 10. 验收与可追溯

| 级别 | 范围 | 归属 |
| --- | --- | --- |
| **L1（Step）** | 本 Step 改动的定向单测 / `vue-tsc` / 局部 lint，不重建容器 | 每个 Step |
| **L2（WP）** | `omni-db-migrator` + 受影响服务原地替换 + 本 WP 功能验收 | 每个 WP 末 Step |
| **L3（全局）** | 全仓 Maven Reactor + 前端 6 门禁 + CLI 全测 + 7 条端到端闭环 + 全容器单版本卫生审计 + D7/D8 终检 | `WP-BP-07` |

追溯规则：`plan.md`（任务）→ 本文件（架构裁决）→ 代码/迁移（实现）→ `progress.md`（状态）→ `handoff.md`（证据与交接）。任何 `PASSED` 都必须附可复制的 Docker 命令与真实输出摘要。

---

## 11. 与既有文档的关系

| 文档 | 关系 |
| --- | --- |
| [mdm-governance.md](mdm-governance.md) | 既有主数据治理与权威归属矩阵；本文件在其之上扩展 SAP BP 三层模型与信控账本，不推翻其结论 |
| [docs/master.md](../master.md) | `omni-master` 模块契约与 API 增量落点 |
| [docs/crm.md](../crm.md)、[docs/srm.md](../srm.md) | 领域自治层所有权、状态机与数据权限契约 |
| [docs/mq-reliability.md](../mq-reliability.md) | Outbox 实现细节与重试/死信策略 |
| [docs/workflow.md](../workflow.md) | 审批运行时与候选解析约定 |
| [docs/backend-patterns.md](../backend-patterns.md)、[docs/frontend-patterns.md](../frontend-patterns.md) | 编码规范（本文件不重复） |

---

## 12. 修订记录

| 版本 | 时间 | 变更 | 关联 WP |
| --- | --- | --- | --- |
| v1.0 | 2026-12-15 | 首版落盘：四层架构、三层视图、表归属矩阵、事件契约、正交三态、信控账本不变量、迁移与验收纪律 | `WP-BP-01-S01` |
| v1.1 | 2026-12-18 | 返修定案：锁死方案 A 预收信控缓冲口径、补齐 `omni-master`/`omni-finance` `@ServiceDataScope` 完整行级+法人数据权限、落地 `rollbackOnReceiptCancel` 与 3 个专用审批角色（`PARTNER_QUALIFICATION_APPROVER`/`PARTNER_FINANCE_APPROVER`/`CREDIT_LIMIT_APPROVER`） | `AUDIT-REOPEN-20261217` |

## 13. BP-MDM-2026 落地与返修定案补充（WP-BP-04 ~ WP-BP-07）

- **财务参数底座**：`fin_payment_term`（付款条件模板）、`fin_partner_settlement_rule`（`ENTITY_DEFAULT` → `PARTNER_DEFAULT` → `PARTNER_ENTITY` 三层继承）、`fin_partner_fx_rate`（客商自定义汇率，优先于通用 `fin_exchange_rate`）；`fin_ar_invoice` / `fin_ar_balance` 增加 `payment_term_code`、`due_date`。
- **信控引擎表与会计口径**：`fin_credit_pool`、`fin_credit_limit_request`、`fin_credit_ledger`（Append-Only，唯一幂等键 `source_action_id`）、`fin_credit_invoice_alloc`（记录 `credit_occupied` / `prepaid_occupied` 支撑精准红冲与收款取消回滚）、`fin_credit_reconciliation_log`。采用方案 A（`prepaid_balance` 仅作信控缓冲，AR 保持全额挂账）。
- **信控与应收 API**：`/api/finance/credit/pools/**`、`/limit-requests`（按 `TEMP_LIMIT`/`RECHARGE`/其他执行细粒度权限校验）、`/reconcile` 与 `/reconcile/logs`；`POST /api/finance/ar/receipt/{id}/cancel`（`finance:receipt:cancel`）与 `GET /api/finance/ar/receipts`；内部 `/api/internal/finance/credit/{precheck|precheck-and-freeze|freeze|unfreeze}`。
- **行级与法人数据权限（§8.1）**：`omni-master`（`MasterDataPermissionHandler` + `MasterLegalEntityScopeAspect`）与 `omni-finance`（`FinanceDataPermissionHandler` + `FinanceLegalEntityScopeAspect`）均启用 `omni.service.data-scope.enabled: true`。入口覆盖以实际注解为准，并非每个外部端点或内部调用都自动具备范围：Master 的伙伴概览、部分治理/法人绑定/变更入口已有 `@ServiceDataScope`；Finance 的信用池、额度申请、对账及付款条件模板/规则和客商汇率维护入口已有注解，内部接口/任务/MQ 中显式托管的路径通过 `MasterSystemScope` / `FinanceSystemScope` 切换并恢复 `finally` 快照。
- **账期规则与客商汇率过滤口径**：`FinanceDataPermissionHandler` 对 `fin_partner_settlement_rule` 和 `fin_partner_fx_rate` 仅在已绑定法人编码时放行；客商汇率仅返回已授权法人，通配 `*` 不是法人授权。账期规则对受限用户只读开放租户级 `PARTNER_DEFAULT`（`legal_entity_code = ''`）及已授权法人，规则创建/更新由 `FinanceLegalEntityScopeContext.permits` 拒绝空法人、通配符和未授权法人的维护请求（403）；`PARTNER_DEFAULT` 维护与付款条件模板管理仍要求全量/租户范围的管理权限。内部开票/逾期账期解析与折算取数分别在 `PaymentTermResolver.resolve`、`PartnerExchangeRateServiceImpl.resolveEffectiveRate` 中显式切换系统范围并恢复快照，不继承操作者的参数可见范围，也不以静默回退替代权限判断。管理授权仍由控制器 `@PreAuthorize`（list/manage/import 权限码）与服务注解解析共同校验；本段描述当前已落代码，不表示所有财务表或所有入口均已接入法人隔离。
- **Workflow 专用审批角色**：`database/changelog/auth/0052-partner-roles-and-grants.yaml` 与 `database/changelog/workflow/0010-partner-credit-approval-v2.yaml` 落盘 `PARTNER_QUALIFICATION_APPROVER`、`PARTNER_FINANCE_APPROVER`、`CREDIT_LIMIT_APPROVER` 三个专用角色并更新三条审批流候选角色定义。
- **对账与告警**：XXL handler `creditReconciliationJobHandler`、`creditTempLimitExpiryJobHandler`；Outbox 事件 `finance.credit.alert.v1`、`finance.credit.reconcile.alert.v1`；销售侧以 `sal_order.credit_frozen=1` 标识纳入信控对账口径，仅在 `returnGoods`（非 `reserve`）触发退货解冻。
- **前端与 i18n**：`components/partner/{PartnerOverviewDrawer,PartnerCreateWizard,PartnerFieldDiffViewer}.vue` 为唯一共享组件；全部可见文案迁移至 `zh-CN`/`en-US`/`ja-JP`/`ko-KR` 四语词条，`i18n-hardcoded-baseline.json` 归零（`0/0`）。
