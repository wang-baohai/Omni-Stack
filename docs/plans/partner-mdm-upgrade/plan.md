# 企业级客商主数据与业财信控一体化重构实施方案

> **计划编号**：`BP-MDM-2026`  
> **基准仓库**：`Omni-Stack`（JDK 25 / Spring Boot 4.0.6 / Vue 3 / MySQL 8.4 / Redis 7.4 / RocketMQ 5.3.2 / XXL-JOB 3.3.1 / Flowable 8.0.0）  
> **仓库持久化落点（WP-BP-01-S01 初始化）**：`docs/plans/partner-mdm-upgrade/plan.md`、`progress.md`、`handoff.md`、`docs/design/partner-mdm-architecture.md`  
> **运行与交付红线（D1–D8）**：100% 本地 Docker（`omni-stack` + `omni-stack-tools`）编译、测试、迁移与部署；全部服务严格单版本以旧换新原地替换（零双栈/零回退/零旧镜像）；最小前置阅读节省 Token；严禁修改 `docs/wiki/**`；方案确认后范围完全锁定。

---

## 一、重构蓝图：融合开源企业级架构与物流客商实战沉淀

本次重构允许对现有客商主数据架构进行**彻底的企业级重塑**，同时守住 Omni-Stack 的三条底座铁律（**微服务独立 Schema 隔离**、**`@ServiceDataScope` 行级权限与独立预设可裁剪**、**同步守防线 + 异步 Outbox 收敛 + Append-Only 不可变账本**）。

### 1.1 开源标杆与实战经验吸收矩阵

| 参考来源 | 吸收的核心架构模式 | 在 Omni-Stack 的落地形态 |
| --- | --- | --- |
| **SAP S/4HANA Business Partner (BP)** | **三层视图分离**：General Data（通用法律主体）→ BP Role（多业务角色）→ Company Code View（法人核算视图） | `omni-master` 承载 `md_partner`（通用层）+ `md_partner_role`（角色层）+ **`md_partner_legal_entity`（我方法人多对多核算视图）**；`omni-crm`/`omni-srm` 退回领域自治扩展层 |
| **Apache OFBiz Party Data Model** | `Party` + `PartyIdentification`（多外码）+ `ContactMech`（多用途地址/开票/账户）+ `PartyRelationship`（集团关联关系） | `md_partner_ext_code`（ERP/财务/税控多外码）、`md_partner_address`（注册/开票/收货/寄票用途标签）、`md_partner_tax_profile`、`md_partner_bank_account`、`md_partner_group`（集团/关联共享群组） |
| **Odoo `res.partner` + 治理模式** | 统一客商 360 视图 + 生效版/变更草稿分离 | 前端统一 `components/partner/PartnerOverviewDrawer.vue` 供 `master`/`crm`/`srm`/`finance` 复用防分裂；后端 `md_partner_change_request` 保证重审不中断在途业务 |
| **ERPNext Payment Terms & Credit** | 付款条件模板三层继承 + 客户自定义汇率 + 下单/开票节点可配拦截 | `omni-finance` `fin_payment_term`（法人默认 → 客商级 → 客商×法人级覆盖）+ `fin_partner_fx_rate` + `fin_ar_balance.due_date` 逾期硬拦截 |
| **Apache Fineract Immutable Ledger** | Append-Only 不可变金融流水 + 幂等动作键 + 前后快照对账 | `omni-finance` `fin_credit_pool`（行锁+乐观锁）+ `fin_credit_ledger`（不可变流水与前后余额快照）+ `fin_credit_invoice_alloc`（FIFO 分摊与精准红冲）+ XXL-JOB 对账巡检 |
| **物流客商实战（`eal-module-csc`）** | 租户可配置策略表、正交三态（审核×运行×黑名单）、两阶段审核（资质→财务补录）、集团法人自动同步内部客商、工商核验前置预判重、字段级权限与 Diff、删除全链路引用校验 | 全部吸收并**前置消灭对方踩过的坑**：拒绝 5600 行巨石 Service（拆 5 个职责清晰 Service）；拒绝板块硬编码（`md_partner_policy` 策略表）；拒绝内存线程池推送（复用 `omni-common-mqlog` Outbox）；拒绝前端复制抽屉与共用 `pageCode` |

### 1.2 重构后四层目标架构

```mermaid
flowchart TB
    subgraph L3["Layer 3: 业务域自治扩展与前端工作台"]
        CRM["omni-crm\n线索/商机/跟进/销售行级权限"]
        SRM["omni-srm\n门户Saga/绩效评估/风险评分/报价"]
        UI["omni-frontend\n统一 PartnerOverviewDrawer 与 CreateWizard"]
    end

    subgraph L12["Layer 1 & 2: 企业级客商主数据中枢 (omni-master)"]
        GEN["通用主体层 md_partner\n境内外/信用代码/正交三态/内部客商"]
        SUB["公共底座子表\n地址/开票/银行/资质/外码/集团群组"]
        LE["法人核算视图 md_partner_legal_entity\n客商x我方法人x角色/买单vs协议/核算码"]
        GOV["治理引擎\n租户策略表/变更草稿/字段Diff/工商核验SPI"]
    end

    subgraph WF["统一审批运行时 (omni-workflow)"]
        BPMN["Flowable BPMN\n两阶段准入审/敏感变更审/临时额度审"]
    end

    subgraph L4["Layer 4: 业财执行与信控不可变账本 (omni-sales / omni-procurement / omni-finance)"]
        SAL["omni-sales\n报价/确认下单(映射+状态+逾期+信控冻结)"]
        PROC["omni-procurement\n询价/采购订单(法人绑定+黑名单拦截)"]
        FIN["omni-finance\n三层账期/自定义汇率/统一信控池/FIFO分摊/AR红冲核销/XXL-JOB巡检"]
    end

    CRM -- "Outbox -> RocketMQ (独立Group)" --> GEN
    SRM -- "Outbox -> RocketMQ (独立Group)" --> GEN
    GEN --- SUB
    GEN --- LE
    GOV -- "Feign 幂等启动" --> BPMN
    BPMN -- "workflow.process.completed.v1" --> GOV
    BPMN -- "workflow.process.completed.v1" --> FIN
    SAL -- "同步守防线: 准入+黑名单" --> LE
    PROC -- "同步守防线: 准入+黑名单" --> LE
    SAL -- "同步守防线: 逾期+信控冻结/解冻" --> FIN
    FIN -- "同事务ACID: 开票FIFO占用/红冲冲正/核销释放" --> FIN
    UI --> L12
    UI --> L3
    UI --> L4
```

### 1.3 为什么信控资金池放在 `omni-finance` 而不是 `omni-master`？

这是本次重构最关键的架构决策：
- 在 Omni-Stack 中，**开票（`fin_ar_invoice`）、未清应收（`fin_ar_balance`）、应收贷项红冲（`fin_credit_note`）、收款核销（`fin_receipt_allocation`）、外币汇率（`fin_exchange_rate`）、Workflow 客户端（`WorkflowStartClient`）与 XXL-JOB（`omni-common-job`）全部天然位于 `omni-finance`**。
- 将 `fin_credit_pool`、`fin_credit_ledger`、`fin_credit_invoice_alloc` 落在 `omni-finance`，使**开票 FIFO 占用、红冲精准冲正、收款核销释放与取消回滚**全部与应收账单处于**同一个本地 MySQL ACID 事务**中，彻底消灭跨库分布式事务与资金池/应收账脱节问题；`omni-sales` 确认下单与取消/销退时通过同步内部 Feign + `sourceActionId` 幂等调用 `omni-finance` 冻结/解冻，完美契合 Omni-Stack “同步守防线 + 本地原子账本”铁律。

---

## 二、硬性交付纪律（D1–D8，全项目统一铁律）

- **D1 完备验收**：每个 Step（L1）、每个 WP（L2）、全局总验收（L3）均配备明确验收标准与可复制执行的 Docker 命令；无验收证据不得标记 `PASSED`。
- **D2 全容器化运行与本地 Docker 唯一构建**：
  - 所有编译、单测、构建、迁移、部署与业务验收 **100% 在本机 Docker 内执行**；严禁宿主机运行 `java`/`mvn`/`mvnw`/`node`/`npm`/`vite` 或任何业务进程；
  - 固定标准运行项目名 `omni-stack`（端口固定：前端 `3000`、MySQL `3306`、Auth `8100`、Base `8101`、Gateway `8102`、Workflow `8103`、CRM `8104`、SRM `8105`、Procurement `8106`、Asset `8107`、Master `8108`、Finance/Sales 等沿用既有 `compose.yaml` 固定端口）；
  - 固定工具项目名 `omni-stack-tools`（`compose.tools.yaml`）：
    - 后端构建/单测：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw ...`
    - 前端构建/单测：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend ...`
    - CLI 防漂移测：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli ...`
    - 数据库迁移：`docker compose -p omni-stack --profile full run --rm omni-db-migrator`
- **D3 严格单版本运行与以旧换新（单向前向推进）**：
  - 任意时刻每个服务在本地 Docker 中**只允许存在 1 个运行容器实例与 1 个 `:latest` 镜像**，零旧版镜像、零 `<none>` 悬空镜像、零版本化目录或容器名；
  - 替换标准流程（统一在每个 WP 的最后一个部署 Step 执行，避免 WP 中途反复构建）：记录 `$oldId` → `build <svc>` → `up -d --no-deps --force-recreate --no-build <svc>` → 校验运行容器镜像 ID 严格等于最新 `:latest` → 立即 `docker image rm $oldId` + `docker image prune -f`；
  - **严禁设计多版本并存、蓝绿部署、灰度双栈或镜像回退机制**，遇到问题只走“改代码 → Docker 重建 → 原地以旧换新”前向修复。
- **D4 WP 分包 + 代码级 Step + 极致省 Token 纪律**：
  - 每次接手一个 Step，**只读 `handoff.md` 中上一个相邻 Step 结论 + 本 Step 声明的“最小前置读取清单”**，禁止无关文件扫描与全仓漫游；
  - 每次改动严格限定在本 Step 列出的文件路径与类边界内，合并同文件的多处编辑为单次操作；
  - 不在 Step 级跑全仓 Maven reactor，不在无前端变动的 WP 跑前端门禁，不在无 DB 变动的 Step 跑 migrator。
- **D5 强制交接账本读写**：
  - 每个 Step/WP 开始前必读 `docs/plans/partner-mdm-upgrade/progress.md` 与 `handoff.md` 尾部；
  - 完成后立即更新 `progress.md` 状态并向 `handoff.md` 追加结构化交接记录：
    `ID` | `状态(PASSED|BLOCKED)` | `结论` | `改动文件清单` | `验证结果` | `遗留问题` | `下一步前置条件`。
- **D6 三级验收互不重叠**：
  - **L1（Step 级）**：仅验本 Step 改动模块的定向单测 / `vue-tsc` / 局部 lint，不跑全仓、不重建容器；
  - **L2（WP 级）**：在 WP 末 Step 一次性执行 `omni-db-migrator` + 受影响服务的 Docker 单版本原地以旧换新 + 清理旧镜像 + 本 WP 功能/集成验收；
  - **L3（全局级）**：仅在最后一个 WP 执行全仓后端 `./mvnw clean install` + 全前端 6 门禁 + CLI 全测 + 全链路业务实景走查 + 全容器单版本卫生审计 + D7/D8 终检。
- **D7 禁改 `docs/wiki/**` 正文**：架构文档写至 `docs/design/partner-mdm-architecture.md`，实施与交接写至 `docs/plans/partner-mdm-upgrade/`，契约增量同步至对应 `docs/<module>.md`，不触碰 `docs/wiki/**`。
- **D8 范围锁定与零发散**：本计划经确认后全部 7 个 WP / 31 个 Step 与第六节“刻意不做的事”立即锁定；如遇真实技术阻塞，按 D5 标记 `BLOCKED` 并汇报，严禁私自扩 scope 或跳过验收。

---

## 三、WP 总表与依赖拓扑

| WP 编号 | 目标与企业级能力交付 | 涉及模块 | 前置 WP | 可独立验收的交付价值 | Step 数 |
| --- | --- | --- | --- | --- | --- |
| **WP-BP-01** | 架构建账 + **P0 同步链路 5 处现网断层彻底止血** | `omni-master` / `omni-crm` / `omni-srm` / `omni-sales` / `modules.yaml` | 无 | `md_partner` 补齐信用代码优先归并与更新传导；修复线索转客户与 SRM 更新漏发事件；拆分 3 个独立 RocketMQ 消费组；下单复核与删除引用防线生效；`omni-master` 接入 Outbox | 4 |
| **WP-BP-02** | **SAP BP 三层核心模型** + 法人自动同步内部客商 + 公共子资源底座 | `omni-master` / `omni-sales` / `omni-procurement` / `omni-finance` / `auth` | WP-BP-01 | `md_partner_legal_entity` 多法人核算视图上线；法人新增/修改自动同步内部客商；通用地址/开票/银行/资质/外码/集团群组底座落地；`omni-master` Service 拆解瘦身；下游下单/采购强制校验法人合作准入 | 5 |
| **WP-BP-03** | **正交三态治理** + 租户可配置客商策略 + Flowable 两阶段审批 + 字段 Diff | `omni-master` / `omni-workflow` / `omni-crm` / `omni-srm` / `auth` | WP-BP-02 | `approval_status × business_status × blacklisted` 三态解耦；变更草稿不中断在途业务；`md_partner_policy` 取代板块硬编码；两阶段（资质→财务补录）与敏感变更审批闭环；`rename`/`tax-change` 字段权限与 Diff 台账 | 5 |
| **WP-BP-04** | **工商核验 SPI 前置预判重** + 三层继承账期规则 + 客户自定义汇率与逾期拦截 | `omni-common-core` / `omni-master` / `omni-finance` / `omni-sales` / `auth` | WP-BP-02 | 可插拔 `EnterpriseVerifyProvider` SPI（Mock + 外部适配器）与跨 CRM/SRM/Master 预判重接口；三层继承账期与自定义汇率；`fin_ar_balance.due_date` 落库与下单前逾期硬拦截 | 4 |
| **WP-BP-05** | **统一信控资金池** + Append-Only 账本 + 开票 FIFO/红冲/核销闭环 + XXL-JOB 对账巡检 | `omni-finance` / `omni-sales` / `omni-workflow` / `auth` / `modules.yaml` | WP-BP-03 & WP-BP-04 | 单法人/跨法人共享/集团共享资金池（授信+押金+担保+预收+Workflow 临时额度）；下单冻结→开票 FIFO 占用→红冲精准冲正→核销释放（优先预收）全链路 ACID 闭环；分级预警与 XXL-JOB 自动对账 | 5 |
| **WP-BP-06** | **企业级客商前端工作台** + 统一 `PartnerOverviewDrawer` 复用组件（防分裂） | `omni-frontend` / `auth` | WP-BP-03 & WP-BP-05 | 新增客商主档升级页、审核台、治理策略页、集团群组页、财务客商账期汇率页、信控资金池账本页；全站复用统一 360 抽屉与工商预判重建档向导；四语 0 缺键与独立 `pageKey` 防冲突 | 5 |
| **WP-BP-07** | 可观测性埋点 + 导出/数据权限安全加固 + **全局 L3 终验与单版本卫生审计** | 全受影响后端 + 前端 + CLI | WP-BP-06 | Micrometer 指标与安全越权/并发压测补齐；全仓 `./mvnw clean install` + 前端 6 门禁 + CLI 全测 + 7 条端到端企业级闭环走查 + 全容器单版本审计 + D7/D8 终检 | 3 |

> **并行提示（单环境严格遵守串行部署）**：WP-BP-03 与 WP-BP-04 在代码开发与 L1 局部单测阶段可并行，但涉及 `database/changelog/auth/`、`database/seed/manifest.yaml` 以及 Docker 容器原地替换与迁移时严格按编号串行合入。

---

## 四、逐 WP 展开（31 个代码级 Step）

### WP-BP-01：架构建账与 P0 同步链路 5 处现网断层止血

- **WP 目标与可交付价值**：锁定企业级客商改造架构规范与交接账本，一次性根治现网 5 个同步与一致性缺口（信用代码丢弃、只建不更、线索转客户漏发事件、SRM 更新漏发事件、MQ 消费组共用与下单/删除防线缺失），同时为 `omni-master` 补齐 `omni-common-mqlog` + `omni-common-job` Outbox 能力。
- **公共前置读取（D5）**：
  1. [MasterDataServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/service/impl/MasterDataServiceImpl.java#L290-L460)
  2. [MasterSourceSyncConsumer.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/consumer/MasterSourceSyncConsumer.java)
  3. [omni-master/application.yml](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/resources/application.yml) 与 [omni-master/pom.xml](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/pom.xml)
  4. [LeadServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-crm/src/main/java/com/omni/crm/service/impl/LeadServiceImpl.java#L296-L318) 与 [CustomerServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-crm/src/main/java/com/omni/crm/service/impl/CustomerServiceImpl.java#L115-L170)
  5. [SupplierServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-srm/src/main/java/com/omni/srm/service/impl/SupplierServiceImpl.java#L235-L275)
  6. [SalesOrderServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java#L300-L385)

#### WP-BP-01-S01：落盘架构真相文档与交接账本
- **前置条件**：用户确认本实施方案。
- **最小前置读取**：本计划文档。
- **代码级改动**：
  - **新增** `docs/design/partner-mdm-architecture.md`：固化 SAP BP 三层视图边界、表归属矩阵（`omni-master` vs `omni-crm`/`omni-srm` vs `omni-finance`）、事件契约清单（含 `master-domain-event`）、正交三态状态机与信控账本不变量。
  - **新增** `docs/plans/partner-mdm-upgrade/plan.md`（持久化锁定本方案）、`progress.md`（31 个 Step 状态表）、`handoff.md`（结构化交接账本）。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node -e "const fs=require('fs'); for(const p of ['/source/docs/design/partner-mdm-architecture.md','/source/docs/plans/partner-mdm-upgrade/plan.md','/source/docs/plans/partner-mdm-upgrade/progress.md','/source/docs/plans/partner-mdm-upgrade/handoff.md']){ if(!fs.readFileSync(p,'utf8').trim()) process.exit(1); } console.log('BP_01_S01_OK');"
  ```
- **后置交接**：写 `progress.md` / `handoff.md`，解锁 `WP-BP-01-S02`。

#### WP-BP-01-S02：修补 `omni-crm` 与 `omni-srm` 事件发布缺口及 CRM 信用代码判重守卫
- **前置条件**：`WP-BP-01-S01` `PASSED`。
- **最小前置读取**：`handoff.md`（S01）、[LeadServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-crm/src/main/java/com/omni/crm/service/impl/LeadServiceImpl.java#L296-L318)、[CustomerServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-crm/src/main/java/com/omni/crm/service/impl/CustomerServiceImpl.java#L115-L315)、[SupplierServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-srm/src/main/java/com/omni/srm/service/impl/SupplierServiceImpl.java#L235-L275)。
- **代码级改动**：
  - **新增迁移** `database/changelog/crm/0004-crm-customer-credit-guard.yaml`（纳入 `db.changelog-crm.yaml`）：为 `crm_customer` 新增存储生成列 `active_credit_code_guard`（`deleted = 0 AND credit_code IS NOT NULL AND credit_code <> ''` 时取大写去空 `credit_code`，否则 `NULL`）及唯一索引 `uk_crm_customer_active_credit(tenant_id, active_credit_code_guard)`。
  - **修改** `omni-crm`:
    - 抽离公共 `CrmCustomerEventPublisher` 组件（供 `CustomerServiceImpl` 与 `LeadServiceImpl` 共用，事件载荷统一携带 `customerId`、`customerNo`、`name`、`taxNo`、`status`、`deleted`）；
    - `CustomerServiceImpl.create/update`：规范化 `creditCode`（去空格转大写），非空时判重并捕获 `DuplicateKeyException` 返回 `409`；`delete` 补发 `CRM_CUSTOMER_DELETED` 事件；
    - `LeadServiceImpl.resolveCustomer`：`CREATE` 模式新建客户同事务调用 `CrmCustomerEventPublisher.publish(customer, "CRM_CUSTOMER_CREATED")`。
  - **修改** `omni-srm`:
    - `SupplierServiceImpl.update`：更新成功后同事务发布 `srm.supplier.updated.v1`（载荷含 `supplierId`、`supplierNo`、`name`、`taxNo`、`status`）；核对 `suspended`/`blacklisted`/`eliminated`/`approved` 事件均携带 `name` 与 `taxNo`。
  - **补充单测**：`LeadConversionSyncEventTest`、`CustomerCreditCodeUniquenessTest`、`SupplierUpdateSyncEventTest`。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-crm,omni-srm -am test
  ```
- **后置交接**：写 `handoff.md`（记录统一后的 CRM/SRM 事件载荷字段契约），解锁 `WP-BP-01-S03`。

#### WP-BP-01-S03：升级 `omni-master` 同步内核（信用代码优先归并、已映射更新传导、独立 MQ 消费组与 Outbox 装配）
- **前置条件**：`WP-BP-01-S02` `PASSED`。
- **最小前置读取**：`handoff.md`（S02）、[0002-master-data.yaml](file:///d:/工作区/Omni-Stack/database/changelog/master/0002-master-data.yaml#L53-L90)、[MasterDataServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/service/impl/MasterDataServiceImpl.java#L355-L460)、[MasterSourceSyncConsumer.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/consumer/MasterSourceSyncConsumer.java)、[omni-master/pom.xml](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/pom.xml)。
- **代码级改动**：
  - **新增迁移** `database/changelog/master/0005-md-partner-identity-upgrade.yaml`（纳入 `db.changelog-master.yaml`）：
    - `md_partner` 新增列：`credit_code VARCHAR(64)`、`domicile_type VARCHAR(16) NOT NULL DEFAULT 'DOMESTIC'`（`DOMESTIC`/`OVERSEAS`）、`short_name VARCHAR(100)`、`mnemonic_code VARCHAR(64)`、`active_credit_code_guard`（当 `deleted=0 AND domicile_type='DOMESTIC' AND credit_code IS NOT NULL AND credit_code<>''` 生成大写信用代码）及唯一索引 `uk_md_partner_domestic_credit(tenant_id, active_credit_code_guard)`。
  - **修改** `omni-master/pom.xml` 与 `application.yml`：
    - 引入 `omni-common-mqlog` 与 `omni-common-job`（`omni_master` 已在 `db.changelog-master.yaml` 包含 `sys_mq_message`）；配置 `master-domain-out-0`（`destination: master-domain-event`）与 XXL-JOB 执行器 `omni-master`（端口 `9908`）；
    - **拆分 RocketMQ 消费组**：`crmCustomerSync-in-0` → `omni-master-crm-sync-group`，`srmSupplierSync-in-0` → `omni-master-srm-sync-group`，`procurementMaterialSync-in-0` → `omni-master-proc-sync-group`。
  - **修改** `MdPartner`、`MasterRequests.SourceRecord`、`MasterViews.PartnerVO`、`MasterSourceSyncConsumer`、`MasterDataServiceImpl`：
    - `MasterSourceSyncConsumer` 解析 `taxNo`/`creditCode`、`status`、`deleted`，并纳入消费 `CRM_CUSTOMER_DELETED`、`srm.supplier.suspended.v1`、`srm.supplier.blacklisted.v1`、`srm.supplier.eliminated.v1`；
    - `MasterDataServiceImpl.importSources()` 重构匹配与更新规则：
      1. **已存在映射时不再直接跳过**：若来源携带新名称/信用代码且无跨主体冲突，更新 `md_partner`（冲突则落入 `md_match_review`）；若上游状态变为 `BLACKLISTED`/`ELIMINATED`/`DELETED`，联动更新 `md_partner_role.status=0` 或标记伙伴风险状态，并写 Outbox `master.partner.updated.v1`；
      2. **新建映射归并优先级**：① 优先按规范化 `credit_code` 精确命中唯一伙伴（消除同名误合并与简称漏合并）；② 无 `credit_code` 时再按 `normalized_name` 匹配（多候选或信用代码冲突一律入 `md_match_review(PENDING)`，绝不静默覆盖）。
  - **补充单测**：`MasterPartnerSyncUpdateAndCreditCodeTest`（覆盖更名同步、信用代码优先归并、税号冲突转复核、拉黑状态传导）。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-master -am test
  ```
- **后置交接**：写 `handoff.md`（记录新消费组名、归并优先级、`master-domain-event` 契约），解锁 `WP-BP-01-S04`。

#### WP-BP-01-S04：补齐下单复核与删除引用防线、同步 `modules.yaml` 并完成 WP-BP-01 原地单版本交付（L2）
- **前置条件**：`WP-BP-01-S03` `PASSED`。
- **最小前置读取**：`handoff.md`（S03）、[SalesOrderServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java#L300-L385)、[CustomerServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-crm/src/main/java/com/omni/crm/service/impl/CustomerServiceImpl.java#L155-L170)、[scaffold/catalog/modules.yaml](file:///d:/工作区/Omni-Stack/scaffold/catalog/modules.yaml#L211-L276)。
- **代码级改动**：
  - **修改** `omni-sales`：
    - `SalesOrderServiceImpl.confirmQuote` 在确认成单前重新调用 `masterClient.partner(tenantId, quote.getPartnerId())`，强制校验伙伴 `status == 1` 且包含 `CUSTOMER` 角色；
    - 新增内部引用统计端点 `GET /api/internal/sales/orders/active-count-by-partner`（返回未关闭/未取消报价与订单数）。
  - **修改** `omni-finance`：新增内部引用统计端点 `GET /api/internal/finance/ar/open-count-by-partner`（返回 `fin_ar_balance.status='OPEN'` 记录数）。
  - **修改** `omni-master` 与 `omni-crm`：
    - `MasterDataServiceImpl` 停用伙伴（`status=0`）时，如配置了下游校验客户端则通过内部接口拦截存在在途销售单或未清应收的伙伴；
    - `omni-crm` 新增可选 `MasterReferenceCheckClient`（独立 `crm` 预设未启用 `master` 时跳过；启用时在 `CustomerServiceImpl.delete` 校验主数据/下游无在途单据与未清账单，否则返回 `409`）。
  - **修改** `scaffold/catalog/modules.yaml`：为 `master` 补齐 `mq.producers: [ master-domain-event, operlog-topic ]`、`xxl: { handlers: [ mqRelayHandler ], appNames: [ omni-master ] }`、`optionalModules: [ rocketmq, xxl-job, sales, finance ]`，确保 CLI 防漂移测试全绿。
  - **执行迁移与原地单版本替换（D2/D3）**：迁移 + 替换 `omni-master`、`omni-crm`、`omni-srm`、`omni-sales`、`omni-finance`。
- **L2 WP 总体验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-master,omni-crm,omni-srm,omni-sales,omni-finance -am test
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run build && node --test --experimental-test-isolation=none dist/test/catalog.test.js"
  docker compose -p omni-stack --profile full run --rm omni-db-migrator
  foreach ($svc in @("omni-master","omni-crm","omni-srm","omni-sales","omni-finance")) {
    $oldId = docker image inspect "${svc}:latest" --format "{{.Id}}"
    docker compose -p omni-stack --profile full build $svc
    if ($LASTEXITCODE -ne 0) { throw "BUILD_FAILED_$svc" }
    docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build $svc
    if ($LASTEXITCODE -ne 0) { throw "UP_FAILED_$svc" }
    $newId = docker image inspect "${svc}:latest" --format "{{.Id}}"
    $runId = docker inspect "omni-stack-${svc}-1" --format "{{.Image}}"
    if ($newId -ne $runId) { throw "IMAGE_MISMATCH_$svc" }
    if ($oldId -and $oldId -ne $newId) { docker image rm $oldId }
  }
  docker image prune -f
  ```
- **验收标准**：上述命令全部退出码 `0`；验证线索转客户后 15 秒内 `omni-master` 自动建档，客户更名自动同步更新 `md_partner`，停用/拉黑伙伴后销售确认报价返回 `403/409`。
- **后置交接**：写 `handoff.md`（登记 5 个新镜像 ID 与同步验证结论），解锁 `WP-BP-02`。

---

### WP-BP-02：企业级客商三层核心模型（多法人绑定 + 内部客商同步 + 公共子资源底座）

- **WP 目标与可交付价值**：将 `omni-master` 从“轻量伙伴映射表”重塑为完整的 **SAP BP + OFBiz Party 企业级客商主数据中枢**——拆分巨石 Service，落地多法人绑定表（`md_partner_legal_entity`）、我方法人变更自动同步内部客商、通用地址/开票/银行/资质/外码/集团群组底座，并打通销售、采购、财务的法人级准入与开票/收付款引用。
- **公共前置读取（D5）**：
  1. `docs/plans/partner-mdm-upgrade/handoff.md`（WP-BP-01 结论）；
  2. [LegalEntityServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/service/impl/LegalEntityServiceImpl.java#L77-L150) 与 [InternalMasterDataController.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/controller/InternalMasterDataController.java)；
  3. [MasterTenantTablePolicy.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/security/MasterTenantTablePolicy.java)；
  4. [0001-srm-schema.yaml](file:///d:/工作区/Omni-Stack/database/changelog/srm/0001-srm-schema.yaml#L328-L374)（对照既有默认银行账户 `primary_supplier_guard` 生成列写法）。

#### WP-BP-02-S01：新增 `omni-master` 企业级客商表结构迁移 `0006` 与 Entity/Mapper 层
- **前置条件**：`WP-BP-01` `PASSED`。
- **最小前置读取**：`handoff.md`（WP-BP-01）、`database/changelog/master/0005-md-partner-identity-upgrade.yaml`、`MasterTenantTablePolicy.java`。
- **代码级改动**：
  - **新增迁移** `database/changelog/master/0006-md-partner-enterprise-model.yaml`（纳入 `db.changelog-master.yaml`）：
    1. 扩展 `md_partner`：`is_internal TINYINT NOT NULL DEFAULT 0`、`linked_legal_entity_id BIGINT NULL`（唯一索引 `uk_md_partner_internal_entity(tenant_id, linked_legal_entity_id)`）、`enterprise_status VARCHAR(32) DEFAULT 'ACTIVE'`（工商存续状态）、`partner_category VARCHAR(32) DEFAULT 'DIRECT'`（`DIRECT` 直客 / `AGENT` 代理 / `INTERNAL` 内部 / `INDIVIDUAL` 自然人）、`approval_status VARCHAR(24) NOT NULL DEFAULT 'APPROVED'`、`business_status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE'`、`blacklisted TINYINT NOT NULL DEFAULT 0`、`blacklist_reason VARCHAR(500)`、`blacklisted_time DATETIME`、`business_segment VARCHAR(64) DEFAULT 'DEFAULT'`（业务板块标识，供策略表路由）；
    2. 新建 `md_partner_legal_entity`（**客商 × 我方法人 × 角色绑定表**）：`id, tenant_id, partner_id, legal_entity_id, legal_entity_code, role_code(CUSTOMER/SUPPLIER), cooperation_status(ACTIVE/SUSPENDED/TERMINATED), settlement_mode(PREPAID/CREDIT), payment_term_code, default_currency, key_account_code, finance_account_code, owner_user_id, owner_unit_id, credit_pool_mode(ENTITY_SINGLE/ENTITY_SHARED/GROUP_SHARED), version, deleted, 审计列`，唯一键 `uk_md_ple_unique(tenant_id, partner_id, legal_entity_id, role_code)`；
    3. 新建 `md_partner_ext_code`（外部系统编码映射）：`id, tenant_id, partner_id, legal_entity_id(0表示全局), ext_system(SAP/ORACLE_EBS/TAX_CTRL/CRM_LEGACY/FINANCE), ext_code, status, version, deleted`，唯一键 `uk_md_partner_ext(tenant_id, ext_system, legal_entity_id, ext_code)`；
    4. 新建 `md_partner_address`（多用途地址簿）：`address_type(REGISTERED/BILLING/SHIPPING/MAILING)`、`country_code`、`province`、`city`、`district`、`detail_address`、`postal_code`、`default_flag`、`status`、`default_type_guard`（每类型唯一默认）；
    5. 新建 `md_partner_tax_profile`（税务开票档案）：`tax_no`、`invoice_title`、`taxpayer_type(GENERAL/SMALL_SCALE/OVERSEAS)`、`registered_address`、`registered_phone`、`bank_name`、`bank_account_no`、`invoice_email`、`default_flag`；
    6. 新建 `md_partner_bank_account`（通用收付款银行账户）：`account_usage(RECEIPT/PAYMENT/BOTH)`、`currency_code`、`account_name`、`account_no`、`bank_name`、`bank_branch`、`bank_code`、`swift_code`、`primary_flag`、`primary_usage_guard`（按用途唯一默认）；
    7. 新建 `md_partner_qualification`（通用资质证照，含到期日索引 `idx_md_pqual_expiry`）；
    8. 新建 `md_partner_group`（集团/关联客商群组，含 `group_code`/`group_name`/`group_type(CORPORATE_GROUP/CREDIT_SHARING/AFFILIATED)`/`parent_partner_id`）与 `md_partner_group_member`（支持并查集归组查询，唯一约束同 `group_type` 下单伙伴唯一归属一个信用共享群组）；
    9. 为存量试点 `md_partner` 数据前向补齐试点法人 `LE-PILOT-01` 的默认 `md_partner_legal_entity` 激活记录，保障存量试点零破坏。
  - **新增 Entity 与 Mapper**：对应上述 8 张表的 Entity（全部声明 `serialVersionUID` 与中文 Javadoc）及 Mapper；确认 `MasterTenantTablePolicy` 的 `md_` 前缀覆盖全部新表。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-master -am test-compile
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-02-S02`。

#### WP-BP-02-S02：拆分 `omni-master` 核心 Service 边界并实现“法人变更自动同步内部客商”
- **前置条件**：`WP-BP-02-S01` `PASSED`。
- **最小前置读取**：`handoff.md`（S01）、[MasterDataServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/service/impl/MasterDataServiceImpl.java)、[LegalEntityServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/service/impl/LegalEntityServiceImpl.java#L77-L150)。
- **代码级改动**：
  - **架构瘦身重构（避免 5600 行巨石类重演）**：将原 `MasterDataServiceImpl` 中的伙伴域逻辑按 DDD 边界拆分为 4 个独立接口+实现（原 `MasterDataService` 保留 SKU 与来源映射，对外契约兼容）：
    1. `PartnerCoreService` / `PartnerCoreServiceImpl`：主档 CRUD、多条件检索、角色管理、汇总 360 装配；
    2. `PartnerLegalEntityService` / `PartnerLegalEntityServiceImpl`：客商×法人多对多绑定/解绑、按法人维护核算码/结算模式/付款条件/专属销售采购归口、批量授权查询；
    3. `PartnerProfileService` / `PartnerProfileServiceImpl`：地址簿、开票税务档案、通用银行账户（严格校验默认唯一守卫）、资质证照、外部系统编码映射管理；
    4. `PartnerGroupService` / `PartnerGroupServiceImpl`：集团/关联客商群组 CRUD、成员增删、基于路径压缩的群组根与同群组成员集合查询（含防环校验）。
  - **集团法人自动同步内部客商**：
    - 修改 `LegalEntityServiceImpl.create()` 与 `update()`：在同一本地事务内调用 `PartnerCoreService.syncInternalPartnerForLegalEntity(entity)`：
      - 新增法人时自动生成 `partner_code = "INT-" + entity.getEntityCode()`、`is_internal = 1`、`linked_legal_entity_id = entity.getId()`、`partner_category = "INTERNAL"`，自动授予 `CUSTOMER` + `SUPPLIER` 双角色，并为租户下其余启用法人自动建立 `md_partner_legal_entity`（`settlement_mode = "PREPAID"` 免信控标记）；
      - 法人改名或停启用时同步刷新内部客商名称与状态，并写 Outbox `master.partner.internal-synced.v1`。
  - **补充单测**：`PartnerLegalEntityServiceTest`、`PartnerProfileServiceTest`、`PartnerGroupCycleGuardTest`、`InternalPartnerAutoSyncTest`。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-master -am test
  ```
- **后置交接**：写 `handoff.md`（记录拆分后的 4 个 Service 类路径与内部客商编码规则），解锁 `WP-BP-02-S03`。

#### WP-BP-02-S03：暴露 `omni-master` 企业级客商外部 REST API 与内部契约接口
- **前置条件**：`WP-BP-02-S02` `PASSED`。
- **最小前置读取**：`handoff.md`（S02）、[PartnerController.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/controller/PartnerController.java)、[InternalMasterDataController.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/controller/InternalMasterDataController.java)。
- **代码级改动**：
  - **新增外部 Controller**（全部声明 `@PreAuthorize` + `@OperLog`，返回 `R<T>` / `R<PageResult<T>>`，PII 账号/电话按 `master:pii:view` 后端掩码）：
    1. `PartnerLegalEntityController`（`/api/master/partners/{partnerId}/legal-entities`）：列表、绑定、更新、停启用；
    2. `PartnerProfileController`（`/api/master/partners/{partnerId}/{addresses|tax-profiles|bank-accounts|qualifications|ext-codes}`）：全套标准 CRUD 与设默认；
    3. `PartnerGroupController`（`/api/master/partner-groups`）：群组分页、详情、新建、编辑、成员增删；
    4. `PartnerController` 扩展 `GET /api/master/partners/{id}/overview`（聚合主档 + 角色 + 绑定法人 + 默认开票/银行/注册地址 + 所属集团群组）。
  - **升级 `InternalMasterDataController`**（`/api/internal/master/**`，严格 `X-Internal-Token` + 双重 `tenantId` 校验）：
    - `GET /api/internal/master/partners/{id}/legal-entity-binding`（入参 `tenantId`, `legalEntityCode`, `roleCode`）：返回 `PartnerLegalEntityBindingVO`（含主档 `status`/`approvalStatus`/`businessStatus`/`blacklisted`/`isInternal`、法人合作状态 `cooperationStatus`、`settlementMode`、`paymentTermCode`、`creditPoolMode`、`creditGroupId`、`financeAccountCode`、默认开票与银行快照）；
    - `POST /api/internal/master/partners/batch-summary`（批量查最多 100 个伙伴摘要，杜绝循环 Feign）。
  - **补充 Controller 安全单测**：`PartnerEnterpriseControllerSecurityTest`。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-master -am test
  ```
- **后置交接**：写 `handoff.md`（记录新增外部与内部 API 路径表），解锁 `WP-BP-02-S04`。

#### WP-BP-02-S04：下游 `omni-sales` / `omni-procurement` / `omni-finance` 接入法人绑定视图与公共税务/银行快照
- **前置条件**：`WP-BP-02-S03` `PASSED`。
- **最小前置读取**：`handoff.md`（S03）、[SalesOrderServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java#L195-L340)、[MasterInternalClient.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/client/MasterInternalClient.java)、[ArServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/service/impl/ArServiceImpl.java#L110-L150)。
- **代码级改动**：
  - **修改 `omni-sales`**：
    - `MasterInternalClient` 增加 `partnerLegalEntityBinding(tenantId, partnerId, legalEntityCode, "CUSTOMER")`；
    - `SalesOrderServiceImpl.createQuote` 与 `confirmQuote`：
      - 校验 `partner.status == 1`、`approvalStatus == APPROVED`、`businessStatus == ACTIVE`、`!blacklisted`（`isInternal == true` 按内部客商豁免策略放行）；
      - 校验该客商已在 `request.getLegalEntityCode()` 下存在 `ACTIVE` 绑定（缺失时返回结构化 `409 PARTNER_LEGAL_ENTITY_NOT_BOUND` 供前端引导绑定）；
      - 在保留 `pilotLegalEntity` 默认配置兼容的同时，支持读取当前用户经 `omni-master` 授权的任意启用法人（解除单法人硬编码锁死）。
  - **修改 `omni-procurement`**：
    - 在 RFQ 发送（`send`）与 PO 定点（`award`）前，若存在映射则复核该供应商在目标法人下的 `md_partner_legal_entity` 非黑名单且未停用（兼容独立 `supply-chain` 预设无 `master` 绑定场景）。
  - **修改 `omni-finance`**：
    - 新增 `MasterPartnerInternalClient`（复用 `MasterFinancialAccessClient` 令牌配置）；
    - `ArServiceImpl.createInvoice` 读取客商开票税务档案快照供外部税务回执比对；供应商付款创建前复核客商非黑名单且读取默认收款银行快照。
  - **补充单测**：`SalesPartnerBindingGuardTest`、`FinancePartnerBindingCheckTest`。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-sales,omni-procurement,omni-finance -am test
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-02-S05`。

#### WP-BP-02-S05：权限种子迁移 `0047` 与 WP-BP-02 原地单版本交付（L2）
- **前置条件**：`WP-BP-02-S04` `PASSED`。
- **最小前置读取**：`handoff.md`（S04）、[db.changelog-auth.yaml](file:///d:/工作区/Omni-Stack/database/changelog/auth/db.changelog-auth.yaml#L95-L109)、`database/seed/manifest.yaml`。
- **代码级改动**：
  - **新增迁移** `database/changelog/auth/0047-partner-enterprise-permissions.yaml`（纳入 `db.changelog-auth.yaml`）：注册 `master:partner:legal-entity`、`master:partner:profile`、`master:partner:group`、`master:pii:view` 等细粒度 API 权限并授予 `SUPER_ADMIN` 与主数据管理员角色；同步更新种子并刷新 `database/seed/manifest.yaml` SHA-256。
  - **更新** `scaffold/catalog/modules.yaml`（如 `finance`/`procurement` 新增对 `master` 的声明保持防漂移通过）。
  - **执行迁移与单版本原地替换（D2/D3）**：`omni-master`、`omni-sales`、`omni-procurement`、`omni-finance`。
- **L2 WP 总体验收**：
  ```powershell
  docker compose -p omni-stack --profile full run --rm omni-db-migrator
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run build && node --test --experimental-test-isolation=none dist/test/catalog.test.js"
  foreach ($svc in @("omni-master","omni-sales","omni-procurement","omni-finance")) {
    $oldId = docker image inspect "${svc}:latest" --format "{{.Id}}"
    docker compose -p omni-stack --profile full build $svc
    if ($LASTEXITCODE -ne 0) { throw "BUILD_FAILED_$svc" }
    docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build $svc
    if ($LASTEXITCODE -ne 0) { throw "UP_FAILED_$svc" }
    $newId = docker image inspect "${svc}:latest" --format "{{.Id}}"
    $runId = docker inspect "omni-stack-${svc}-1" --format "{{.Image}}"
    if ($newId -ne $runId) { throw "IMAGE_MISMATCH_$svc" }
    if ($oldId -and $oldId -ne $newId) { docker image rm $oldId }
  }
  docker image prune -f
  ```
- **验收标准**：`omni-db-migrator` 退出码 `0`；新增 1 个测试法人后 `md_partner` 自动生成对应 `INT-*` 双角色内部客商；未绑定法人的客商下单返回 `409 PARTNER_LEGAL_ENTITY_NOT_BOUND`，绑定后下单成功。
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-03`（及可并行的 `WP-BP-04` 代码开发）。

---

### WP-BP-03：正交三态治理、租户可配置客商策略、Workflow 两阶段审批与字段级 Diff

- **WP 目标与可交付价值**：彻底根除单状态字段揉合痛点（实现 `approval_status × business_status × blacklisted` 三态正交 + 变更草稿-生效分离），以 `md_partner_policy` 租户策略表替代一切业务板块硬编码，打通 Flowable 两阶段审批（业务资质审 → 财务审补录财务编码与付款条件），并沉淀字段级权限解锁与 JSON Diff 变更历史。
- **公共前置读取（D5）**：
  1. `docs/plans/partner-mdm-upgrade/handoff.md`（WP-BP-02 结论）；
  2. [WorkflowStartClient.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/client/WorkflowStartClient.java)（复用标准 Workflow 启动与完成事件契约）；
  3. [0003-erp-payment-approval.yaml](file:///d:/工作区/Omni-Stack/database/changelog/workflow/0003-erp-payment-approval.yaml)（复用 BPMN 种子迁移写法）；
  4. [CustomerServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-crm/src/main/java/com/omni/crm/service/impl/CustomerServiceImpl.java#L190-L220) 与 [SupplierServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-srm/src/main/java/com/omni/srm/service/impl/SupplierServiceImpl.java#L430-L520)。

#### WP-BP-03-S01：新增客商治理表结构迁移（`md_partner_policy` / 变更草稿单 / 字段 Diff）与 CRM/SRM 正交黑名单列
- **前置条件**：`WP-BP-02` `PASSED`。
- **最小前置读取**：`handoff.md`（WP-BP-02）。
- **代码级改动**：
  - **新增迁移** `database/changelog/master/0007-md-partner-governance.yaml`（纳入 `db.changelog-master.yaml`）：
    1. `md_partner_policy`（租户/业务板块策略表）：`id, tenant_id, business_segment, role_code(CUSTOMER/SUPPLIER/ALL), partner_category(DIRECT/AGENT/ALL), approval_mode(EXEMPT/SINGLE_STAGE/TWO_STAGE), workflow_category, required_before_submit_json`（如 `["LEGAL_ENTITY","REGISTERED_ADDRESS","TAX_PROFILE"]`）、`reapproval_trigger_fields_json`（如 `["partnerName","creditCode","bankAccountNo","taxNo"]`）、`exempt_internal_partner TINYINT DEFAULT 1`、`credit_control_enabled TINYINT DEFAULT 1`、`status, version, deleted`，唯一键 `uk_md_policy(tenant_id, business_segment, role_code, partner_category)`；预置租户默认策略行（常规直客单阶段、代理两阶段、免审冷链/内部样例模板）；
    2. `md_partner_change_request`（变更草稿单）：`id, tenant_id, partner_id, request_no, change_type(ONBOARDING/PROFILE_UPDATE/RENAME/FINANCE_SUPPLEMENT), status(DRAFT/SUBMITTED/APPROVING/APPROVED/REJECTED/CANCELLED), before_snapshot_json, after_snapshot_json, diff_json, finance_supplement_json`（财务审阶段补录的 `financeAccountCode`/`paymentTermCode`/`partnerCategory`）、`approval_attempt, workflow_request_id, workflow_business_key, workflow_model_version_id, process_instance_id, workflow_start_status, submitted_by, submitted_time, completed_time, version, deleted`；
    3. `md_partner_change_log`（Append-Only 结构化字段级 Diff 审计表）：`id, tenant_id, partner_id, change_request_id, process_instance_id, change_source(DIRECT/WORKFLOW_APPROVAL/BLACKLIST_CMD/SYNC), field_name, old_value, new_value, operator_user_id, operator_name, reason, operated_time`。
  - **新增迁移** `database/changelog/crm/0005-crm-customer-orthogonal-blacklist.yaml` 与 `database/changelog/srm/0004-srm-supplier-orthogonal-blacklist.yaml`：分别为 `crm_customer` 与 `srm_supplier` 增加 `blacklisted TINYINT NOT NULL DEFAULT 0`、`pre_blacklist_status VARCHAR(30)`、`blacklist_reason VARCHAR(500)`、`blacklisted_time DATETIME`（兼容既有 `status='BLACKLISTED'` 历史行回填）。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-master,omni-crm,omni-srm -am test-compile
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-03-S02`。

#### WP-BP-03-S02：在 `omni-workflow` 预置客商两阶段准入审批与敏感变更审批 BPMN 模型
- **前置条件**：`WP-BP-03-S01` `PASSED`。
- **最小前置读取**：`handoff.md`（S01）、[0003-erp-payment-approval.yaml](file:///d:/工作区/Omni-Stack/database/changelog/workflow/0003-erp-payment-approval.yaml)、`docs/workflow.md`。
- **代码级改动**：
  - **新增迁移** `database/changelog/workflow/0006-partner-governance-approval.yaml`（纳入 `db.changelog-workflow.yaml`）与幂等种子 `scripts/sql/seed/workflow-partner-approval.sql`（同步刷新 `database/seed/manifest.yaml`）：
    1. 模型 `partner_onboarding_two_stage`（category=`partner_onboarding`）：节点 1「业务资质审核」→ 排他网关（是否需要财务审，读流程变量 `approvalMode == 'TWO_STAGE'`）→ 节点 2「财务核算审核（补录财务编码/付款条件）」→ 结束；均绑定 `omni:assignment` JSON + `ScopedRoleAssignmentListener`；
    2. 模型 `partner_change_approval`（category=`partner_change`）：敏感字段变更（更名/税号/开票银行）审批流。
  - **补充单测**：`PartnerWorkflowBpmnValidationTest`（用 `BpmnXmlValidator.validate()` 校验两套 BPMN XML 合法且 `model_key` 与 `<process id>` 严格一致）。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-workflow -am test
  ```
- **后置交接**：写 `handoff.md`（记录两套流程模型 `model_key`、`category` 与入参变量契约），解锁 `WP-BP-03-S03`。

#### WP-BP-03-S03：在 `omni-master` 实现租户策略引擎、变更单审批协调器、字段权限与结构化 Diff
- **前置条件**：`WP-BP-03-S02` `PASSED`。
- **最小前置读取**：`handoff.md`（S02）、[WorkflowStartClient.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/client/WorkflowStartClient.java)。
- **代码级改动**：
  - **新增 `MasterWorkflowClient`**（Feign 调 `omni-workflow`，不引入 `omni-common-workflow`！）与 `PartnerWorkflowConsumer`（监听 `workflow-domain-event`，独立消费组 `omni-master-workflow-group`，通过 `md_sync_inbox` 幂等消费 `PARTNER_CHANGE_REQUEST` 完成事件）。
  - **新增 `PartnerPolicyService` & `PartnerPolicyController`**（`/api/master/partner-policies`）：策略 CRUD、按 `(tenantId, businessSegment, roleCode, partnerCategory)` 最精确匹配（精确优先于 `ALL` 通配）。
  - **新增 `PartnerGovernanceService` & `PartnerGovernanceController`**（`/api/master/partner-changes`）：
    1. **提交前完整性校验引擎**：按命中的 `md_partner_policy.required_before_submit_json` 动态校验是否具备启用法人绑定、注册地址、税务开票资料；
    2. **精准重审判定**：用 `PartnerFieldDiffCalculator` 对比前后快照，命中的改动字段若与 `reapproval_trigger_fields_json` 有交集且 `approval_mode != 'EXEMPT'`，自动生成 `md_partner_change_request` 走审批（**原生效主档不回退状态，在途订单不受阻断**）；非敏感字段允许直接生效并写 `md_partner_change_log`；
    3. **独立字段级权限解锁**：修改 `partnerName` 强制要求 `master:partner:rename`、修改 `creditCode`/`taxNo` 强制要求 `master:partner:tax-change`（后端服务层显式校权，不依赖前端置灰）；
    4. **财务审补录与回调合入**：提供 `PUT /api/master/partner-changes/{id}/finance-supplement`（限 `master:partner:finance-approve` 在审批中录入财务编码、客商类型、默认付款条件）；审批 `APPROVED` 回调时同事务原子合入 `md_partner` + `md_partner_legal_entity` + `md_partner_ext_code`，写入 `md_partner_change_log` 逐字段 Diff，并发射 Outbox `master.partner.approved.v1`；
    5. **独立黑名单命令**：`POST /api/master/partners/{id}/blacklist` 与 `/restore-blacklist`（内部客商 `is_internal=1` 且策略开启豁免时拒绝拉黑），仅操作 `blacklisted` 开关，解禁不破坏原 `business_status`。
  - **补充单测**：`PartnerPolicyResolverTest`、`PartnerFieldDiffCalculatorTest`、`PartnerGovernanceWorkflowTest`（覆盖免审/单阶段/两阶段、字段权限拒绝、拉黑与解禁原态保持）。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-master -am test
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-03-S04`。

#### WP-BP-03-S04：对齐 `omni-crm` 与 `omni-srm` 的正交黑名单语义、字段权控与主数据审批联动
- **前置条件**：`WP-BP-03-S03` `PASSED`。
- **最小前置读取**：`handoff.md`（S03）、[CustomerServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-crm/src/main/java/com/omni/crm/service/impl/CustomerServiceImpl.java#L135-L220)、[SupplierServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-srm/src/main/java/com/omni/srm/service/impl/SupplierServiceImpl.java#L430-L530)。
- **代码级改动**：
  - **修改 `omni-crm`**：
    - `CustomerServiceImpl.blacklist()` 记录 `pre_blacklist_status = current.getStatus()`、置 `blacklisted = 1`；`restoreFromBlacklist()` 精准恢复为 `pre_blacklist_status`（空则回退 `ACTIVE`）并清空 `blacklisted = 0`，发同步事件携带 `blacklisted` 布尔位；
    - `CustomerServiceImpl.update()` 若改动 `name` 强制校验权限 `crm:customer:rename`（种子中向 `CRM_ADMIN`/`SUPER_ADMIN` 默认授予），若改动 `creditCode` 校验 `crm:customer:tax-change`。
  - **修改 `omni-srm`**：
    - `SupplierServiceImpl.blacklist()` / `restore()` 同样落盘 `pre_blacklist_status` 与 `blacklisted` 标志，解禁精准还原拉黑前状态（如原为 `SUSPENDED` 则回 `SUSPENDED` 而非强制 `APPROVED`），事件同步 `blacklisted` 标志到 `omni-master`。
  - **补充单测**：`CustomerOrthogonalBlacklistTest`、`SupplierOrthogonalBlacklistTest`。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-crm,omni-srm -am test
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-03-S05`。

#### WP-BP-03-S05：权限迁移 `0048`、更新 `modules.yaml` 并完成 WP-BP-03 单版本原地交付（L2）
- **前置条件**：`WP-BP-03-S04` `PASSED`。
- **最小前置读取**：`handoff.md`（S04）、`database/seed/manifest.yaml`、`scaffold/catalog/modules.yaml`。
- **代码级改动**：
  - **新增迁移** `database/changelog/auth/0048-partner-governance-permissions.yaml`（纳入 `db.changelog-auth.yaml`）：注册 `master:partner:rename`、`master:partner:tax-change`、`master:partner:blacklist`、`master:partner:change:submit`、`master:partner:finance-approve`、`master:policy:list/manage`、`crm:customer:rename`、`crm:customer:tax-change`；刷新 `database/seed/manifest.yaml`。
  - **更新** `scaffold/catalog/modules.yaml`：为 `master` 补充 `optionalModules` 中的 `workflow` 与 `mq.consumers` 中的 `workflow-domain-event`。
  - **执行迁移与单版本原地替换（D2/D3）**：`omni-workflow`、`omni-master`、`omni-crm`、`omni-srm`。
- **L2 WP 总体验收**：
  ```powershell
  docker compose -p omni-stack --profile full run --rm omni-db-migrator
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run build && node --test --experimental-test-isolation=none dist/test/catalog.test.js"
  foreach ($svc in @("omni-workflow","omni-master","omni-crm","omni-srm")) {
    $oldId = docker image inspect "${svc}:latest" --format "{{.Id}}"
    docker compose -p omni-stack --profile full build $svc
    if ($LASTEXITCODE -ne 0) { throw "BUILD_FAILED_$svc" }
    docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build $svc
    if ($LASTEXITCODE -ne 0) { throw "UP_FAILED_$svc" }
    $newId = docker image inspect "${svc}:latest" --format "{{.Id}}"
    $runId = docker inspect "omni-stack-${svc}-1" --format "{{.Image}}"
    if ($newId -ne $runId) { throw "IMAGE_MISMATCH_$svc" }
    if ($oldId -and $oldId -ne $newId) { docker image rm $oldId }
  }
  docker image prune -f
  ```
- **验收标准**：迁移与 4 服务单版本替换全绿；验证“两阶段审批提交 → 资质审通过 → 财务审补录财务编码通过 → 生效主档更新且产生结构化 Diff → 拉黑/解禁还原原业务状态”全通过。
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-05` 前置与 `WP-BP-06` 前置。

---

### WP-BP-04：工商核验 SPI 前置预判重 + 三层继承账期与客户自定义汇率

- **WP 目标与可交付价值**：将企业工商信息联想/核验与跨库预判重前置到建档入口，消灭“建完才发现重名或企业已注销”；同时在 `omni-finance` 落地三层继承付款条件/账期规则、客户自定义汇率导入与应收到期日逾期硬拦截，为 WP-BP-05 统一信控池夯实业财参数底座。
- **公共前置读取（D5）**：
  1. `docs/plans/partner-mdm-upgrade/handoff.md`（WP-BP-02 结论）；
  2. [0006-ar-receipt.yaml](file:///d:/工作区/Omni-Stack/database/changelog/finance/0006-ar-receipt.yaml#L29-L97) 与 [ArServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/service/impl/ArServiceImpl.java#L110-L240)；
  3. [MultiLedgerServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/service/impl/MultiLedgerServiceImpl.java)（核对既有通用外币汇率查询）。

#### WP-BP-04-S01：抽象 `EnterpriseVerifyProvider` SPI 并实现跨库建档预判重接口
- **前置条件**：`WP-BP-02` `PASSED`。
- **最小前置读取**：`handoff.md`（WP-BP-02）、`omni-common-core` SPI 目录结构。
- **代码级改动**：
  - **新增 SPI（`omni-common-core`）**：`com.omni.common.core.partner.EnterpriseVerifyProvider` 接口（`searchSuggestions(String keyword)`、`verifyByCreditCode(String creditCode)`）及不可变记录 `EnterpriseProfile(name, creditCode, legalRepresentative, enterpriseStatus, registeredAddress, domicileType, verifiedAt)`。
  - **新增实现（`omni-master`）**：
    - `MockEnterpriseVerifyProvider`（`@ConditionalOnProperty(prefix="omni.master.enterprise-verify", name="provider", havingValue="mock", matchIfMissing=true)`，用于本地/测试零外网依赖稳定运行）；
    - `HttpEnterpriseVerifyProvider`（`provider=qichacha|tianyancha`，通过配置 URL/AppKey 适配外部工商 API，带 Redis 短期缓存 `md:ent-verify:{creditCode}` TTL 24h 与超时降级）。
  - **新增 `PartnerPreflightController` & `PartnerPreflightServiceImpl`**（`/api/master/partners/enterprise-suggest`、`/verify`、`POST /api/master/partners/preflight-duplicate`）：
    - 建档前按 `name` / `creditCode` / `shortName` 同时检索 `md_partner` 精确/模糊命中与已有来源映射（返回脱敏命中列表与冲突级别 `BLOCK`/`WARN`），前端建档弹窗输入名称或税号时实时调用。
  - **补充单测**：`PartnerPreflightServiceTest`（覆盖 Mock 工商核验、信用代码强阻断、同名警告）。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-common-core,omni-master -am test
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-04-S02`。

#### WP-BP-04-S02：在 `omni-finance` 落表三层继承账期模板、客户自定义汇率与应收 `due_date`
- **前置条件**：`WP-BP-04-S01` `PASSED`。
- **最小前置读取**：`handoff.md`（S01）、[0006-ar-receipt.yaml](file:///d:/工作区/Omni-Stack/database/changelog/finance/0006-ar-receipt.yaml#L29-L97)、`database/changelog/finance/db.changelog-finance.yaml`。
- **代码级改动**：
  - **新增迁移** `database/changelog/finance/0039-payment-term-and-partner-fx.yaml`（纳入 `db.changelog-finance.yaml`）：
    1. `fin_payment_term`（标准付款条件与账期规则模板）：`id, tenant_id, term_code, term_name, settlement_mode(PREPAID/CREDIT), calc_basis(INVOICE_DATE/MONTH_END/STATEMENT_DATE), net_days INT, grace_days INT DEFAULT 0, is_default TINYINT DEFAULT 0, status, version, deleted`，唯一键 `uk_fin_pay_term(tenant_id, term_code)`；预置 `PREPAID`（现结买单，0 天）、`NET30`（票到 30 天）、`EOM30`（月结 30 天）、`NET60`（票到 60 天）；
    2. `fin_partner_settlement_rule`（三层继承账期配置表）：`id, tenant_id, scope_level(ENTITY_DEFAULT/PARTNER_DEFAULT/PARTNER_ENTITY), legal_entity_code, partner_id(0表示全局), payment_term_code, settlement_mode, statement_reviewer_user_id`（账单复核人）、`require_active_contract TINYINT DEFAULT 0`、`overdue_block_enabled TINYINT DEFAULT 1`、`status, version, deleted`，唯一键 `uk_fin_psr(tenant_id, scope_level, legal_entity_code, partner_id)`；
    3. `fin_partner_fx_rate`（客商自定义汇率表）：`id, tenant_id, legal_entity_code, partner_id, from_currency, to_currency, rate DECIMAL(19,6), effective_from DATE, effective_to DATE, status, version, deleted`；
    4. 扩展 `fin_ar_invoice` 与 `fin_ar_balance`：新增 `payment_term_code VARCHAR(32)` 与 `due_date DATE`（以及索引 `idx_fin_ar_balance_overdue(tenant_id, ledger_id, partner_id, status, due_date)`），存量历史行回填 `due_date = invoice_date`。
  - **新增 Entity / Mapper**：`FinPaymentTerm`、`FinPartnerSettlementRule`、`FinPartnerFxRate` 及更新 `FinArInvoice`/`FinArBalance`。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-finance -am test-compile
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-04-S03`。

#### WP-BP-04-S03：实现三层继承解析器、自定义汇率批量导入、应收自动算账期与下单逾期硬拦截
- **前置条件**：`WP-BP-04-S02` `PASSED`。
- **最小前置读取**：`handoff.md`（S02）、[ArServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/service/impl/ArServiceImpl.java#L170-L260)、[SalesOrderServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java#L300-L385)。
- **代码级改动**：
  - **新增服务与控制器（`omni-finance`）**：
    - `PaymentTermResolver`：严格按 **L3 `PARTNER_ENTITY` → L2 `PARTNER_DEFAULT` → L1 `ENTITY_DEFAULT` → 租户默认模板** 三层优先级解析有效付款条件、账单复核人及到期日计算（支持 `INVOICE_DATE + netDays`、`MONTH_END + netDays`）；
    - `PartnerExchangeRateService`：支持客商自定义汇率 CRUD 与**结构化模板批量导入**（校验币种 ISO 4217、正数汇率、时间段不重叠），提供 `resolveEffectiveRate(tenantId, legalEntityCode, partnerId, fromCurrency, toCurrency, bizDate)`（优先客商自定义，未命中回退 `fin_exchange_rate`）；
    - `PaymentTermController`（`/api/finance/payment-terms`、`/api/finance/partner-settlement-rules`）与 `PartnerFxRateController`（`/api/finance/partner-fx-rates`、`POST /import`）；
    - `ArServiceImpl.recordInvoice`：自动调用 `PaymentTermResolver` 计算并写入 `fin_ar_invoice.due_date` 与 `fin_ar_balance.due_date`；
    - 暴露内部接口 `GET /api/internal/finance/ar/overdue-summary`（返回某 `tenantId + legalEntityCode + partnerId` 逾期未清笔数、逾期总金额十进制字符串、最长逾期天数、是否触发拦截）。
  - **修改 `omni-sales`**：
    - 新增 `FinanceInternalClient`（OpenFeign + 内部令牌），在 `SalesOrderServiceImpl.confirmQuote` 中调用逾期检查：对于非 `PREPAID` 买单模式且非 `isInternal` 内部客商、且策略开启 `overdueBlockEnabled` 的客户，存在超宽限期逾期账单时返回 `409 PARTNER_AR_OVERDUE` 并附逾期摘要。
  - **补充单测**：`PaymentTermInheritanceResolverTest`、`PartnerFxRatePriorityTest`、`SalesOrderOverdueGuardTest`。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-finance,omni-sales -am test
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-04-S04`。

#### WP-BP-04-S04：权限迁移 `0049`、更新 `modules.yaml` 并完成 WP-BP-04 原地单版本交付（L2）
- **前置条件**：`WP-BP-04-S03` `PASSED`。
- **最小前置读取**：`handoff.md`（S03）、`database/seed/manifest.yaml`、`scaffold/catalog/modules.yaml`。
- **代码级改动**：
  - **新增迁移** `database/changelog/auth/0049-payment-term-fx-permissions.yaml`（纳入 `db.changelog-auth.yaml`）：注册 `master:partner:preflight`、`finance:payment-term:list/manage`、`finance:partner-fx:list/manage/import`；刷新 `database/seed/manifest.yaml`。
  - **更新** `scaffold/catalog/modules.yaml`：核对 `sales.dependencies` 显式纳入 `finance`（因 `SalesOrderServiceImpl` 新增 `FinanceInternalClient` Feign 强调用，确保 CLI 防漂移门禁 100% 通过）。
  - **执行迁移与单版本原地替换（D2/D3）**：`omni-master`、`omni-finance`、`omni-sales`。
- **L2 WP 总体验收**：
  ```powershell
  docker compose -p omni-stack --profile full run --rm omni-db-migrator
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run build && node --test --experimental-test-isolation=none dist/test/catalog.test.js"
  foreach ($svc in @("omni-master","omni-finance","omni-sales")) {
    $oldId = docker image inspect "${svc}:latest" --format "{{.Id}}"
    docker compose -p omni-stack --profile full build $svc
    if ($LASTEXITCODE -ne 0) { throw "BUILD_FAILED_$svc" }
    docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build $svc
    if ($LASTEXITCODE -ne 0) { throw "UP_FAILED_$svc" }
    $newId = docker image inspect "${svc}:latest" --format "{{.Id}}"
    $runId = docker inspect "omni-stack-${svc}-1" --format "{{.Image}}"
    if ($newId -ne $runId) { throw "IMAGE_MISMATCH_$svc" }
    if ($oldId -and $oldId -ne $newId) { docker image rm $oldId }
  }
  docker image prune -f
  ```
- **验收标准**：迁移与 3 服务替换全绿；工商联想与跨库预判重返回准确命中；三层账期覆盖生效；有逾期未清账单的协议客户确认下单被 `409 PARTNER_AR_OVERDUE` 拦截，而 `PREPAID` 买单客户与内部客商正常放行。
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-05`。

---

### WP-BP-05：统一信控资金池 + Append-Only 精细账本 + 业财全链路闭环与定时对账巡检

- **WP 目标与可交付价值**：打造整个客商体系工程化最深的 **“统一资金池 + 三层精细账本”信控引擎**——支持单法人池、跨法人共享池、关联客商集团共享池；覆盖固定授信、押金、担保、预收充值与 Workflow 审批临时额度；与 `omni-sales` 和 `omni-finance` 完整打通下单冻结、开票 FIFO 占用、红冲精准冲正、核销释放（优先预收）与取消回滚全链路，并配备前后余额快照、分级预警、一键在途重算/池迁移与 XXL-JOB 定时对账巡检。
- **公共前置读取（D5）**：
  1. `docs/plans/partner-mdm-upgrade/handoff.md`（WP-BP-03 与 WP-BP-04 结论）；
  2. [ArServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/service/impl/ArServiceImpl.java#L180-L560)（核对开票、贷项红冲、收款核销的事务边界）；
  3. [SalesOrderServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java#L300-L385) 与 [FulfillmentServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/FulfillmentServiceImpl.java)（核对下单与客户销退动作）；
  4. [SupplierPaymentWorkflowConsumer.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/consumer/SupplierPaymentWorkflowConsumer.java)（核对 Workflow 消费模板）。

#### WP-BP-05-S01：落表信控资金池/不可变流水账本/FIFO 分摊表与临时额度审批 BPMN
- **前置条件**：`WP-BP-03` & `WP-BP-04` `PASSED`。
- **最小前置读取**：`handoff.md`（WP-BP-03、WP-BP-04）、`database/changelog/finance/db.changelog-finance.yaml`。
- **代码级改动**：
  - **新增迁移** `database/changelog/finance/0040-credit-control-engine.yaml`（纳入 `db.changelog-finance.yaml`）：
    1. `fin_credit_pool`（统一资金池）：`id, tenant_id, pool_code, pool_scope(ENTITY_SINGLE/ENTITY_SHARED/GROUP_SHARED), legal_entity_code`（共享池为 `*`）、`partner_id`（群组池为主体或 0）、`partner_group_id`（群组共享时非空）、`currency_code CHAR(3)`、`credit_limit DECIMAL(19,2)`、`deposit_amount DECIMAL(19,2)`、`guarantee_amount DECIMAL(19,2)`、`temp_limit DECIMAL(19,2)`、`temp_limit_expire_time DATETIME`、`prepaid_balance DECIMAL(19,2)`、`frozen_amount DECIMAL(19,2)`、`occupied_amount DECIMAL(19,2)`、`warning_ratio_l1 DECIMAL(5,4) DEFAULT 0.8000`、`warning_ratio_l2 DECIMAL(5,4) DEFAULT 0.9500`、`frozen_flag TINYINT DEFAULT 0`、`status TINYINT DEFAULT 1`、`version INT NOT NULL DEFAULT 0`、`deleted TINYINT NOT NULL DEFAULT 0`；全部金额列加非负 `CHECK` 约束；唯一键 `uk_fin_credit_pool_key(tenant_id, pool_scope, legal_entity_code, partner_id, partner_group_id, currency_code)`；
    2. `fin_credit_limit_request`（额度/临时额度调整审批单）：`request_no, pool_id, adjust_type(CREDIT_LIMIT/TEMP_LIMIT/DEPOSIT/GUARANTEE/RECHARGE), delta_amount, target_amount, expire_time, reason, status(DRAFT/APPROVING/APPROVED/REJECTED/CANCELLED), workflow_request_id, workflow_business_key, process_instance_id, version, deleted`；
    3. `fin_credit_ledger`（**Append-Only 不可变流水账本**）：`id, tenant_id, pool_id, partner_id, legal_entity_code, action_type(FREEZE/UNFREEZE/OCCUPY/CREDIT_NOTE_REVERSE/RECEIPT_RELEASE/RECEIPT_ROLLBACK/RECHARGE/LIMIT_ADJUST/TEMP_EXPIRE/RECON_RESET/MIGRATE), source_type(SALES_ORDER/SALES_RETURN/AR_INVOICE/CREDIT_NOTE/RECEIPT/LIMIT_REQ/ADMIN), source_id, source_no, source_action_id`（唯一幂等键 `uk_fin_credit_ledger_action(tenant_id, source_action_id)`）、`amount DECIMAL(19,2)`、`credit_delta DECIMAL(19,2)`、`prepaid_delta DECIMAL(19,2)`、`frozen_delta DECIMAL(19,2)`、`occupied_delta DECIMAL(19,2)`、`before_snapshot_json JSON NOT NULL`、`after_snapshot_json JSON NOT NULL`、`remark`、`create_time, create_by`；
    4. `fin_credit_invoice_alloc`（开票占用 FIFO 分摊表，支持精准红冲与核销释放）：`id, tenant_id, pool_id, invoice_id, order_id, order_freeze_ledger_id, credit_occupied DECIMAL(19,2), prepaid_occupied DECIMAL(19,2), reversed_credit DECIMAL(19,2), reversed_prepaid DECIMAL(19,2), released_credit DECIMAL(19,2), released_prepaid DECIMAL(19,2), status(OPEN/PARTIAL/SETTLED), version`；
    5. `fin_credit_reconciliation_log`（定时对账巡检账本）：`run_id, pool_id, expected_frozen, actual_frozen, frozen_diff, expected_occupied, actual_occupied, occupied_diff, alert_level(OK/WARN/CRITICAL), detail_json, checked_time`。
  - **新增 Workflow 迁移** `database/changelog/workflow/0007-credit-temp-limit-approval.yaml` 与种子 `scripts/sql/seed/workflow-credit-approval.sql`（刷新 `database/seed/manifest.yaml`）：预置 `credit_temp_limit_approval`（category=`credit_limit`）BPMN 流程模型。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-finance,omni-workflow -am test-compile
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-05-S02`。

#### WP-BP-05-S02：实现 `omni-finance` 核心信控资金池引擎与临时额度 Workflow 审批闭环
- **前置条件**：`WP-BP-05-S01` `PASSED`。
- **最小前置读取**：`handoff.md`（S01）、[SupplierPaymentWorkflowConsumer.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/consumer/SupplierPaymentWorkflowConsumer.java)。
- **代码级改动**：
  - **新增核心服务**（全部在 `omni-finance`，资金池变更统一 `SELECT ... FOR UPDATE` + `version` 乐观锁 + `source_action_id` 幂等重放 + 前后余额快照）：
    1. `CreditPoolResolver`：按 `(tenantId, legalEntityCode, partnerId, currencyCode)` 结合 `md_partner_legal_entity.creditPoolMode` 与 `creditGroupId` 自动路由到唯一的 `fin_credit_pool`（单法人池 / 跨法人共享池 / 集团共享池）；
    2. `CreditControlService` / `CreditControlServiceImpl`：
       - **可用额度计算公式**：`effectiveLimit = creditLimit + depositAmount + guaranteeAmount + (tempLimit 未过期 ? tempLimit : 0)`，`availableAmount = effectiveLimit + prepaidBalance - frozenAmount - occupiedAmount`；
       - `precheck(cmd)`：按策略校验法人绑定、非黑名单、非信控冻结、逾期账单与可用额度（`PREPAID` 且有足额预收或免额策略、以及 `isInternal=1` 内部客商按规则豁免）；
       - `freeze(cmd)` / `unfreeze(cmd)`：支持正负费用净额冻结与部分/全额解冻，写入 `fin_credit_ledger`；
       - `occupyOnInvoice(ledger, invoice, orderId)`：按单号关联在途冻结，释放对应冻结额并按 **FIFO 优先消耗预收充值余额、不足部分占用授信额度** 写入 `fin_credit_invoice_alloc` 与 `fin_credit_ledger`；
       - `reverseOnCreditNote(ledger, creditNote)`：锁定原发票的 `fin_credit_invoice_alloc`，**按原分摊比例精准逆向冲正授信占用与预收占用**，零尾差漂移；
       - `releaseOnReceipt(ledger, receipt, allocations)` / `rollbackOnReceiptCancel(...)`：核销释放占用（优先回补/扣减预收规则与账龄 FIFO），取消收款按原流水精准回滚；
       - `resetInTransitAndMigrate(...)`：提供管理员受权「在途冻结一键重算重置」与「单法人池 → 共享池余额无损迁移」，全过程生成前后快照流水；
       - **分级预警评估**：每次变动后计算使用率 `(frozen + occupied) / effectiveLimit`，跨越 `L1(80%)` / `L2(95%)` / `L3(100%)` 时通过 `ReliableMessageRelay` 显式传 `tenantId` 写 Outbox `finance.credit.alert.v1`。
    3. `CreditLimitRequestServiceImpl` + `CreditLimitWorkflowConsumer`：固定/临时额度调整申请发起 `WorkflowStartClient` 审批；消费 `workflow.process.completed.v1` 自动更新资金池并记账。
    4. **新增控制器**：`CreditControlController`（`/api/finance/credit/**`）与 `InternalCreditControlController`（`/api/internal/finance/credit/{precheck|freeze|unfreeze}`）。
  - **补充单测**：`CreditControlEngineUnitTest`（覆盖并发幂等重放、净额冻结、FIFO 占用、红冲精准冲正、核销释放与回滚、分级预警、集团共享池路由）。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-finance -am test
  ```
- **后置交接**：写 `handoff.md`（记录内部信控端点与可用额度公式契约），解锁 `WP-BP-05-S03`。

#### WP-BP-05-S03：业财全链路原子接入（`omni-sales` 下单/销退冻结解冻 + `omni-finance` 开票/红冲/核销同事务）
- **前置条件**：`WP-BP-05-S02` `PASSED`。
- **最小前置读取**：`handoff.md`（S02）、[SalesOrderServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java#L300-L385)、[FulfillmentServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/FulfillmentServiceImpl.java)、[ArServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/service/impl/ArServiceImpl.java#L180-L560)。
- **代码级改动**：
  - **修改 `omni-sales`**：
    - `FinanceInternalClient` 新增 `precheckAndFreeze` 与 `unfreeze` 方法；
    - `SalesOrderServiceImpl.confirmQuote`：下单确认前同步执行信控预检并冻结订单净额（幂等键 `SO_FREEZE:{orderId}:{confirmRequestId}`；失败直接阻断成单返回 `409 CREDIT_INSUFFICIENT`）；
    - `FulfillmentServiceImpl` 登记客户销退（退货减少净应收）及订单取消时同步调用 `unfreeze` 释放对应在途冻结额（幂等键 `SO_RETURN_UNFREEZE:{fulfillmentId}`）。
    - 新增内部查询接口 `GET /api/internal/sales/orders/open-unbilled-summary`（按 `tenantId + legalEntityCode + partnerId + currencyCode` 汇总已确认未全额开票订单净额，供对账巡检任务核对）。
  - **修改 `omni-finance`**：
    - `ArServiceImpl.recordInvoice`：与 `fin_ar_invoice`/`fin_ar_balance` 插入在**同一本地事务**内调用 `creditControlService.occupyOnInvoice(...)`（未建信控池且策略未强制信控的存量试点客商优雅跳过，保证原 9 月商贸回归零破坏！）；
    - `ArServiceImpl.createCreditNote`：同事务调用 `creditControlService.reverseOnCreditNote(...)`；
    - `ArServiceImpl.recordReceipt` / 取消核销：同事务调用 `creditControlService.releaseOnReceipt(...)` / `rollbackOnReceiptCancel(...)`。
  - **补充单测**：`SalesCreditFreezeIntegrationTest`、`ArCreditLifecycleAtomicityTest`（验证回滚时应收与信控账本同进同退）。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-sales,omni-finance -am test
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-05-S04`。

#### WP-BP-05-S04：实现 XXL-JOB 定时对账巡检与临时额度到期回收任务
- **前置条件**：`WP-BP-05-S03` `PASSED`。
- **最小前置读取**：`handoff.md`（S03）、`docs/scheduling.md`（核对 `@XxlJob` + `@SystemJobMeta` 双注解硬约束）。
- **代码级改动**：
  - **新增任务处理器（`omni-finance`）**：
    1. `CreditReconciliationJobHandler`：声明 `@XxlJob("creditReconciliationJobHandler")` + `@SystemJobMeta(...)`，遍历启用信控池，比对 `omni-sales` 在途未开票金额与 `fin_credit_pool.frozen_amount`、比对本地 `fin_ar_balance(OPEN)` 总额与 `fin_credit_pool.occupied_amount`，落盘 `fin_credit_reconciliation_log`，发现差额时记录 `CRITICAL` 并发射 Outbox 告警；
    2. `CreditTempLimitExpiryJobHandler`：声明 `@XxlJob("creditTempLimitExpiryJobHandler")` + `@SystemJobMeta(...)`，扫描 `temp_limit > 0 AND temp_limit_expire_time <= NOW()` 的池记录，原子清零 `temp_limit` 并写入 `TEMP_EXPIRE` 流水账本（含前后余额快照）。
  - **补充单测**：`CreditReconciliationJobTest`、`CreditTempLimitExpiryJobTest`。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-finance -am test
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-05-S05`。

#### WP-BP-05-S05：权限迁移 `0050`、对齐 `modules.yaml` 并完成 WP-BP-05 原地单版本交付（L2）
- **前置条件**：`WP-BP-05-S04` `PASSED`。
- **最小前置读取**：`handoff.md`（S04）、`database/seed/manifest.yaml`、`scaffold/catalog/modules.yaml`。
- **代码级改动**：
  - **新增迁移** `database/changelog/auth/0050-credit-control-permissions.yaml`（纳入 `db.changelog-auth.yaml`）：注册 `finance:credit:list/manage/recharge/temp-limit/freeze-toggle/reconcile/reset-migrate` 权限并授权财务主管与 `SUPER_ADMIN`；刷新 `database/seed/manifest.yaml`。
  - **更新** `scaffold/catalog/modules.yaml`：在 `finance.xxl.handlers` 登记 `creditReconciliationJobHandler`、`creditTempLimitExpiryJobHandler`，对齐 CLI 防漂移门禁。
  - **执行迁移与单版本原地替换（D2/D3）**：`omni-workflow`、`omni-finance`、`omni-sales`。
- **L2 WP 总体验收**：
  ```powershell
  docker compose -p omni-stack --profile full run --rm omni-db-migrator
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run build && node --test --experimental-test-isolation=none dist/test/catalog.test.js"
  foreach ($svc in @("omni-workflow","omni-finance","omni-sales")) {
    $oldId = docker image inspect "${svc}:latest" --format "{{.Id}}"
    docker compose -p omni-stack --profile full build $svc
    if ($LASTEXITCODE -ne 0) { throw "BUILD_FAILED_$svc" }
    docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build $svc
    if ($LASTEXITCODE -ne 0) { throw "UP_FAILED_$svc" }
    $newId = docker image inspect "${svc}:latest" --format "{{.Id}}"
    $runId = docker inspect "omni-stack-${svc}-1" --format "{{.Image}}"
    if ($newId -ne $runId) { throw "IMAGE_MISMATCH_$svc" }
    if ($oldId -and $oldId -ne $newId) { docker image rm $oldId }
  }
  docker image prune -f
  ```
- **验收标准**：迁移与 3 服务替换全绿；验证全链路「授信+预收建池 → 下单冻结 → 超额被拦 → 临时额度审批放行 → 开票 FIFO 占用 → 红冲按原分摊冲正 → 收款核销释放 → XXL-JOB 对账差异为 0」。
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-06`。

---

### WP-BP-06：企业级客商前端工作台与统一共享组件库（根治前端复制漂移）

- **WP 目标与可交付价值**：一次交付企业级客商完整 UI 工作台（客商主档、审批台、治理策略、集团群组、财务客商账期汇率、信控资金池账本），并强约束通过共享组件 `components/partner/` 实现 `master` / `crm` / `srm` / `finance` 四域零代码复制，彻底杜绝旧版抽屉滞后与 `pageKey` 碰撞问题。
- **公共前置读取（D5）**：
  1. `docs/plans/partner-mdm-upgrade/handoff.md`（WP-BP-03、WP-BP-05 结论）；
  2. [docs/frontend-patterns.md](file:///d:/工作区/Omni-Stack/docs/frontend-patterns.md)、[omni-frontend/src/api/master.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/api/master.ts)、[views/master/partner/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/master/partner/index.vue)；
  3. [omni-frontend/src/constants/menu.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/constants/menu.ts) 与 [omni-frontend/src/router/index.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/router/index.ts)。

#### WP-BP-06-S01：前向菜单权限迁移 `0051`、导航路由注册与四语国际化词条
- **前置条件**：`WP-BP-03` & `WP-BP-05` `PASSED`。
- **最小前置读取**：`handoff.md`（WP-BP-05）、`omni-frontend/src/constants/menu.ts`、`router/index.ts`、`database/changelog/auth/0046-mdm-reference-governance-menus.yaml`。
- **代码级改动**：
  - **新增迁移** `database/changelog/auth/0051-partner-workbench-menus.yaml`（纳入 `db.changelog-auth.yaml`）：
    - `master` 下新增 `MENU`：`master:partner-review`（客商审核台）、`master:partner-policy`（客商治理策略）、`master:partner-group`（关联客商群组）；
    - `finance:ap-ar` 下新增 `MENU`：`finance:partner-finance`（财务客商与账期汇率）、`finance:credit-pool`（客商信控与资金池）；
    - 同步更新种子并刷新 `database/seed/manifest.yaml`。
  - **修改** `omni-frontend/src/constants/menu.ts`、`router/index.ts`（含 `iconMap`）与 `locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`（四语键 100% 同步）。
  - **更新** `scaffold/catalog/modules.yaml`：在 `master.frontend.componentGlobs` 补齐 `omni-frontend/src/components/partner`。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "node --experimental-vm-modules --experimental-strip-types --test tests/navigation/menu-generation.test.ts tests/navigation/erp-menu-ia.test.ts && npm run ui:i18n:parity && npm run ui:i18n:check"
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-06-S02`。

#### WP-BP-06-S02：构建统一客商共享组件库 `src/components/partner/` 与 API 客户端封装
- **前置条件**：`WP-BP-06-S01` `PASSED`。
- **最小前置读取**：`handoff.md`（S01）、[api/master.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/api/master.ts)、[api/finance.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/api/finance.ts)。
- **代码级改动**：
  - **扩展** `omni-frontend/src/api/master.ts`（拆分或导出 `partner-enterprise.ts`）与 `omni-frontend/src/api/finance.ts`（导出 `finance-credit.ts`）：完整覆盖多法人绑定、地址/开票/银行/资质/外码、群组、策略、变更审批、工商核验与预判重、账期、自定义汇率、资金池/流水/对账接口；共享 `ApiResponse`/`PageResult` 仅从 `@/types/api` 导入，所有金额严格用 `string` 类型。
  - **新增唯一共享组件库** `omni-frontend/src/components/partner/`（严格 `<script setup lang="ts">` → `<template>` → `<style scoped lang="scss">` + 中文 JSDoc）：
    1. `PartnerOverviewDrawer.vue`：统一客商 360 抽屉（基础工商与正交三态、绑定法人矩阵、开票/银行/地址/资质/外码维护、所属群组、信控可用额度进度条与逾期提示、字段级 Diff 与审批时间线，所有操作按钮按 `v-permission` 显隐，供 `master`/`crm`/`srm`/`finance` 唯一复用）；
    2. `PartnerCreateWizard.vue`：内置工商联想自动填充、境内外信用代码格式校验、实时跨库预判重阻断/提示、按 `md_partner_policy` 动态高亮提交前必填项；
    3. `PartnerFieldDiffViewer.vue`：结构化变更前后字段高亮比对组件。
  - **新增防分裂单测** `omni-frontend/tests/partner/partner-shared-components.test.ts`：静态断言 `views/finance/partner-finance/index.vue` 与 `views/master/partner/index.vue` 均复用 `PartnerOverviewDrawer.vue`、且全站客商相关列表页的表格持久化 `pageKey` 互不重复。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npx vue-tsc -b --noEmit
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-06-S03`。

#### WP-BP-06-S03：升级 `views/master/` 四大客商主数据治理页面
- **前置条件**：`WP-BP-06-S02` `PASSED`。
- **最小前置读取**：`handoff.md`（S02）、[views/master/partner/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/master/partner/index.vue)。
- **代码级改动**：
  - **重构升级** `views/master/partner/index.vue`（唯一 `pageKey: 'master-partner-list'`）：展示境内外标识、统一社会信用代码、正交三态标签（审核态/运行态/黑名单角标）、内部客商标记、绑定法人数；接入 `PartnerCreateWizard` 与 `PartnerOverviewDrawer`；支持敏感更名/税号修改的权限解锁交互与拉黑/解禁弹窗。
  - **新增** `views/master/partner-review/index.vue`（唯一 `pageKey: 'master-partner-review'`）：展示待审/已审变更单，集成 `PartnerFieldDiffViewer`；支持「财务审核阶段」在线补录财务编码、客商类型、默认付款条件并提交审批。
  - **新增** `views/master/partner-policy/index.vue`（唯一 `pageKey: 'master-partner-policy'`）：可视化配置各租户/业务板块的审批模式（免审/单阶段/两阶段）、提交前必填校验项、敏感重审触发字段清单与内部客商豁免开关。
  - **新增** `views/master/partner-group/index.vue`（唯一 `pageKey: 'master-partner-group'`）：管理集团/关联客商群组与成员绑定关系。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npx vue-tsc -b --noEmit && npm run lint && npm run ui:i18n:check"
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-06-S04`。

#### WP-BP-06-S04：开发财务客商页、信控资金池页，并升级 CRM/SRM 客商交互接入共享组件
- **前置条件**：`WP-BP-06-S03` `PASSED`。
- **最小前置读取**：`handoff.md`（S03）、`views/crm/customer/index.vue`、`views/srm/supplier/index.vue`。
- **代码级改动**：
  - **新增** `views/finance/partner-finance/index.vue`（唯一 `pageKey: 'finance-partner-manage'`）：财务视角客商台账，提供账期模板维护、三层账期规则配置（含账单复核人）、客商自定义汇率查询与批量模板导入、批量客商财务分类治理；点击详情**直接打开共享 `PartnerOverviewDrawer.vue`**（零复制旧抽屉！）。
  - **新增** `views/finance/credit-pool/index.vue`（唯一 `pageKey: 'finance-credit-pool'`）：
    - 资金池总览卡片与明细表（区分单法人/跨法人共享/集团共享池，展示固定授信、押金、担保、临时额度及倒计时、预收净额、下单冻结、开票占用、可用余额与 L1/L2/L3 预警灯）；
    - 额度/临时额度（发 Workflow 审批）、预收充值、信控手动冻结/解冻、一键在途重算与池迁移弹窗；
    - 抽屉内展示 Append-Only 流水账本与「变更前 vs 变更后余额快照对比」+ XXL-JOB 对账巡检差异列表。
  - **升级** `views/crm/customer/index.vue` 与 `views/srm/supplier/index.vue`：建档接入工商核验联想与预判重提示；列表与 360 展示独立黑名单角标与「查看统一客商 360」联动入口；日期选择器统一 `value-format="YYYY-MM-DD HH:mm:ss"`。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npx vue-tsc -b --noEmit && npm run lint && npm run test:unit && npm run ui:i18n:parity && npm run ui:i18n:check"
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-06-S05`。

#### WP-BP-06-S05：执行菜单迁移并原地单版本替换 `omni-frontend`（L2）
- **前置条件**：`WP-BP-06-S04` `PASSED`。
- **最小前置读取**：`handoff.md`（S04）。
- **L2 WP 总体验收**：
  ```powershell
  docker compose -p omni-stack --profile full run --rm omni-db-migrator
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npm run build && npm run lint && npm run test:unit && npm run ui:i18n:parity && npm run ui:i18n:check && npm run typecheck:e2e"
  $oldId = docker image inspect "omni-frontend:latest" --format "{{.Id}}"
  docker compose -p omni-stack --profile full build omni-frontend
  if ($LASTEXITCODE -ne 0) { throw "BUILD_FAILED_omni-frontend" }
  docker compose -p omni-stack --profile full up -d --no-deps --force-recreate --no-build omni-frontend
  if ($LASTEXITCODE -ne 0) { throw "UP_FAILED_omni-frontend" }
  $newId = docker image inspect "omni-frontend:latest" --format "{{.Id}}"
  $runId = docker inspect "omni-stack-omni-frontend-1" --format "{{.Image}}"
  if ($newId -ne $runId) { throw "IMAGE_MISMATCH_omni-frontend" }
  if ($oldId -and $oldId -ne $newId) { docker image rm $oldId }
  docker image prune -f
  ```
- **验收标准**：前端 6 门禁全绿（含 `partner-shared-components.test.ts`）；浏览器逐页打开 6 个新增/升级页面与 `PartnerOverviewDrawer`，Console 0 报错、Network 0 4xx/5xx。
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-07`。

---

### WP-BP-07：可观测性加固、数据权限安全审计与全局 L3 端到端终验

- **WP 目标与可交付价值**：补齐主数据同步与信控引擎的 Micrometer 监控指标、完成跨租户/行级权限/并发信控安全回归，并执行全仓 L3 一次性终验与 Docker 单版本卫生签收。
- **公共前置读取（D5）**：`docs/plans/partner-mdm-upgrade/progress.md`、`handoff.md`（确认 WP-BP-01 ~ WP-BP-06 全部 `PASSED`）、[docs/observability.md](file:///d:/工作区/Omni-Stack/docs/observability.md)。

#### WP-BP-07-S01：可观测性指标、安全越权/并发信控回归测试与领域契约文档更新
- **前置条件**：`WP-BP-06` `PASSED`。
- **最小前置读取**：`handoff.md`（WP-BP-06）、`docs/observability.md`。
- **代码级改动**：
  - **新增 Micrometer 指标（固定低基数标签，严禁把客户 ID/单号放进标签）**：
    - `omni-master`：`omni_master_partner_sync_total{domain,action}`、`omni_master_partner_review_pending`、`omni_master_partner_change_total{mode,result}`；
    - `omni-finance`：`omni_finance_credit_op_total{action,result}`、`omni_finance_credit_alert_total{level}`、`omni_finance_credit_reconcile_diff_count`。
  - **数据权限与并发安全回归**：
    - 全面核查 CRM/SRM/Master/Finance 全部新增查询与导入/导出端点，确保 CRM/SRM 全部走 `@ServiceDataScope` + PII 脱敏、Master/Finance 全部强租户隔离 + 功能权限校验，补写 `PartnerCrossTenantSecurityTest` 与 `CreditPoolConcurrencyLockTest`；
  - **更新领域事实文档**（不改 `docs/wiki/**`）：同步 `docs/master.md`、`docs/crm.md`、`docs/srm.md`、`docs/design/partner-mdm-architecture.md` 的表清单与 API 索引。
  - 原地替换有指标改动的 `omni-master`、`omni-finance`。
- **L1 局部验收**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-master,omni-finance,omni-crm,omni-srm -am test
  ```
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-07-S02`。

#### WP-BP-07-S02：全仓 L3 自动化构建与测试终检（后端 Reactor + 前端 6 门禁 + CLI 全测）
- **前置条件**：`WP-BP-07-S01` `PASSED`。
- **最小前置读取**：`handoff.md`（S01）。
- **L3 验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw clean install
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npm run build && npm run lint && npm run test:unit && npm run ui:i18n:parity && npm run ui:i18n:check && npm run typecheck:e2e"
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm test
  ```
- **验收标准**：全 Maven Reactor 编译与单测 `0` 失败、前端 6 门禁全绿、CLI 防漂移与目录校验全绿。
- **后置交接**：写 `handoff.md`，解锁 `WP-BP-07-S03`。

#### WP-BP-07-S03：7 条企业级端到端闭环实测 + 全容器单版本卫生审计 + D7/D8 终检
- **前置条件**：`WP-BP-07-S02` `PASSED`。
- **验收标准**：
  1. **7 条端到端业务闭环全绿**（本地 Docker 浏览器与网关真实令牌实测）：
     - (1) 工商核验联想 + 跨库预判重成功拦截重复信用代码；
     - (2) CRM 线索转客户自动同步 `omni-master` 且按信用代码精准归并，客商更名走 `master:partner:rename` + 两阶段 Flowable 审批（财务审补录财务编码/付款条件）并生成结构化字段 Diff；
     - (3) 新增我方法人自动生成双角色 `INT-*` 内部客商，且对黑名单与信控按策略豁免；
     - (4) 客商×法人绑定控制下单准入，拉黑实时阻断下单，解禁精准还原拉黑前 `business_status`；
     - (5) 三层继承账期生效 + 自定义汇率优先财务通用汇率 + 逾期账单拦截协议客户下单（买单客户豁免）；
     - (6) 统一信控资金池（含临时额度审批、集团共享池）跑通「下单净额冻结 → 开票 FIFO 占用 → 贷项红冲按原分摊冲正 → 收款核销释放（优先预收） → 取消核销回滚」，前后余额快照完全一致；
     - (7) 触发 `creditReconciliationJobHandler` 巡检差异为 `0`，Prometheus `/actuator/prometheus` 暴露新增指标。
  2. **Docker 单版本卫生审计（D2/D3）**：全部受影响服务仅存在 **1 个 `:latest` 镜像**且运行容器 Image ID 严格等于 `:latest`，`0` 悬空镜像、`0` 残留工具容器。
  3. **D7/D8 终检**：`docs/wiki/**` `0` 改动，`progress.md` 全部 7 个 WP / 31 个 Step 状态为 `PASSED`。
- **L3 终检脚本**：
  ```powershell
  foreach ($svc in @("omni-master","omni-crm","omni-srm","omni-procurement","omni-sales","omni-finance","omni-workflow","omni-frontend")) {
    $imgs = @(docker images $svc --format "{{.Repository}}:{{.Tag}} {{.ID}}")
    $latestId = docker image inspect "${svc}:latest" --format "{{.Id}}"
    $runId = docker inspect "omni-stack-${svc}-1" --format "{{.Image}}"
    Write-Output "$svc | imageCount=$($imgs.Count) | match=$($latestId -eq $runId)"
    if ($imgs.Count -ne 1 -or $latestId -ne $runId) { throw "SINGLE_VERSION_VIOLATION_$svc" }
  }
  docker images -f "dangling=true" -q
  docker ps -a --filter "label=com.docker.compose.project=omni-stack-tools" --format "{{.Names}}"
  ```
- **后置交接**：写 `handoff.md` 终版签收结论，关闭 `BP-MDM-2026`。

---

## 五、风险矩阵（纯前向修复，零回退设计）

| 风险 | 触发场景 | 前向缓解与修复策略（改代码 → Docker 重建 → 原地以旧换新） |
| --- | --- | --- |
| **R1 存量试点数据缺法人绑定或信控池导致原 ERP 回归受阻** | WP-BP-02/05 上线后，既有商贸/制造试点用例中客商未建 `md_partner_legal_entity` 或 `fin_credit_pool` | `0006` 迁移自动为存量启用 `md_partner` 回填 `LE-PILOT-01` 默认 `ACTIVE` 绑定；`md_partner_policy` 默认按策略决定是否启用强信控（未建池且策略未强启时安全放行），确保原 9 月商贸与全量单测零破坏。 |
| **R2 `omni-sales` 新增对 `omni-finance` Feign 强调用触发 CLI 拓扑校验失败** | WP-BP-04/05 新增 `FinanceInternalClient` 后 `catalog.test.ts` 报错 | 在 `scaffold/catalog/modules.yaml` 核对 `finance` 与 `sales` 拓扑顺序（确保被依赖者前置）并显式登记依赖，同一 Step 跑通 `catalog.test.js`。 |
| **R3 `crm` / `supply-chain` 轻量预设被 `master` 或 `workflow` 强耦合破坏** | 用户用 CLI 生成仅含 `crm` 的轻量工程 | `omni-crm` 调用 `omni-master`/`omni-workflow` 一律通过 `@ConditionalOnProperty` 或可选客户端实现，`modules.yaml` 保持 `crm.optionalModules: [rocketmq, xxl-job, master, workflow]`，独立预设保持免审自治。 |
| **R4 并发下单或同时开票/核销导致资金池余额竞态** | 同一共享池高并发冻结、占用、核销 | 全部信控写操作强制 `SELECT ... FOR UPDATE` 锁定 `fin_credit_pool` 行 + `version` 乐观锁 + `fin_credit_ledger.source_action_id` 唯一索引三重守卫，冲突返回 `409` 由原动作键幂等重试。 |
| **R5 权限种子迁移更新遗漏 `manifest.yaml` 校验和** | WP-BP-02/03/04/05/06 新增权限或 BPMN 种子后 `omni-db-migrator` 校验失败 | 每个含权限/种子变动的 Step 内强制同步刷新 `database/seed/manifest.yaml` SHA-256 与行数断言，并在当个 WP 的 L2 `omni-db-migrator` 即时验证通过。 |

---

## 六、刻意不做的事（D8 锁定边界）

1. **不删除 `crm_customer` 与 `srm_supplier` 做单库物理合表**：保留微服务 Schema 自治、`@ServiceDataScope` 销售/采购行级隔离及轻量预设独立性，坚持 Hub-and-Spoke + SAP BP 三层视图。
2. **不在 `omni-master` / `omni-crm` / `omni-finance` 嵌入 Flowable 引擎**：所有审批运行时严格收口在 `omni-workflow`，跨服务仅走内部 Feign + Outbox 完成事件。
3. **不接入物流行业专有第三方接口（如航司 IATA/CASS、凯亚评级、Oracle EBS SOAP）**：通过 `md_partner_ext_code`、`md_partner_policy`、`EnterpriseVerifyProvider` SPI 留足企业级标准扩展点，保持平台通用性，不写死单一行业外部协议。
4. **不引入独立外部合同微服务或物流舱位票证模块**：在 `md_partner_legal_entity` / `fin_partner_settlement_rule` 预留有效主协议校验钩子（`require_active_contract`），完整合同管理系统归属后续独立规划。
5. **不修改 `docs/wiki/**` 任何正文（D7）**，不设计任何双版本并存、蓝绿部署或镜像回退机制（D3）。
6. **不越界修改计划外模块（如 `omni-hr`、`omni-manufacturing`、`omni-project`、`omni-asset`）**，确认后严格按 7 个 WP / 31 个 Step 顺序推进。
