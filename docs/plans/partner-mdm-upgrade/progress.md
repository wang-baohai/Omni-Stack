# 企业级客商主数据与业财信控一体化重构进度账本（BP-MDM-2026）

> **计划文档**：[plan.md](plan.md)  
> **交接记录**：[handoff.md](handoff.md)  
> **状态取值**：`PENDING` / `IN_PROGRESS` / `PASSED` / `BLOCKED`

| ID | 名称 | 状态 | 更新时间 | 简要结论 |
| --- | --- | --- | --- | --- |
| WP-BP-01 | 架构建账与 P0 同步链路 5 处现网断层止血 | PASSED | 2026-12-19 | 返修复验通过：CRM 删除引用校验 fail-closed、`MasterPartnerReferenceChecker` 可选下游隔离、同步内核 `SUSPENDED`/空白规范化与三态事件对齐、`activeReferenceCountByPartner` 修正 |
| WP-BP-01-S01 | 落盘架构真相文档与交接账本 | PASSED | 2026-12-19 | 返修复验通过：`docs/design/partner-mdm-architecture.md` 已修复重复章节号并同步 Option A 预收口径、`@ServiceDataScope`、收款取消回滚、专职审批角色及实际 DDL/API 契约 |
| WP-BP-01-S02 | 修补 `omni-crm` 与 `omni-srm` 事件发布缺口及 CRM 信用代码判重守卫 | PASSED | 2026-12-19 | 返修复验通过：SRM `resume()` 补发同步事件、CRM `creditCode` 掩码独立实现、前向迁移 `crm/0006` 规范化空白守卫 |
| WP-BP-01-S03 | 升级 `omni-master` 同步内核（信用代码优先归并、已映射更新传导、独立 MQ 消费组与 Outbox 装配） | PASSED | 2026-12-19 | 返修复验通过：补齐 `SUSPENDED` 同步与三态事件、`CONSUME_FROM_FIRST_OFFSET`、`compose.apps.yaml` 补齐 `OMNI_MQLOG_RELAY_*` |
| WP-BP-01-S04 | 补齐下单复核与删除引用防线、同步 `modules.yaml` 并完成 WP-BP-01 原地单版本交付（L2） | PASSED | 2026-12-19 | 返修复验通过：CRM/Master 删除引用防线 fail-closed、`modules.yaml` 校验 10/10 通过、单版本原地重建并复验 |
| WP-BP-02 | 企业级客商三层核心模型（多法人绑定 + 内部客商同步 + 公共子资源底座） | PASSED | 2026-12-19 | 返修复验通过：`master:pii:view` 脱敏落地、内部客商双向同步与停用过滤、`LegalEntityServiceImpl` 空安全、群组多跳成环拦截（实测 409）、采购 RFQ/PO 接入、`@ServiceDataScope` 与 `/by-partner/{partnerId}` 路由补齐 |
| WP-BP-02-S01 | 新增 `omni-master` 企业级客商表结构迁移 `0006` 与 Entity/Mapper 层 | PASSED | 2026-12-19 | 返修复验通过：前向迁移 `master/0008-md-partner-hardening.yaml` 补齐默认税档唯一守卫、群组/策略/变更单约束与索引，Liquibase 全量通过 |
| WP-BP-02-S02 | 拆分 `omni-master` 核心 Service 边界并实现“法人变更自动同步内部客商” | PASSED | 2026-12-19 | 返修复验通过：`LegalEntityServiceImpl` 本位币空安全与 `MasterSystemScope`、群组多跳成环拦截、税档/地址/银行默认过滤（`omni-master` 58/58 单测全绿） |
| WP-BP-02-S03 | 暴露 `omni-master` 企业级客商外部 REST API 与内部契约接口 | PASSED | 2026-12-19 | 返修复验通过：`master:pii:view` 按权脱敏（实测 `9133****9A5E` vs 明文）、`MasterDataPermissionHandler` + `MasterLegalEntityScopeAspect` 实测行级与法人双重隔离、`PartnerGroupController` 补齐 `/by-partner/{partnerId}` |
| WP-BP-02-S04 | 下游 `omni-sales` / `omni-procurement` / `omni-finance` 接入法人绑定视图与公共税务/银行快照 | PASSED | 2026-12-19 | 返修复验通过：清除 `omni-procurement`/`omni-srm` 全部 7 处 Feign 嵌套 `@Configuration` 污染、RFQ fail-closed 503、PO 接入与 `confirmQuote` 法人校验（`omni-procurement` 218/218 通过） |
| WP-BP-02-S05 | 权限种子迁移 `0047` 与 WP-BP-02 原地单版本交付（L2） | PASSED | 2026-12-19 | 返修复验通过：`auth/0052` + `database/seed/manifest.yaml` `1.0.22-partner-mdm-hardening` 全量 74/74 种子断言 0 覆盖通过 |
| WP-BP-03 | 正交三态治理、租户可配置客商策略、Workflow 两阶段审批与字段级 Diff | PASSED | 2026-12-19 | 返修复验通过：封堵 3 种治理绕过、修复 `chk_md_change_source` 财务补录审计约束、补齐 BPMN 驳回网关/`<completionCondition>` 与专职审批角色，两段准入通过/驳回 E2E 实测通过 |
| WP-BP-03-S01 | 新增客商治理表结构迁移（`md_partner_policy` / 变更草稿单 / 字段 Diff）与 CRM/SRM 正交黑名单列 | PASSED | 2026-12-19 | 返修复验通过：前向迁移 `master/0008` 加固变更单与策略守卫，实测迁移 0 错误 |
| WP-BP-03-S02 | 在 `omni-workflow` 预置客商两阶段准入审批与敏感变更审批 BPMN 模型 | PASSED | 2026-12-19 | 返修复验通过：`workflow/0010` + `auth/0052` 预置 `PARTNER_QUALIFICATION_APPROVER`/`PARTNER_FINANCE_APPROVER`/`CREDIT_LIMIT_APPROVER` 与 v2 BPMN（含驳回网关、`<completionCondition>`、`partnerApprovalMode`），自动发布生效 |
| WP-BP-03-S03 | 在 `omni-master` 实现租户策略引擎、变更单审批协调器、字段权限与结构化 Diff | PASSED | 2026-12-19 | 返修复验通过：持久化分类策略解析防篡改、`master:partner:tax-change` 权限校验、修复财务补录写 `WORKFLOW_APPROVAL` 变更日志、`MasterSystemScope` 回调落地（实测两段审批 `APPROVED` + 3 条 Diff 与 `REJECTED` 闭环） |
| WP-BP-03-S04 | 对齐 `omni-crm` 与 `omni-srm` 的正交黑名单语义、字段权控与主数据审批联动 | PASSED | 2026-12-19 | 返修复验通过：CRM/SRM/Master 正交黑名单及恢复原态、SRM `APPROVED→SUSPENDED→APPROVED→BLACKLISTED→APPROVED` 实测闭环 |
| WP-BP-03-S05 | 权限迁移 `0048`、更新 `modules.yaml` 并完成 WP-BP-03 单版本原地交付（L2） | PASSED | 2026-12-19 | 返修复验通过：`modules.yaml` 补齐全部 `seedSourceIds` 与 `provisioningSeedIds`，`omni-db-migrator` 74/74 种子校验通过 |
| WP-BP-04 | 工商核验 SPI 前置预判重 + 三层继承账期与客户自定义汇率 | PASSED | 2026-12-19 | 返修复验通过：修复 `MockEnterpriseVerifyProvider` `@ConditionalOnExpression` 互斥注册、`HttpEnterpriseVerifyProvider` 共享客户端/SSRF 防护、LIKE 转义、L2 规则与汇率解析、预判重 `BLOCK` 实测通过 |
| WP-BP-04-S01 | 抽象 `EnterpriseVerifyProvider` SPI 并实现跨库建档预判重接口 | PASSED | 2026-12-19 | 返修复验通过：`enterprise-suggest`（3 条）、`verify`（18 位合法 USCC）与 `preflight-duplicate`（`BLOCK` 命中）实测通过 |
| WP-BP-04-S02 | 在 `omni-finance` 落表三层继承账期模板、客户自定义汇率与应收 `due_date` | PASSED | 2026-12-19 | 返修复验通过：前向迁移 `finance/0042-credit-and-payment-term-hardening.yaml` 补齐守卫与索引，迁移通过 |
| WP-BP-04-S03 | 实现三层继承解析器、自定义汇率批量导入、应收自动算账期与下单逾期硬拦截 | PASSED | 2026-12-19 | 返修复验通过：L2 `PARTNER_DEFAULT` 放开、`resolveEffectiveRate` 接入多账簿与应收、`STATEMENT_DATE` 修正、逾期拦截与单测全绿 |
| WP-BP-04-S04 | 权限迁移 `0049`、更新 `modules.yaml` 并完成全链路 L2 交付 | PASSED | 2026-12-19 | 返修复验通过：权限与 `modules.yaml` 对齐、74/74 种子断言通过 |
| WP-BP-05 | 统一信控资金池 + Append-Only 精细账本 + 业财全链路闭环与定时对账巡检 | PASSED | 2026-12-19 | 返修复验通过：按 Option A 实现预收信控缓冲口径、补齐 `POST /api/finance/ar/receipt/{id}/cancel` 与 `rollbackOnReceiptCancel`（`RECEIPT_ROLLBACK`）、移除 `deliver()` 误解冻、补齐 `FinanceDataPermissionHandler` + `FinanceLegalEntityScopeAspect`、XXL-JOB `16`/`17` 现网 `handle_code=200` |
| WP-BP-05-S01 | 落表信控资金池/不可变流水账本/FIFO 分摊表与临时额度审批 BPMN | PASSED | 2026-12-19 | 返修复验通过：`finance/0042` + `workflow/0010` 补齐 `fin_credit_invoice_alloc.prepaid_occupied`、收款取消字段与 `CREDIT_LIMIT_APPROVER` v2 BPMN |
| WP-BP-05-S02 | 实现 `omni-finance` 核心信控资金池引擎与临时额度 Workflow 审批闭环 | PASSED | 2026-12-19 | 返修复验通过：Option A 预收占用/返还/按比例红冲与 `rollbackOnReceiptCancel`、并发悲观锁与幂等、集团共享池与 `@ServiceDataScope` 法人隔离单测与实测全通过 |
| WP-BP-05-S03 | 业财全链路原子接入（`omni-sales` 下单/销退冻结解冻 + `omni-finance` 开票/红冲/核销同事务） | PASSED | 2026-12-19 | 返修复验通过：移除 `FulfillmentServiceImpl.deliver()` 误调解冻、仅 `returnGoods()` 销退解冻、AR 开票/收款/取消收款/贷项全链路在真实 Docker 栈按分精确闭环 |
| WP-BP-05-S04 | 实现 XXL-JOB 定时对账巡检与临时额度到期回收任务 | PASSED | 2026-12-19 | 返修复验通过：`FinanceSystemScope` 逐租户扫描执行，现网手动触发 `job_id=16`（`creditReconciliationJobHandler`）与 `job_id=17`（`creditTempLimitExpiryJobHandler`）均 `trigger_code=200, handle_code=200` |
| WP-BP-05-S05 | 权限迁移 `0050`、对齐 `modules.yaml` 并完成 WP-BP-05 原地单版本交付（L2） | PASSED | 2026-12-19 | 返修复验通过：`auth/0052` 注册 `finance:receipt:cancel`、`auth-finance-permission-catalog` 75 行校验通过、单版本替换完成 |
| WP-BP-06 | 企业级客商前端工作台与统一共享组件库（根治前端复制漂移） | PASSED | 2026-12-19 | 返修复验通过：修复 3 个共享组件与 10 个相关页面、`i18n-hardcoded-baseline.json` 清零（`0/0`）、前端 6 门禁全绿、Playwright 10/10 路由 0 Console/Page/HTTP 错误 |
| WP-BP-06-S01 | 前向菜单权限迁移 `0051`、导航路由注册与四语国际化词条 | PASSED | 2026-12-19 | 返修复验通过：四语新增 `partnerMdm`/`financeCredit` 共 3675 键 100% parity、`modules.yaml` 登记 `i18nPrefixes`、`ui:i18n:check` `0/0` |
| WP-BP-06-S02 | 构建统一客商共享组件库 `src/components/partner/` 与 API 客户端封装 | PASSED | 2026-12-19 | 返修复验通过：`EntityId = string \| number` 与金额字符串类型、`PartnerCreateWizard`/`PartnerFieldDiffViewer`/`PartnerOverviewDrawer` 重写并在 Playwright 中实测打开无报错 |
| WP-BP-06-S03 | 升级 `views/master/` 四大客商主数据治理页面 | PASSED | 2026-12-19 | 返修复验通过：4 页功能与编辑/加角色/路由查询补齐，Playwright 实测 0 错误 |
| WP-BP-06-S04 | 开发财务客商页、信控资金池页，并升级 CRM/SRM 客商交互接入共享组件 | PASSED | 2026-12-19 | 返修复验通过：`partner-finance`/`credit-pool`/`ar`（含收款取消回滚）/`crm/customer`/`srm/supplier`/`sales/quote`（稳定报价级 `confirmRequestId`）全量升级并经 Playwright 实测 0 错误 |
| WP-BP-06-S05 | 执行菜单迁移并原地单版本替换 `omni-frontend`（L2） | PASSED | 2026-12-19 | 返修复验通过：`omni-frontend:latest`（`8e18438cd1d3`）单版本替换，6 门禁 + Playwright 10/10 路由全绿 |
| WP-BP-07 | 可观测性加固、数据权限安全审计与全局 L3 终验 | PASSED | 2026-12-19 | 返修复验通过：Prometheus 指标暴露、`@ServiceDataScope` 实测隔离、`docs-review-queue`/`docs-quality` 0 错、7 场景 E2E + 10 路由 Playwright + XXL-JOB + D3/D7/D8 全部实测通过 |
| WP-BP-07-S01 | 可观测性指标、安全越权/并发信控回归测试与领域契约文档更新 | PASSED | 2026-12-19 | 返修复验通过：同步 `partner-mdm-architecture.md` 与 `crm`/`srm`/`master`/`finance`/`sales` 主文档及 15 份四语译文，`docs-review-queue --check` 435/435 通过、`docs-quality --scope=i18n` 0 错 |
| WP-BP-07-S02 | 全仓 L3 自动化构建与测试终检（后端 Reactor + 前端 6 门禁 + CLI 全测） | PASSED | 2026-12-19 | 返修复验通过：全仓 Maven Reactor + `omni-db-migrator` 编译单测 0 失败、前端 6 门禁（317/317 单测、`0/0` i18n 基线、0 lint 错）、CLI `catalog.test.js` 8/8 + `compose.test.js` 2/2 全绿 |
| WP-BP-07-S03 | 7 条企业级端到端闭环实测 + 全容器单版本卫生审计 + D7/D8 终检 | PASSED | 2026-12-19 | 返修复验通过：真实 Gateway 7 场景 E2E 全绿（`API=0`）+ Playwright 10/10 路由 0 错（`UI=0`）+ XXL-JOB `16`/`17` `handle_code=200` + D3 9/9 单版本卫生 + 9 容器 0 业务 ERROR + D7/D8 0 越界 + 测试数据清零 |
