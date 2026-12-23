# 销售服务（omni-sales）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-sales` / HTTP `8111`（内部治理 `19911`） |
| Java 包 / API 前缀 | `com.omni.sales` / `/api/sales` |
| 数据库 / 租户表前缀 | `omni_sales` / `sal_`（`sys_mq_message` 不受租户拦截） |
| 必选依赖 | `platform`, `auth`, `base`, `crm`, `master`, `inventory`, `finance` |
| 跨服务交互 | **零 Outbox 业务事件发送**；仅消费 3 类上游只读投影主题（主数据/财务税务配置等），与库存预留/出库/销退、主数据客商校验、财务逾期与信控冻结全部走**同步 OpenFeign**；财务应收开票由 `omni-finance` 主动经内部 API 拉取销售履约单生成 |
| 审计与安全 | 写端点声明 `@PreAuthorize` + `@OperLog`；接入 `XssConfigProvider` SPI；启用 `TenantLine`（`sal_*`），**`omni.service.data-scope.enabled=false`**（无行级数据权限拦截，依靠功能权限、法人权限与业务防线控制） |

## 2. 核心领域流程与失败恢复契约

- **含税报价与项目归属**：支持引用 CRM 商机/客户、目标法人、标准 SKU 与可选行级 `project_id` 创建含税报价单（`sal_quote`，按 `erp_tax_configuration_projection` 冻结税率快照），确认后生成正式销售订单（`sal_order`）。
- **主数据映射强校验与 409 可恢复引导（触发点在创建报价）**：在 **`createQuote()`**（创建报价单阶段，而非转单阶段）强校验 CRM 客户是否已在 `omni-master` 建立 `ACTIVE` 交易伙伴映射；若缺失，后端返回 HTTP 409 与结构化错误码 `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<sourceId>`，前端报价页弹窗引导用户一键跳转预填好的 `/admin/master/source-mapping` 补建映射，补齐后可重新提交报价。
- **库存预留/释放、发货出库与销退**：订单确认后通过同步 Feign 调用 `omni-inventory` 执行库存预留、释放、发货出库（`sal_fulfillment`）及按原出库动作 ID 执行客户销退；出库成本凭证由 `omni-inventory` 异步发 Outbox 驱动财务，而销售应收开票与红字应收由 `omni-finance` 主动拉单并对接税务回执，销售侧不经 Outbox 自动推应收。
- **未结销售订单期初导入（`0007`）**：支持通过 `POST /api/sales/order/opening`（需 `sales:order:opening` 权限）导入历史未结销售订单，纳入财务全账簿期初切换核对。

## 3. BP-MDM-2026 下单四重防线与信控冻结联动

1. **法人访问守卫**：`createQuote()` 与 `confirmQuote()` 强制校验当前用户对目标法人的授权（无试点绕过）；
2. **客商准入与法人绑定守卫**：转单时同步调用 `omni-master` 核对客商未拉黑、审批通过、状态活跃且目标法人绑定有效；
3. **逾期应收硬拦截**：转单前经 `omni-finance` 校验客户不存在触发拦单策略的逾期应收；
4. **信控同步冻结、回滚补偿与销退解冻**：
   - `confirmQuote()` 对非内部客商（`isInternal != 1`）以报价级确定性幂等键 `SO_FREEZE:Q{quoteId}:{confirmRequestId}` 调用 `omni-finance` 执行信控预检冻结，标记 `sal_order.credit_frozen = 1`，并通过 `TransactionSynchronization` 注册本地事务回滚补偿解冻；
   - 仅在 `FulfillmentServiceImpl.returnGoods()`（且订单 `credit_frozen == 1`）时按 `SO_RETURN_UNFREEZE:{orderId}:{actionId}` 调用信控释放；库存预留（`reserve`）绝不触发解冻。

## 4. 权限与前端入口

- 权限根：`sales`（含 `sales:order:opening` 期初导入权限）。
- 前端独立路由页：`sales:overview`（销售概览）、`sales:quote`（销售报价单）、`sales:order`（销售订单与履约）。

## 5. 关联文档

- 主数据映射与客商信控见 [主数据治理规范](design/mdm-governance.md) 与 [客商主数据与业财信控架构](design/partner-mdm-architecture.md)；CRM 上游流程见 [CRM 领域文档](crm.md)；日常界面操作见 [销售管理使用教程](wiki/usage-sales.md)。
