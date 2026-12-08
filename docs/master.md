# 主数据服务（omni-master）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-master` / HTTP `8108`（内部治理 `19908`） |
| Java 包 / API 前缀 | `com.omni.master` / `/api/master` |
| 数据库 / 租户表前缀 | `omni_master` / `md_`（`sys_mq_message` 不受租户拦截） |
| 所属工作台业务域 | `platform-gov`（平台与治理） |
| 必选依赖 | `platform`, `auth`, `base` |
| MQ 能力 | 消费者组 `omni-master-sync-group`，订阅 `crm-domain-event`、`srm-domain-event`、`procurement-domain-event` |
| 审计与安全 | 写端点声明 `@PreAuthorize` + `@OperLog`；接入 `XssConfigProvider` SPI；JWT 租户隔离 |

## 2. 核心领域模型与数据表

- `md_legal_entity`：法人组织主数据（含本位币与启停状态），试点法人为 `LE-PILOT-01`。
- `md_sku` & `md_unit_conversion`：跨模块标准 SKU 与计量单位换算；`base_unit`、`from_unit`、`to_unit` 受控于字典 `proc_material_unit`，`category_code` 受控于字典 `md_sku_category`，服务端 `MasterRequests` 强制大写编码正则校验。
- `md_partner` & `md_partner_role`：统一交易伙伴主数据，支持单一实体同时持有 `CUSTOMER` 与 `SUPPLIER` 双角色。
- `md_source_mapping` & `md_match_review`：Hub-and-Spoke 来源映射表（记录 CRM 客户、SRM 供应商、采购物料到 `md_partner` / `md_sku` 的权威绑定）及冲突人工复核队列（税号或编码冲突自动转入 `PENDING`，绝不静默覆盖既有主数据）。
- `md_sync_inbox`：RocketMQ 消费幂等收件箱，唯一索引 `(tenant_id, event_id)` 防止重复投递。

## 3. 权限与前端入口

- 权限根：`master`（菜单：`master:overview`、`master:legal-entity`、`master:sku`、`master:partner`、`master:source-mapping`）。
- 关键写接口：`POST /api/master/source-mappings/import` 已由前端来源映射页接入（支持批量/单条补建及 URL 查询参数预填）。

## 4. 关键工程约束与关联文档

- 严禁拆毁 `crm_customer`、`srm_supplier`、`proc_material` 做跨库强合并；统一通过 RocketMQ 事件驱动 + `md_sync_inbox` 幂等收敛维护权威映射。
- 消费 MQ 消息时必须显式设置 `ServiceIdentityContext` 并在 `finally` 中 `clear()`。
- 详细治理边界见 [主数据治理规范](design/mdm-governance.md)，通用开发约束见 [后端模式](backend-patterns.md) 与 [系统架构](architecture.md)。
