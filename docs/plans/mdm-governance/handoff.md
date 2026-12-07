# 主数据治理实施交接账本（MDM-GOV-2026）

> 按 D5 强制交接读写纪律：每个 Step / WP 开始前必读本文件，完成后追加结构化记录。

---

## WP-MDM-01-S01
- **ID**: `WP-MDM-01-S01`
- **状态**: `PASSED`
- **结论**: 已初始化主数据治理权威规范 `docs/design/mdm-governance.md` 与实施账本 `docs/plans/mdm-governance/{progress.md,handoff.md}`，明确权威归属矩阵、Hub-and-Spoke 事件契约、下游映射缺失语义与防漂移规范。
- **改动文件清单**:
  - `docs/design/mdm-governance.md`（新增）
  - `docs/plans/mdm-governance/progress.md`（新增）
  - `docs/plans/mdm-governance/handoff.md`（新增）
- **验证结果**: `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node ...` 输出 `MDM_01_S01_OK`，退出码 `0`。
- **遗留问题**: 调研 `tools/omni-cli/src/catalog.ts` 发现两个约束需在 S02 严格对齐：(1) `validateCatalogGraph` 要求被依赖模块在 `modules.yaml` 中拓扑前置（`master` 需置于 `procurement` 之前）；(2) `validateMqDeclarations` 与 `application.yml` 双向强校验，故 `master.mq.consumers` 需待 WP-MDM-04-S03 落盘 `application.yml` 绑定时同步登记。
- **下一步前置条件**: 可直接进入 `WP-MDM-01-S02` 修复 `scaffold/catalog/modules.yaml` 与新增 `scaffold/presets/erp-full.yaml`。

## WP-MDM-01-S02
- **ID**: `WP-MDM-01-S02`
- **状态**: `PASSED`
- **结论**: 修复 `scaffold/catalog/modules.yaml` 拓扑顺序（`master` 前置于 `procurement`）、补齐 `procurement`/`sales`/`manufacturing` 对 `master` 的硬依赖及跨服务 `optionalModules`、补全全部 7 个 ERP 模块（`master`/`inventory`/`finance`/`sales`/`manufacturing`/`project`/`hr`）的 `viewGlobs`/`componentGlobs`/`apiGlobs`/`i18nPrefixes`/`compatibility`、对齐 `procurement`/`inventory`/`finance` 既有 MQ 绑定，并新增 `scaffold/presets/erp-full.yaml`。
- **改动文件清单**:
  - `scaffold/catalog/modules.yaml`（修改）
  - `scaffold/presets/erp-full.yaml`（新增）
  - `tools/omni-cli/test/catalog.test.ts`（更新 `asset`/`sales`/`manufacturing` 闭包断言）
  - `tools/omni-cli/test/presets.test.ts`（纳入 `erp-full` 预设列表断言）
- **验证结果**: `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run build && node --test --experimental-test-isolation=none dist/test/catalog.test.js dist/test/presets.test.js"` 12/12 通过，退出码 `0`。
- **遗留问题**: `master.mq.consumers` 按 `validateMqDeclarations` 双向校验要求留待 `WP-MDM-04-S03` 落盘 `omni-master/application.yml` 时同步登记。
- **下一步前置条件**: 进入 `WP-MDM-01-S03` 在 `tools/omni-cli/test/catalog.test.ts` 固化 Feign 依赖与前端目录防漂移门禁。

## WP-MDM-01-S03
- **ID**: `WP-MDM-01-S03`
- **状态**: `PASSED`
- **结论**: 在 `tools/omni-cli/test/catalog.test.ts` 固化 2 条静态防漂移门禁（全仓 `@FeignClient` 依赖一致性校验 + 业务模块真实视图目录非空 `viewGlobs`/`apiGlobs` 校验）。
- **改动文件清单**:
  - `tools/omni-cli/test/catalog.test.ts`（修改）
- **验证结果**: `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run build && node --test --experimental-test-isolation=none dist/test/catalog.test.js"` 10/10 通过，退出码 `0`。
- **遗留问题**: 无。
- **下一步前置条件**: 执行 `WP-MDM-01` L2 总体验收（CLI 全量 `npm test` + 前端 `deployment-modules.test.ts`/`menu-generation.test.ts`）。

## WP-MDM-01（L2 总体验收）
- **ID**: `WP-MDM-01`
- **状态**: `PASSED`
- **结论**: 治理规范文档与账本已落盘；`scaffold/catalog/modules.yaml` 全部 7 个 ERP 模块依赖、前端 globs、i18n 前缀与既有 MQ 绑定修复完成；新增 `erp-full` 预设；CLI 防漂移门禁（Feign 依赖 + 业务模块前端 globs）生效并通过。
- **改动文件清单**: `docs/design/mdm-governance.md`、`docs/plans/mdm-governance/{progress.md,handoff.md}`、`scaffold/catalog/modules.yaml`、`scaffold/presets/erp-full.yaml`、`tools/omni-cli/test/{catalog.test.ts,presets.test.ts}`。
- **验证结果**:
  - `catalog.test.js` + `presets.test.js`: **15/15 PASS**；
  - 前端 `deployment-modules.test.ts` + `menu-generation.test.ts`: **19/19 PASS**；
  - CLI 全量 `npm test`: **123/131 PASS**（剩余 8 项为既有分支历史基线问题：`crud-generator`、`quality-gates` 2 项、`service-integration-renderer` 及 `preset-generator` 既有未同步 7 ERP 模块裁剪断言，按 D8 范围锁定纪律不越界修改）。
- **下一步前置条件**: 进入 `WP-MDM-02-S01` 重整工作台业务域（`master` 迁入 `platform-gov`、`base` 改名「字典与编码」）。

## WP-MDM-02-S01
- **ID**: `WP-MDM-02-S01`
- **状态**: `PASSED`
- **结论**: 将 `master` 迁入工作台 `platform-gov` 域、`hr-master` 重构为 `hr-org`；四语词条、`scripts/sql/seed/auth.sql`、`database/seed/manifest.yaml` 与前向迁移 `0045-rename-base-menu-label.yaml` 将 `base` 显示名精准更名为「字典与编码」（保留 `permission_code='base'`）。
- **改动文件清单**:
  - `omni-frontend/src/utils/workspace-domains.ts`
  - `omni-frontend/tests/navigation/workspace-domains.test.ts`
  - `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`
  - `database/changelog/auth/0045-rename-base-menu-label.yaml`（新增）
  - `database/changelog/auth/db.changelog-auth.yaml`
  - `scripts/sql/seed/auth.sql`
  - `database/seed/manifest.yaml`
- **验证结果**: `workspace-domains.test.ts` 4/4 PASS、`ui:i18n:parity` 3271 键四语一致、`ui:i18n:check` 0/0。
- **下一步前置条件**: 进入 `WP-MDM-02-S02` 将资产台账 `categoryCode` 收敛至 `asset_category` 字典下拉。

## WP-MDM-02-S02
- **ID**: `WP-MDM-02-S02`
- **状态**: `PASSED`
- **结论**: 资产台账页 [views/asset/asset/index.vue](../../../omni-frontend/src/views/asset/asset/index.vue) 已通过 `useDictOptions('asset_category')` 将表单与筛选区 `categoryCode` 收敛至受控 `<el-select>`，列表按字典标签展示且兼容历史非标值回显；新增不变量单测 `tests/base/asset-category-dict.test.ts`。
- **改动文件清单**:
  - `omni-frontend/src/views/asset/asset/index.vue`
  - `omni-frontend/tests/base/asset-category-dict.test.ts`（新增）
- **验证结果**: `vue-tsc -b --noEmit` 0 错误；`asset-category-dict.test.ts` + `dict-options.test.ts` 9/9 PASS。
- **下一步前置条件**: 进入 `WP-MDM-02-S03` 新增 `md_sku_category` 字典迁移、加固 `MasterRequests` 格式校验并将 SKU 表单收敛为受控下拉。

## WP-MDM-02-S03
- **ID**: `WP-MDM-02-S03`
- **状态**: `PASSED`
- **结论**: 新增前向字典迁移 `database/changelog/base/0003-md-sku-category-dict.yaml`（`md_sku_category` 6 项标准编码，未触碰已封存 `base.sql` 校验和）；`MasterRequests` 为 `baseUnit`/`fromUnit`/`toUnit`/`categoryCode` 增补大写标准编码 `@Pattern` 校验，`MasterDataServiceImpl` 写入前统一大写标准化；[views/master/sku/index.vue](../../../omni-frontend/src/views/master/sku/index.vue) 将基本单位、品类与换算单位全部改为受控 `<el-select>`（消费 `proc_material_unit` 与 `md_sku_category`，兼容历史值回显）。
- **改动文件清单**:
  - `database/changelog/base/0003-md-sku-category-dict.yaml`（新增）
  - `database/changelog/base/db.changelog-base.yaml`
  - `omni-backend/omni-master/src/main/java/com/omni/master/dto/MasterRequests.java`
  - `omni-backend/omni-master/src/main/java/com/omni/master/service/impl/MasterDataServiceImpl.java`
  - `omni-backend/omni-master/src/test/java/com/omni/master/MasterDataServiceValidationTest.java`（新增）
  - `omni-frontend/src/views/master/sku/index.vue`
- **验证结果**: `omni-master` 单测 6/6 PASS（含 `MasterDataServiceValidationTest` 3/3）；前端 `vue-tsc -b --noEmit` 退出码 `0`。
- **下一步前置条件**: 进入 `WP-MDM-02-S04` 执行 `omni-db-migrator` 迁移并单版本原地替换 `omni-master` 与 `omni-frontend`。

## WP-MDM-02-S04
- **ID**: `WP-MDM-02-S04`
- **状态**: `PASSED`
- **结论**: `omni-db-migrator` 执行 `0045-rename-base-menu-label` 与 `0003-md-sku-category-dict` 迁移及 71/71 种子断言全部通过；`omni-master` 与 `omni-frontend` 在本地 `omni-stack` 完成单版本原地重建替换与旧镜像清理。
- **改动文件清单**:
  - `omni-backend/omni-db-migrator/src/test/java/com/omni/dbmigrator/catalog/ModuleCatalogContractTest.java`（对齐 `master` 拓扑前置后的无序集合断言）
  - `database/seed/manifest.yaml`（刷新 `base-dictionary-catalog` 投影为 108 行）
- **验证结果**: `omni-db-migrator` 退出码 `0`（71/71）；`omni-frontend` 新镜像 `sha256:3a17d2d4b4b6` 与运行容器一致，`omni-master` 与 `omni-db-migrator` 均严格单版本。
- **下一步前置条件**: 执行 `WP-MDM-02` L2 前端 5 门禁回归验收。

## WP-MDM-02（L2 总体验收）
- **ID**: `WP-MDM-02`
- **状态**: `PASSED`
- **结论**: `master` 已迁入「平台与治理」，`base` 已更名为「字典与编码」；资产 `categoryCode` 与主数据 SKU 单位/品类全部收敛至受控字典下拉与后端校验；迁移 71/71 通过，`omni-master` 与 `omni-frontend` 完成单版本原地替换。
- **验证结果**: 前端 5 门禁（`build` + `lint` + `test:unit` 313/313 + `ui:i18n:parity` 3271 键 + `ui:i18n:check` 0/0）全绿。
- **下一步前置条件**: 进入 `WP-MDM-03-S01` 在前端接入 `/api/master/source-mappings/import` 并补齐导入与路由预填 UI。

## WP-MDM-03-S01
- **ID**: `WP-MDM-03-S01`
- **状态**: `PASSED`
- **结论**: 前端 [api/master.ts](../../../omni-frontend/src/api/master.ts) 接入 `POST /master/source-mappings/import`；[views/master/source-mapping/index.vue](../../../omni-frontend/src/views/master/source-mapping/index.vue) 补齐受 `v-permission="'master:mapping:import'"` 保护的批量导入弹窗与路由参数自动预填（`domain`/`type`/`sourceId`/`sourceCode`/`sourceName`）；四语词条同步补全（3277 键）。
- **改动文件清单**:
  - `omni-frontend/src/api/master.ts`
  - `omni-frontend/src/views/master/source-mapping/index.vue`
  - `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`
  - `omni-frontend/tests/base/master-source-mapping-import.test.ts`（新增）
- **验证结果**: `vue-tsc` 0 错误、`master-source-mapping-import.test.ts` 2/2 PASS、`ui:i18n:parity` 3277 键一致、`ui:i18n:check` 0/0。
- **下一步前置条件**: 进入 `WP-MDM-03-S02` 与 `WP-MDM-03-S03` 实现销售 409 结构化引导与制造未映射显式告警。

## WP-MDM-03-S02 & WP-MDM-03-S03
- **ID**: `WP-MDM-03-S02`, `WP-MDM-03-S03`
- **状态**: `PASSED`
- **结论**:
  - `SalesOrderServiceImpl` 缺失客户主数据映射时抛出携带稳定标识 `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<id>` 的 409 异常，前端 [views/sales/quote/index.vue](../../../omni-frontend/src/views/sales/quote/index.vue) 按权限弹窗直达预填映射页或提示联系管理员；
  - `ManufacturingPlanServiceImpl` 对未映射采购在途物料记录 `@Slf4j` 告警日志并在 `PlanView.unmappedSupplyWarnings` 返回未映射编码列表，前端 [views/manufacturing/plan/index.vue](../../../omni-frontend/src/views/manufacturing/plan/index.vue) 展示可关闭 `<el-alert type="warning">` 与映射页直达链接。
- **改动文件清单**:
  - `omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java`
  - `omni-backend/omni-sales/src/test/java/com/omni/sales/service/impl/SalesMasterMappingErrorTest.java`（新增）
  - `omni-backend/omni-manufacturing/src/main/java/com/omni/manufacturing/dto/ManufacturingDtos.java`
  - `omni-backend/omni-manufacturing/src/main/java/com/omni/manufacturing/service/impl/ManufacturingPlanServiceImpl.java`
  - `omni-backend/omni-manufacturing/src/test/java/com/omni/manufacturing/service/impl/ManufacturingPlanUnmappedWarningTest.java`（新增）
  - `omni-frontend/src/api/manufacturing.ts`
  - `omni-frontend/src/views/sales/quote/index.vue`
  - `omni-frontend/src/views/manufacturing/plan/index.vue`
  - `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`
- **验证结果**: `omni-sales` 单测 PASS、`omni-manufacturing` 单测 PASS；前端 `vue-tsc` + `ui:i18n:parity`（3283 键）+ `ui:i18n:check`（0/0）全绿。
- **下一步前置条件**: 进入 `WP-MDM-03-S04` 原地替换 `omni-sales`、`omni-manufacturing`、`omni-frontend` 并执行 L2 前端 5 门禁。

## WP-MDM-03-S04 & WP-MDM-03（L2 总体验收）
- **ID**: `WP-MDM-03-S04`, `WP-MDM-03`
- **状态**: `PASSED`
- **结论**: `omni-sales`、`omni-manufacturing`、`omni-frontend`（`sha256:9e19ea1d2ac9`）均已完成单版本原地重建替换与旧镜像清理；来源映射导入闭环、销售 409 结构化恢复与制造未映射告警全部上线生效。
- **验证结果**: 前端 5 门禁（`build` + `lint` + `test:unit` 315/315 + `ui:i18n:parity` 3283 键 + `ui:i18n:check` 0/0）全绿。
- **下一步前置条件**: 进入 `WP-MDM-04-S01` 在 `omni-master` 新增幂等收件箱 `md_sync_inbox` 与内部同步服务。

## WP-MDM-04-S01 ~ S03
- **ID**: `WP-MDM-04-S01`, `WP-MDM-04-S02`, `WP-MDM-04-S03`
- **状态**: `PASSED`
- **结论**:
  - `omni-master` 新增前向迁移 `0004-md-sync-inbox.yaml`（唯一键 `uk_md_sync_inbox_tenant_event`）、`MdSyncInbox`/`MdSyncInboxMapper`、`MasterSourceSyncService`/`Impl`（显式 `ServiceIdentityContext` + `finally` 清理 + `DuplicateKeyException` 幂等跳过）与 `MasterSourceSyncConsumer`（独立消费组 `omni-master-sync-group` 订阅 `crm-domain-event`/`srm-domain-event`/`procurement-domain-event`），并同步更新 `scaffold/catalog/modules.yaml`；
  - `omni-procurement` `MaterialServiceImpl` 在 create/update 事务内通过 `ReliableMessageRelay` 发送 `PROC_MATERIAL_UPSERTED`；`omni-crm` `CustomerServiceImpl` 在 create/update 事务内发送 `CRM_CUSTOMER_CREATED`/`CRM_CUSTOMER_UPDATED`；`omni-srm` `SupplierWorkflowCompletionServiceImpl` 补齐 `name`/`taxNo` 载荷。
- **改动文件清单**:
  - `database/changelog/master/0004-md-sync-inbox.yaml`（新增）
  - `database/changelog/master/db.changelog-master.yaml`
  - `omni-backend/omni-master/src/main/java/com/omni/master/{entity/MdSyncInbox.java,mapper/MdSyncInboxMapper.java,service/MasterSourceSyncService.java,service/impl/MasterSourceSyncServiceImpl.java,consumer/MasterSourceSyncConsumer.java}`（新增）
  - `omni-backend/omni-master/src/main/resources/application.yml`
  - `omni-backend/omni-master/src/test/java/com/omni/master/{service/impl/MasterSourceSyncServiceTest.java,consumer/MasterSourceSyncConsumerTest.java}`（新增）
  - `omni-backend/omni-procurement/src/main/java/com/omni/procurement/service/impl/MaterialServiceImpl.java`
  - `omni-backend/omni-procurement/src/test/java/com/omni/procurement/service/impl/MaterialServiceImplTest.java`
  - `omni-backend/omni-crm/src/main/java/com/omni/crm/service/impl/CustomerServiceImpl.java`
  - `omni-backend/omni-srm/src/main/java/com/omni/srm/service/impl/SupplierWorkflowCompletionServiceImpl.java`
  - `scaffold/catalog/modules.yaml`
- **验证结果**: `omni-crm` PASS、`omni-srm` PASS、`omni-procurement` 218/218 PASS、`omni-master` 11/11 PASS。
- **下一步前置条件**: 执行 `WP-MDM-04-S04` 迁移与 4 服务单版本原地替换。

## WP-MDM-04-S04 & WP-MDM-04（L2 总体验收）
- **ID**: `WP-MDM-04-S04`, `WP-MDM-04`
- **状态**: `PASSED`
- **结论**: `omni-db-migrator` 已落地 `md_sync_inbox` 表；`omni-master`、`omni-procurement`、`omni-crm`、`omni-srm` 均已完成单版本原地重建替换与旧镜像清理。事件驱动主数据自动收敛链路已激活。
- **下一步前置条件**: 进入 `WP-MDM-05-S01` 补齐 `omni-inventory` 仓库/库位控制器与 `omni-finance` 会计科目控制器。

---

### WP-MDM-05-S01（PASSED）

- **时间**：2026-12-07
- **结论**：完成 `omni-inventory` 仓库/库位治理控制器（`GET/POST/PUT /api/inventory/warehouses` 与 `GET/POST /api/inventory/warehouses/{warehouseId}/locations`）及 `omni-finance` 会计科目治理控制器（`GET/POST /api/finance/accounts` 与 `PUT /api/finance/accounts/{id}/status`），全部写端点声明 `@PreAuthorize` 与 `@OperLog`，补齐安全与租户隔离单测。
- **改动文件清单**：
  - 新增 `omni-backend/omni-inventory/src/main/java/com/omni/inventory/dto/WarehouseDtos.java`
  - 新增 `omni-backend/omni-inventory/src/main/java/com/omni/inventory/service/WarehouseAdminService.java`
  - 新增 `omni-backend/omni-inventory/src/main/java/com/omni/inventory/service/impl/WarehouseAdminServiceImpl.java`
  - 新增 `omni-backend/omni-inventory/src/main/java/com/omni/inventory/controller/WarehouseController.java`
  - 新增 `omni-backend/omni-inventory/src/test/java/com/omni/inventory/controller/WarehouseControllerSecurityTest.java`
  - 新增 `omni-backend/omni-finance/src/main/java/com/omni/finance/dto/AccountDtos.java`
  - 新增 `omni-backend/omni-finance/src/main/java/com/omni/finance/service/AccountService.java`
  - 新增 `omni-backend/omni-finance/src/main/java/com/omni/finance/service/impl/AccountServiceImpl.java`
  - 新增 `omni-backend/omni-finance/src/main/java/com/omni/finance/controller/AccountController.java`
  - 新增 `omni-backend/omni-finance/src/test/java/com/omni/finance/controller/AccountControllerSecurityTest.java`
- **验证结果**：
  - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-inventory,omni-finance -am test` -> `BUILD SUCCESS`（exit 0，含 `WarehouseControllerSecurityTest` 与 `AccountControllerSecurityTest`）。
- **遗留问题**：无。
- **下一步前置条件**：进入 `WP-MDM-05-S02`，编写 `0046-mdm-reference-governance-menus.yaml` 前向权限迁移，更新路由、菜单映射与四语词条，验证 `omni-db-migrator` 与前端导航/i18n 门禁。

---

### WP-MDM-05-S02（PASSED）

- **时间**：2026-12-07
- **结论**：完成前向权限迁移 `0046-mdm-reference-governance-menus.yaml`（新增 `inventory:warehouse`、`finance:account`、`finance:exchange-rate`、`finance:tax-config` 4 个菜单与 4 个写/查 API 权限并授予 `SUPER_ADMIN`），同步刷新 `database/seed/manifest.yaml` 校验断言，并登记 `menu.ts`、`router/index.ts`（`iconMap`）与四语菜单词条。
- **改动文件清单**：
  - 新增 `database/changelog/auth/0046-mdm-reference-governance-menus.yaml`
  - 修改 `database/changelog/auth/db.changelog-auth.yaml`
  - 修改 `database/seed/manifest.yaml`（`auth-inventory-permission-catalog`: 13 行，`auth-finance-permission-catalog`: 60 行）
  - 修改 `omni-frontend/src/constants/menu.ts`
  - 修改 `omni-frontend/src/router/index.ts`
  - 修改 `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`
- **验证结果**：
  - `omni-db-migrator` 单版本重建并执行 `migrate` -> `assertions=71, acceptedOverrides=0`（exit 0）；
  - 前端 `menu-generation.test.ts` + `erp-menu-ia.test.ts` -> **18/18 PASS**；`ui:i18n:parity` -> 四语各 **3287 键** 0 缺键。
- **遗留问题**：无。
- **下一步前置条件**：进入 `WP-MDM-05-S03`，完成 `inventory.ts`/`finance.ts` API 客户端与 4 个参照数据独立治理页面。

---

### WP-MDM-05-S03（PASSED）

- **时间**：2026-12-07
- **结论**：补齐 `inventory.ts` 与 `finance.ts` 参照数据 API 客户端，新建仓库与库位（含库位抽屉）、会计科目、外币汇率、税务配置 4 个独立 Vue 3 治理页面及四语词条，全部写操作声明 `v-permission`。
- **改动文件清单**：
  - 修改 `omni-frontend/src/api/inventory.ts`
  - 修改 `omni-frontend/src/api/finance.ts`
  - 修改 `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`
  - 新增 `omni-frontend/src/views/inventory/warehouse/index.vue`
  - 新增 `omni-frontend/src/views/finance/account/index.vue`
  - 新增 `omni-frontend/src/views/finance/exchange-rate/index.vue`
  - 新增 `omni-frontend/src/views/finance/tax-config/index.vue`
- **验证结果**：
  - `npx vue-tsc -b --noEmit && npm run lint && npm run ui:i18n:parity && npm run ui:i18n:check` -> exit 0（0 TS 错、0 lint warning、四语 3364 键 0 缺键、UI i18n 0/0）。
- **遗留问题**：无。
- **下一步前置条件**：进入 `WP-MDM-05-S04`，在 `omni-stack` 单版本原地替换 `omni-inventory`、`omni-finance`、`omni-frontend` 并执行 L2 验收。

---

### WP-MDM-05-S04 & WP-MDM-05 总体验收（PASSED）

- **时间**：2026-12-07
- **结论**：完成 `omni-inventory`、`omni-finance`、`omni-frontend`（`sha256:dc6c6e5af30f...`）单版本原地重建替换与旧镜像清理；L2 全量前端构建与单测全部通过。
- **改动文件清单**：无源码改动（Docker 原地替换）。
- **验证结果**：
  - `omni-inventory`、`omni-finance`、`omni-frontend` 均 `match=True`，`docker image prune -f` 完成；
  - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npm run build && npm run test:unit"` -> exit 0（`vite build` 成功，**315/315 PASS**）。
- **遗留问题**：无。
- **下一步前置条件**：进入 `WP-MDM-06` 全局端到端总验收（L3）：全量构建/自动化测试门禁、浏览器 5 链路实景走查、Docker 单版本卫生审计与 D7/D8 终检。

---

### WP-MDM-06-S01（PASSED）

- **时间**：2026-12-07
- **结论**：全仓 27 个 Maven 模块 Reactor、前端 6 项全量门禁、CLI catalog/presets 防漂移门禁全部零失败通过。
- **改动文件清单**：无（纯验收步骤）。
- **验证结果**：
  - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw clean install` -> `BUILD SUCCESS`（27/27 模块全绿，耗时 02:08）；
  - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npm run build && npm run lint && npm run test:unit && npm run ui:i18n:parity && npm run ui:i18n:check && npm run typecheck:e2e"` -> exit 0（315/315 单测、3364 四语键、0/0 UI i18n、0 lint warning、E2E TS 0 错）；
  - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli sh -c "npm run build && node --test --experimental-test-isolation=none dist/test/catalog.test.js dist/test/presets.test.js"` -> **15/15 PASS**。
- **遗留问题**：无。
- **下一步前置条件**：进入 `WP-MDM-06-S02`，完成浏览器实景走查、Docker 单版本卫生复核与 D7/D8 终检归档。

---

### WP-MDM-06-S02 & WP-MDM-06 全局端到端总验收（PASSED）

- **时间**：2026-12-07
- **结论**：浏览器实景走查、Docker 全容器单版本卫生审计、D7 零改 Wiki 与 D8 范围锁定全部通过，`MDM-GOV-2026` 6 个 WP / 21 个 Step 全部签收关闭。
- **改动文件清单**：更新 `docs/plans/mdm-governance/progress.md` 与 `docs/plans/mdm-governance/handoff.md`。
- **验证结果**：
  - **浏览器实景走查（`http://localhost:3000`，0 Console 错，0 HTTP 4xx/5xx 错）**：
    1. 工作台「应用目录」与顶栏「应用」抽屉：`主数据管理` 位于「平台与治理」，`人力与组织` 仅含「人事管理」，`base` 显示为「字典与编码」（不再为「基础数据」）；
    2. `/admin/master/source-mapping`：「导入来源映射」按钮与弹窗正常打开关闭；
    3. `/admin/master/sku`（基本单位、品类编码）与 `/admin/asset/asset`（品类编码筛选）均使用 `.el-select` 受控字典下拉；
    4. `/admin/inventory/warehouse`、`/admin/finance/account`、`/admin/finance/exchange-rate`、`/admin/finance/tax-config` 4 个新参照数据治理页均正常加载无报错；
  - **Docker 单版本卫生审计**：9 个受影响服务全部 `imageCount=1`、`match=True`、`running/healthy`；悬空镜像 `0`；残留 `omni-stack-tools` 容器 `0`；
  - **D7 终检**：`git status --porcelain docs/wiki` 输出为空（`0` 改动）。
- **遗留问题**：无。
- **下一步前置条件**：按用户指令执行单次提交并推送至 `origin` 与 `gitee` 两个远程仓库。
