# 财务服务（omni-finance）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-finance` / HTTP `8110`（内部治理 `19910`） |
| Java 包 / API 前缀 | `com.omni.finance` / `/api/finance` |
| 数据库 / 租户表前缀 | `omni_finance` / `fin_`（`sys_mq_message` 不受租户拦截） |
| 必选依赖 | `platform`, `auth`, `base`, `master`, `workflow` |
| MQ 能力 | 消费来自采购、库存、销售、制造、项目、人力的业务过账事件，生产税务配置发布与财务闭环事件 |
| 审计与安全 | 写端点声明 `@PreAuthorize` + `@OperLog`；接入 `XssConfigProvider` SPI；租户与账簿隔离 |

## 2. 核心领域模型与业财不变量

- **多账簿与基础参照数据**：`fin_ledger`、`fin_account`（`AccountController`：`/api/finance/accounts`）、`fin_exchange_rate`（`MultiLedgerController`：`/api/finance/multibook/rates`）、`fin_tax_configuration`（`TaxConfigurationController`：`/api/finance/tax/configurations`）。
- **不可变凭证与反向冲销**：`fin_voucher` 与 `fin_voucher_line` 强制借贷平衡（`totalDebit == totalCredit`），已过账凭证严禁直接修改或物理删除，纠错只能通过 `/api/finance/voucher/{id}/reverse` 生成红字冲销凭证。
- **单据驱动自动过账与异常重放**：各业务域事件按过账规则版本与幂等键 `sourceActionId` 自动生成凭证；校验失败或锁期迟到事件进入 `fin_posting_exception` 异常队列，支持排查后幂等重放。
- **三单匹配、往来结算与银行对账**：采购发票三单匹配（零容差差异拦截与核准重配）、供应商付款（接入 Flowable 审批）、客户应收台账与回款核销、银行回单导入与现金流水自动/手工匹配、外部税务回执对账。
- **盘点差异核算与月结关账**：盘点差异先入暂挂子账并经审批重分类；月结前执行子账与总账自动对账、未清项阻塞检查，关账后生成不可变快照、试算平衡与三大财务报表并锁定期间。

## 3. 权限与前端页面入口

- 权限根：`finance`（顶层概览 `finance:overview`），下设 3 个二级分组目录与 16 个独立业务页，共 17 个菜单页面（含概览）：
  - **总账与核算（`finance:gl`）**：`finance:voucher`、`finance:exception`、`finance:closing`、`finance:stocktake`、`finance:account`（`finance:account:list` / `finance:account:manage`）。
  - **往来与结算（`finance:ap-ar`）**：`finance:partner-finance`、`finance:credit-pool`、`finance:invoice-match`、`finance:supplier-payment`、`finance:ar`、`finance:payroll-payment`、`finance:project-finance`。
  - **资金与税务（`finance:treasury-tax`）**：`finance:bank-statement`、`finance:tax-receipt`、`finance:exchange-rate`、`finance:tax-config`。
- 财务客商（`finance:partner-finance`）复用统一 `PartnerOverviewDrawer` 查看主数据与财务补充，账期规则、客商汇率和信用池入口分工见 §5；`finance:ar` 提供应收与收款双页签，收款取消属于独立权限与失败恢复流程。菜单以 [menu.ts](../omni-frontend/src/constants/menu.ts) 与 [router/index.ts](../omni-frontend/src/router/index.ts) 为准。

## 4. 关联文档

- 通用规范见 [后端模式](backend-patterns.md)、[API 契约](api-contract.md)、[工作流引擎](workflow.md) 与 [客商主数据与业财信控架构](design/partner-mdm-architecture.md)。

## 5. BP-MDM-2026 客商账期、自定义汇率与信控资金池

- **财务参数底座**：新增 `fin_payment_term`（付款条件模板）、`fin_partner_settlement_rule`（`ENTITY_DEFAULT` → `PARTNER_DEFAULT` → `PARTNER_ENTITY` 三层继承结算规则）与 `fin_partner_fx_rate`（客商自定义汇率，优先于通用 `fin_exchange_rate`）；`fin_ar_invoice` / `fin_ar_balance` 增加 `payment_term_code` 与 `due_date`。
- **信控引擎与方案 A 预收缓冲口径**：新增 `fin_credit_pool`、`fin_credit_limit_request`、`fin_credit_ledger`（Append-Only 流水，唯一幂等键 `source_action_id`）、`fin_credit_invoice_alloc` 与 `fin_credit_reconciliation_log`。`prepaid_balance` 仅作信控可用额缓冲，不抵扣 `fin_ar_balance.outstanding_amount`；开票占用时优先冻结/扣减预收并记录 `prepaid_occupied`，收款核销按比例还原预收，红冲按比例逆向冲正。
- **收款取消回滚**：新增 `POST /api/finance/ar/receipt/{id}/cancel`（权限 `finance:receipt:cancel`）与 `GET /api/finance/ar/receipts`，在同一本地事务回滚 AR 核销、触发 `CreditControlService.rollbackOnReceiptCancel`（写入 `RECEIPT_ROLLBACK` 流水，预收不足返回 409）并冲销总账凭证。
- **行级与法人数据权限**：启用 `omni.service.data-scope.enabled: true`，由 `FinanceDataPermissionHandler` + `FinanceLegalEntityScopeAspect` 对 `fin_credit_pool`、`fin_credit_ledger`、`fin_credit_limit_request`、`fin_credit_reconciliation_log`、`fin_partner_settlement_rule`、`fin_partner_fx_rate` 实施过滤。信控资金池、流水、额度申请及对账日志按已授权法人加共享池 `*`；额度申请另叠加上报人/组织范围，对账日志经资金池归属继承。账期规则与客商汇率仅按已授权法人过滤（客商汇率不开放 `*`）；账期规则对受限用户只读开放租户级 `PARTNER_DEFAULT`（法人编码为空），其维护只允许全量/租户范围或目标法人已授权，否则 403。付款条件模板和规则的查询/维护、客商汇率查询/维护/导入均由控制器 `@PreAuthorize` 和服务入口 `@ServiceDataScope`（`finance:payment-term:list`、`finance:payment-term:manage`、`finance:partner-fx:list`、`finance:partner-fx:manage`、`finance:partner-fx:import`）解析权限。内部开票与逾期账期解析、过账折算取数经 `FinanceSystemScope` 显式切换为系统范围并在 `finally` 恢复快照，不继承操作者的参数维护范围；上述六表并非对所有其他财务表或入口的兜底。
- **定时巡检与审批**：XXL-JOB 任务 `creditReconciliationJobHandler`（跨租户对账巡检）与 `creditTempLimitExpiryJobHandler`（临时额度到期回收）；额度调整申请经 `omni-workflow` `credit_limit` 流程由 `CREDIT_LIMIT_APPROVER` 角色审批。
