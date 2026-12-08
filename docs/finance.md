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

## 3. 权限与前端三分组入口

- 权限根：`finance`（顶层概览 `finance:overview`），下设 3 个二级分组目录与 14 个独立业务页：
  - **总账与核算（`finance:gl`）**：`finance:voucher`、`finance:exception`、`finance:closing`、`finance:stocktake`、`finance:account`（`finance:account:list` / `finance:account:manage`）。
  - **往来与结算（`finance:ap-ar`）**：`finance:invoice-match`、`finance:supplier-payment`、`finance:ar`、`finance:payroll-payment`、`finance:project-finance`。
  - **资金与税务（`finance:treasury-tax`）**：`finance:bank-statement`、`finance:tax-receipt`、`finance:exchange-rate`、`finance:tax-config`。

## 4. 关联文档

- 通用规范见 [后端模式](backend-patterns.md)、[API 契约](api-contract.md) 与 [工作流引擎](workflow.md)。
