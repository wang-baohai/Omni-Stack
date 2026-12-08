# 销售服务（omni-sales）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-sales` / HTTP `8111`（内部治理 `19911`） |
| Java 包 / API 前缀 | `com.omni.sales` / `/api/sales` |
| 数据库 / 租户表前缀 | `omni_sales` / `sal_`（`sys_mq_message` 不受租户拦截） |
| 必选依赖 | `platform`, `auth`, `base`, `crm`, `master`, `inventory`, `finance` |
| 跨服务交互 | 通过 Feign 解析主数据交易伙伴与 SKU 映射，通过 Outbox MQ 与库存预留/出库及财务应收联动 |
| 审计与安全 | 写端点声明 `@PreAuthorize` + `@OperLog`；接入 `XssConfigProvider` SPI；租户隔离 |

## 2. 核心领域流程与失败恢复契约

- **报价转订单**：支持引用 CRM 商机/客户、试点法人与标准 SKU 创建报价单（`sal_quote`），确认后生成正式销售订单（`sal_order`）。
- **主数据映射强校验与 409 可恢复引导**：报价转单时强校验 CRM 客户是否已在 `omni-master` 建立 `ACTIVE` 交易伙伴映射；若缺失，后端返回 HTTP 409 与结构化错误码 `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<sourceId>`，前端报价页弹窗引导用户一键跳转预填好的 `/admin/master/source-mapping` 补建映射，补齐后可原单重试成功。
- **履约出库与销退**：订单确认后驱动库存预留与发货出库（`sal_fulfillment`），支持按原出库动作 ID 执行客户销退，并同步触发财务应收账单与红字冲减。

## 3. 权限与前端入口

- 权限根：`sales`。
- 前端独立路由页：`sales:overview`（销售概览）、`sales:quote`（销售报价单）、`sales:order`（销售订单与履约）。

## 4. 关联文档

- 主数据映射与事件同步边界见 [主数据治理规范](design/mdm-governance.md)；CRM 上游流程见 [CRM 领域文档](crm.md)。
