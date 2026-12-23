# 主数据服务（omni-master）工程事实

## 1. 模块边界与运行属性

| 属性 | 当前值 |
|---|---|
| 服务标识 / 端口 | `omni-master` / HTTP `8108`（内部治理 `19908`） |
| Java 包 / API 前缀 | `com.omni.master` / `/api/master` |
| 数据库 / 租户表前缀 | `omni_master` / `md_`（`sys_mq_message` 不受租户拦截） |
| 所属工作台业务域 | `platform-gov`（平台与治理） |
| 必选依赖 | `platform`, `auth`, `base` |
| MQ 能力 | 三个独立消费者组：`omni-master-crm-sync-group`（`crm-domain-event`）、`omni-master-srm-sync-group`（`srm-domain-event`）、`omni-master-proc-sync-group`（`procurement-domain-event`），以及 `omni-master-workflow-group`（`workflow-domain-event`）；生产 `master-domain-event` 与 `operlog-topic` |
| 审计与安全 | 写端点声明 `@PreAuthorize` + `@OperLog`；启用 `@ServiceDataScope` 行级与法人数据权限；接入 `XssConfigProvider` SPI；PII 脱敏受 `master:pii:view` 控制；JWT 租户隔离 |

## 2. 核心领域模型与数据表

- `md_legal_entity`：法人主数据（含本位币与启停状态），试点法人为 `LE-PILOT-01`。
- `md_sku` 与 `md_unit_conversion`：跨模块标准 SKU 与计量单位换算；`base_unit`、`from_unit`、`to_unit` 受字典 `proc_material_unit` 约束，`category_code` 受字典 `md_sku_category` 约束，后端 `MasterRequests` 强制大写编码正则校验。
- `md_partner` 与 `md_partner_role`：统一交易伙伴主数据，支持同一主体同时挂接 `CUSTOMER` 与 `SUPPLIER` 角色。
- `md_source_mapping` 与 `md_match_review`：Hub-and-Spoke 来源映射表（记录 CRM 客户、SRM 供应商、采购物料到 `md_partner` / `md_sku` 的权威绑定）与人工冲突复核队列（税号或编码冲突时自动转入 `PENDING`，不静默覆盖既有主数据）。
- `md_sync_inbox`：RocketMQ 消费幂等收件箱，唯一索引 `(tenant_id, event_id)` 防止重复投递。

## 3. 权限与前端入口

- 权限根：`master`（菜单含 `master:overview`、`master:legal-entity`、`master:sku`、`master:partner`、`master:partner-review`、`master:partner-policy`、`master:partner-group`、`master:source-mapping`）。
- 关键写入口：`POST /api/master/source-mappings/import` 已接入前端来源映射页（支持批量/单条补建与 URL 参数预填）。

## 4. 关键工程约束与关联文档

- 严禁拆毁 `crm_customer`、`srm_supplier`、`proc_material` 做跨库强合并；统一通过 RocketMQ 事件驱动 + `md_sync_inbox` 幂等收敛维护权威映射。
- 消费 MQ 消息与后台内部调用不继承浏览器请求的身份；显式托管路径使用 `ServiceIdentityContext` / `MasterSystemScope` 并在 `finally` 中恢复或清理，不能据此推断所有 MQ 入口均已自动加保护。
- 详细治理边界见 [主数据治理规范](design/mdm-governance.md) 与 [客商主数据与业财信控架构](design/partner-mdm-architecture.md)，通用开发约束见 [后端模式](backend-patterns.md) 与 [系统架构](architecture.md)。

## 5. BP-MDM-2026 客商企业化、治理与信控扩展

- **新增数据表**：`md_partner_policy`（治理策略）、`md_partner_change_request` / `md_partner_change_log`（敏感变更审批与字段 Diff）、`md_partner_legal_entity`（伙伴×法人×角色绑定）、`md_partner_address`、`md_partner_tax_profile`、`md_partner_bank_account`、`md_partner_qualification`、`md_partner_ext_code`、`md_partner_group` / `md_partner_group_member`；`md_partner` 增加信用代码、境内外、简称、助记码、正交三态、内部客商、客商分类与业务板块等列。
- **主要 API**：`/api/master/partners/{id}/legal-entities`、`/addresses`、`/tax-profiles`、`/bank-accounts`、`/qualifications`、`/ext-codes`、`/overview`；`/api/master/partner-groups/**`；`/api/master/partner-policies/**`；`/api/master/partner-changes/**`（提交、查询、撤销、财务补录与变更日志）；`/api/master/partners/{id}/blacklist` 与 `/restore-blacklist`；`/enterprise-suggest`、`/verify`、`/preflight-duplicate`。
- **行级数据权限与 PII 脱敏**：启用 `omni.service.data-scope.enabled: true`，由 `MasterDataPermissionHandler` + `MasterLegalEntityScopeAspect` 对 `md_partner_legal_entity` 与 `md_partner_change_request` 实施行级和法人范围过滤；只有声明 `@ServiceDataScope` 的入口进入该权限链，不能推断所有伙伴维护入口均已自动受保护。敏感税号/电话/银行账号/邮箱经 `MasterPiiMasker` 按 `master:pii:view`（内部服务凭证放行明文）执行脱敏。
- **内部契约**：`InternalMasterDataController`（`/api/internal/master`）提供 `GET /skus/{id}/summary`、`GET /inventory-identity`、`GET /inventory-opening-scope`、`GET /partners/{id}/summary`、`GET /partners/{id}/legal-entity-binding`（含 `creditPoolMode`、`creditGroupId`、默认税务/银行快照）、`POST /partners/batch-summary`、`GET /partners/{id}/active-reference-count`、`GET /source-mappings/resolve`、`GET /partner-groups/{groupId}/member-ids`。`InternalLegalEntityController`（`/api/internal/master/legal-entities`）提供 `GET /{id}/summary`、`/{id}/access`、`/financial-access`、`/access-by-code`、`/authorized-codes`。这些接口供 sales/procurement/finance 准入、数据范围与信控路由使用；不能把旧简写 `/batch-summary` 或 `/groups/{groupId}/member-ids` 当作真实路径。
- **事件与可观测性**：生产 `master-domain-event`（v2 信封：`master.partner.updated.v1`、`master.partner.internal-synced.v1`、`master.partner.approved.v1` 等）；指标 `omni_master_partner_sync_total{domain,action}`、`omni_master_partner_review_pending`、`omni_master_partner_change_total{mode,result}` 均为低基数枚举。
