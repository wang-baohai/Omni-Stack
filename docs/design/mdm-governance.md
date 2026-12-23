# 主数据治理规范与跨模块收敛契约

> **文档状态**：权威设计规范（对应 `MDM-GOV-2026` 与 `BP-MDM-2026` 演进基线）  
> **适用范围**：`omni-master`、`omni-base`、`omni-crm`、`omni-srm`、`omni-procurement`、`omni-sales`、`omni-manufacturing`、`omni-inventory`、`omni-finance`、`omni-asset` 与 `scaffold/catalog/modules.yaml`

---

## 1. 权威归属矩阵（Authority Matrix）

坚持**「跨模块共享主数据归 `omni-master`，平台编码/枚举归 `omni-base`，领域专用参照数据归属各自业务域」**三层治理边界，不强行合并微服务业务表。

| 数据类别 | 唯一权威模块 | 权威表 / 字典 | 前端治理菜单（权限码） | 业务域消费方式 |
| --- | --- | --- | --- | --- |
| 法人实体 | `omni-master` | `md_legal_entity` | 法人实体（`master:legal-entity`） | 财务、采购、销售、库存按 ID 引用；我方法人自动同步 `INT-*` 内部客商 |
| 标准 SKU 与单位换算 | `omni-master` | `md_sku`、`md_unit_conversion` | 标准 SKU（`master:sku`） | 销售、库存、制造按 `skuId` / 来源映射解析 |
| 统一客商、法人绑定与治理 | `omni-master` | `md_partner`、`md_partner_role`、`md_partner_legal_entity`、`md_partner_change_request`、`md_partner_policy`、`md_partner_group` | 统一客商（`master:partner`）、客商审核台（`master:partner-review`）、客商治理策略（`master:partner-policy`）、关联客商群组（`master:partner-group`） | 销售、财务、供应链按 `partnerId` / 来源映射与法人绑定校验 |
| 客商财务参数与信控资金池 | `omni-finance` | `fin_payment_term`、`fin_partner_settlement_rule`、`fin_partner_fx_rate`、`fin_credit_pool`、`fin_credit_ledger` | 财务客商与账期汇率（`finance:partner-finance`）、客商信控与资金池（`finance:credit-pool`） | 销售下单四重防线、应收到期日计算与资金池冻结解冻 |
| 跨模块来源映射与冲突复核 | `omni-master` | `md_source_mapping`、`md_match_review`、`md_sync_inbox` | 来源映射（`master:source-mapping`） | 事件自动收敛 + 人工批量导入与复核裁决 |
| 平台枚举与受控字典 | `omni-base` | `sys_dict_type`、`sys_dict_data` | 字典与编码 → 字典管理（`base:dict`） | `proc_material_unit`、`asset_category`、`md_sku_category`、`srm_supplier_category` 等统一由前端 `<el-select>` 消费 |
| 仓库与库位 | `omni-inventory` | `inv_warehouse`、`inv_location` | 仓库与库位（`inventory:warehouse`） | 库存域独立维护，受 `inventory:warehouse:list/manage` 控制 |
| 会计科目 | `omni-finance` | `fin_account` | 会计科目（`finance:account`） | 财务域独立维护，受 `finance:account:list/manage` 控制 |
| 多账簿外币汇率 | `omni-finance` | `fin_exchange_rate` | 外币汇率（`finance:exchange-rate`） | 财务域复用 `/api/finance/multibook/rates` 维护 |
| 税务配置 | `omni-finance` | `fin_tax_configuration` | 税务配置（`finance:tax-config`） | 财务域复用 `/api/finance/tax/configurations` 维护 |
| 领域专属规则配置（不迁入 Master） | 各自业务域 | 采购审批路由、制造工作中心费率、SRM 风险指标 | `procurement:approval-route` / `manufacturing:rate` / `srm:risk:config` | 保持领域内聚，不跨边界搬迁 |

### 1.1 工作台信息架构归属规范
- `master` 归属 **`platform-gov`（平台与治理）** 域，与 `system`、`base`、`monitor`、`job`、`workflow` 同处平台治理面；
- 原 `hr-master` 域收口为 **`hr-org`（人力与组织）**，仅承载 `hr` 模块；
- `base` 目录中文显示名为 **「字典与编码」**（保留权限码 `base` 与 `base:dict` 不变），与「主数据治理（`master`）」彻底区隔。

---

## 2. 事件驱动主数据收敛契约（Hub-and-Spoke）

CRM 客户、SRM 核准供应商、采购物料的新增与变更及工作流回执，在各自本地事务内通过既有 `ReliableMessageRelay`（Transactional Outbox）投递至 RocketMQ，`omni-master` 通过 **4 个独立消费组**（分别对应 CRM、SRM、采购与工作流回执）消费并经 `md_sync_inbox(tenant_id, event_id)` 保证严格幂等，同时通过 `MasterDomainEventPublisher` 向 `master-domain-event` 广播 v2 客商出站事件。

| 来源域（`sourceDomain`） | 来源类型（`sourceType`） | 发布服务与 Outbox Binding | RocketMQ Topic | 触发事件类型 | 核心载荷字段 | Master 落库策略 |
| --- | --- | --- | --- | --- | --- | --- |
| `CRM` | `CUSTOMER` | `omni-crm` / `crm-domain-out-0` | `crm-domain-event` | `CRM_CUSTOMER_CREATED`、`CRM_CUSTOMER_UPDATED` | `eventId`、`tenantId`、`customerId`、`customerNo`、`name`、`taxNo` | 复用 `importSources`：自动建/匹配 `md_partner`（角色 `CUSTOMER`）与 `ACTIVE` 映射；税号/编码冲突入 `md_match_review(PENDING)` |
| `SRM` | `SUPPLIER` | `omni-srm` / `srm-domain-out-0` | `srm-domain-event` | `SRM_SUPPLIER_APPROVED`、`SRM_SUPPLIER_UPDATED` | `eventId`、`tenantId`、`supplierId`、`supplierNo`、`name`、`taxNo` | 复用 `importSources`：自动建/匹配 `md_partner`（角色 `SUPPLIER`）与 `ACTIVE` 映射；冲突入 `md_match_review(PENDING)` |
| `PROCUREMENT` | `MATERIAL` | `omni-procurement` / `procurement-domain-out-0` | `procurement-domain-event` | `PROC_MATERIAL_UPSERTED` | `eventId`、`tenantId`、`materialId`、`materialCode`、`materialName`、`unit`、`categoryCode` | 复用 `importSources`：自动建/匹配 `md_sku` 与 `ACTIVE` 映射；冲突入 `md_match_review(PENDING)` |

### 2.1 幂等与租户隔离约束
1. `ReliableMessageRelay.send(...)` 必须显式传入 `tenantId`，严禁依赖隐式 ThreadLocal；
2. `omni-master` 消费端必须在事务内先写 `md_sync_inbox`（唯一键 `uk_md_sync_inbox_tenant_event(tenant_id, event_id)`），重复事件直接幂等跳过；
3. 消费端进入 `MasterDataService.importSources` 前以显式 `ServiceIdentityContext` 绑定目标 `tenantId`，并在 `finally` 块强制清理。

---

## 3. 下游映射缺失语义规范

| 下游服务 | 场景 | 处理策略 | 契约约定 |
| --- | --- | --- | --- |
| `omni-sales` | 创建销售报价（`createQuote`）解析 CRM 客户映射缺失 | **严格拦截（HTTP 409）** 防脏单 | 异常消息携带稳定标识 `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<customerId>`；前端捕获后弹窗引导直达 `/admin/master/source-mapping?domain=CRM&type=CUSTOMER&sourceId=<customerId>`（受 `master:mapping:import` 权限门控） |
| `omni-manufacturing` | MRP 计算匹配采购在途物料映射缺失 | **容错降级 + 显式告警** | 记录 `@Slf4j` 结构化 `log.warn`，并在 `PlanView.unmappedSupplyWarnings` 返回未映射物料摘要；前端展示 `<el-alert type="warning">` 与映射页跳转链接 |

---

## 4. 受控编码与字典校验规范

1. **资产台账（`omni-asset`）**：`categoryCode` 前端使用 `asset_category` 字典 `<el-select filterable clearable>`，列表按字典标签展示（历史未知编码安全回退原值）。
2. **主数据 SKU（`omni-master`）**：
   - `baseUnit`、`fromUnit`、`toUnit` 消费 `proc_material_unit` 字典下拉，后端校验 `@Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{0,31}")` 并在写入前统一 `.trim().toUpperCase(Locale.ROOT)`；
   - `categoryCode` 消费 `md_sku_category` 字典下拉，非空时后端校验 `@Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{1,63}")` 并统一大写标准化。

---

## 5. 脚手架目录防漂移规范

- `scaffold/catalog/modules.yaml` 必须与仓库真实跨服务 `@FeignClient(name = "omni-xxx")` 调用保持一致（排除自身及核心必选 `auth`/`base`）；
- 凡 `omni-frontend/src/views/<mod>` 存在真实视图文件的业务模块，其 `frontend.viewGlobs` 与 `frontend.apiGlobs` 均不得为空数组 `[]`；
- 上述两条规则由 `tools/omni-cli/test/catalog.test.ts` 自动化静态扫描强制守护。
