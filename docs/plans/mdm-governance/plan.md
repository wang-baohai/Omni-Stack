# 主数据治理体系收口与脚手架目录缺陷根治实施方案

> **计划编号**：`MDM-GOV-2026`  
> **实施分支**：当前分支（`feat-erp-v1-and-wiki-review`）  
> **仓库持久化副本**：[docs/plans/mdm-governance/plan.md](file:///d:/工作区/Omni-Stack/docs/plans/mdm-governance/plan.md)  
> **交接账本目录（WP-MDM-01-S01 初始化）**：`docs/plans/mdm-governance/`（含 `progress.md`、`handoff.md`）  
> **范围与运行红线（D2 / D3 / D7 / D8）**：所有镜像与容器必须 100% 在本地 Docker 中构建与运行；全部服务必须严格单版本运行并原地替换；本计划确认后需求与范围完全锁定，执行过程严禁发散需求或变更范围；严禁修改 `docs/wiki/**` 任何正文。

---

## 一、最佳根治架构方案（四大支柱）

本方案不通过把所有业务表合并进 `omni-master`（会破坏微服务数据库隔离与 `@ServiceDataScope` 边界），也不靠人工口头约定同步，而是通过**四根工程支柱**从根源消除「IA 归属分裂、基础资料四套表示、物料双写、客商三写 409、参照数据无 UI、脚手架缺依赖与孤立前端」全部 6 类真问题：

```mermaid
flowchart LR
    CRM["omni-crm<br/>crm_customer"] -- "crm-domain-out-0<br/>ReliableMessageRelay" --> MQ["RocketMQ"]
    SRM["omni-srm<br/>srm_supplier"] -- "srm-domain-out-0<br/>ReliableMessageRelay" --> MQ
    PROC["omni-procurement<br/>proc_material"] -- "procurement-domain-out-0<br/>ReliableMessageRelay" --> MQ
    MQ --> MASTER["omni-master<br/>MasterSourceSyncConsumer + md_sync_inbox<br/>md_sku / md_partner / md_source_mapping / md_match_review"]
    MASTER -- "Feign 权威映射" --> SALES["omni-sales<br/>结构化 409 + 引导补齐"]
    MASTER -- "Feign 权威映射" --> MFG["omni-manufacturing<br/>显式 unmappedSupplyWarnings"]
    BASE["omni-base<br/>字典与编码 (proc_material_unit / asset_category)"] -- "受控下拉校验" --> MASTER
    BASE -- "受控下拉校验" --> ASSET["omni-asset<br/>categoryCode 绑定字典"]
```

### 支柱 1：Hub-and-Spoke 主数据真值 + RocketMQ 事件驱动自动收敛（治本解决双写/三写）
- **明确主数据归属**：`omni-master` 作为跨模块共享实体（法人 `md_legal_entity`、标准 SKU `md_sku` + 单位换算 `md_unit_conversion`、统一交易伙伴 `md_partner` + 角色 `md_partner_role`、身份映射 `md_source_mapping` + 复核队列 `md_match_review`）的**唯一权威中心**；CRM / SRM / Procurement 各自仅保留领域业务扩展属性（跟进记录、风险分级、采购目录）。
- **双通道自动闭环（消灭手工双写与 409 死胡同）**：
  1. **增量自动收敛**：`omni-crm`（已有 `CustomerServiceImpl` 的 `crm-domain-out-0`）、`omni-srm`（已有 `srm-domain-out-0`）与 `omni-procurement`（补发 `procurement-domain-out-0` 的 `PROC_MATERIAL_UPSERTED` 事件，走既有 `ReliableMessageRelay` 事务外盒）统一投递领域事件；`omni-master`（`pom.xml` 已内置 `spring-cloud-starter-stream-rocketmq`）新增 `MasterSourceSyncConsumer` 与幂等消费表 `md_sync_inbox`，收到事件后自动复用 `MasterDataService.importSources()` 匹配逻辑——精准命中或首次入库直接生成 `ACTIVE` 映射与主数据档案，编码/税号冲突自动进入 `md_match_review(PENDING)` 交管理员界面裁决；
  2. **存量与人工兜底**：前端 [api/master.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/api/master.ts) 接入既有 `POST /api/master/source-mappings/import`，[source-mapping/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/master/source-mapping/index.vue) 补齐「批量导入映射」「冲突复核裁决」「来源反查」一站式界面；
  3. **下游透明化**：[SalesOrderServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java#L479-L492) 缺失映射仍严格守住 `409` 防脏单，但返回结构化 `MASTER_MAPPING_MISSING` 上下文供前端直达映射页一键补齐；[ManufacturingPlanServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-manufacturing/src/main/java/com/omni/manufacturing/service/impl/ManufacturingPlanServiceImpl.java#L323-L352) 保留 404 兼容降级但同时记入告警日志并在计划结果返回 `unmappedSupplyWarnings`，消除静默降级黑盒。

### 支柱 2：工作台 IA 归属重整 + 基础资料字典口径收敛
- **归属与命名去重**：[workspace-domains.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/utils/workspace-domains.ts#L61-L72) 将 `master` 迁入 `platform-gov`（平台与治理），原 `hr-master` 重构为 `hr-org`（人力与组织，仅含 `hr`）；四语词条与种子中将 `base` 目录名由「基础数据」精准更名为「**字典与编码**」（权限码 `base` 与 `base:dict` 保持不变，零破坏既有授权），彻底消除与「主数据」的语义冲突。
- **品类与单位受控化**：
  - 计量单位以 `sys_dict_data` 中既有 `proc_material_unit` 作为租户标准单位枚举，`omni-master` SKU 创建/编辑表单（[sku/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/master/sku/index.vue)）的 `baseUnit`、`fromUnit`、`toUnit` 改为受控下拉选择；`md_unit_conversion` 仅维护 SKU 级换算倍率；
  - [asset/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/asset/asset/index.vue#L462) 的 `categoryCode` 由自由 `<el-input>` 改为消费既有 `asset_category` 字典的 `<el-select>`；
  - SKU 的 `categoryCode` 改为消费标准物料品类字典 `md_sku_category` 下拉（允许按需在「字典与编码」扩展字典项，后端校验非空时须符合规范编码 `[A-Z0-9][A-Z0-9_-]{1,63}`），杜绝自由文本拼写漂移。

### 支柱 3：按领域归属补齐 5 类参照数据治理界面与 API
- 坚持「跨模块共享主数据归 `master`，领域专用参照数据归本域」原则：
  - **库存域（`omni-inventory`）**：新增 `WarehouseController` 暴露 `InvWarehouse` 与 `InvLocation` 查询/新建/编辑/停启用接口，新增前端独立菜单 `inventory:warehouse`（仓库与库位管理）；
  - **财务域（`omni-finance`）**：新增 `AccountController` 暴露 `FinAccount`（会计科目表）查询/新建/停启用接口，复用既有 [MultiLedgerController.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/controller/MultiLedgerController.java#L64-L84)（汇率）与 [TaxConfigurationController.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/controller/TaxConfigurationController.java#L27-L39)（税率配置），在财务侧栏既有二级分组下补齐 3 个独立治理菜单：`finance:account`（会计科目）、`finance:exchange-rate`（外币汇率）、`finance:tax-config`（税务配置）；
  - 全部通过前向 Liquibase `database/changelog/auth/0046-mdm-reference-governance-menus.yaml` + 幂等种子 + `database/seed/manifest.yaml` SHA-256 刷新落地。

### 支柱 4：脚手架目录元数据修复 + 静态防漂移 CI 门禁
- 修复 [scaffold/catalog/modules.yaml](file:///d:/工作区/Omni-Stack/scaffold/catalog/modules.yaml)：
  - `sales`、`manufacturing`、`procurement` 显式声明 `master` 到 `dependencies`（与 `SalesOrderServiceImpl`、`ManufacturingPlanServiceImpl`、`OpeningStockClient` 的真实 Feign 依赖 100% 对齐）；
  - 为全部 7 个 ERP 模块（`master`、`inventory`、`finance`、`sales`、`manufacturing`、`project`、`hr`）补齐完整非空的 `frontend.viewGlobs`、`componentGlobs`、`apiGlobs`、`i18nPrefixes`；
  - 新增 `scaffold/presets/erp-full.yaml` 覆盖全栈 ERP 模块闭包（保持原 `core`/`workflow`/`crm`/`supply-chain`/`full` 兼容不破坏既有预设断言）；
- 在 [tools/omni-cli/test/catalog.test.ts](file:///d:/工作区/Omni-Stack/tools/omni-cli/test/catalog.test.ts) 新增**静态防漂移测试**：自动扫描所有 `omni-*/src/main/**/*Client*.java` 中的 `@FeignClient(name = "omni-xxx")` 与 `omni-frontend/src/views/<mod>`，强制校验 `modules.yaml` 不得遗漏任何真实 Feign 依赖或前端目录 glob。

---

## 二、硬性交付纪律（D1–D8，全部为不可违背红线）

- **D1 完备验收**：每个 Step、每个 WP、以及全局总验收均同时包含可判定通过条件与可直接复制执行的验收命令/人工走查步骤；禁止出现没有验收证明的实施项。
- **D2 全容器化运行与本地 Docker 唯一构建**：
  - **所有镜像和运行容器都必须在本地 Docker 中构建、启动与验证**——包括全部后端微服务、前端、数据库、中间件（MySQL / Redis / Nacos / RocketMQ / XXL-JOB）、数据库迁移器以及构建/测试工具容器；
  - 严禁在宿主机直接启动 Spring Boot、Vite、Node、Java 或任何应用/中间件进程，严禁宿主机直接执行 `npm` / `npx` / `node` / `mvn` / `mvnw`；
  - 标准运行项目固定为 `omni-stack`（默认端口固定：前端 3000、MySQL 3306、后端 8100–8107 等，禁止端口漂移或另起第二套并行栈）；工具执行项目固定为 `omni-stack-tools`：
    - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend <命令>`
    - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend <命令>`
    - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli <命令>`
    - `docker compose -p omni-stack --profile full run --rm omni-db-migrator`
- **D3 严格单版本运行与原地替换（单向前向推进）**：
  - 全系统**任意时刻必须处于唯一单版本运行态**：每个服务在本地 Docker 中仅允许存在 **1 个运行容器实例**与 **1 个 `:latest` 镜像**，零旧版本镜像、零 `<none>` 悬空镜像、零版本化目录或版本化容器名；
  - 每次交付受影响服务前先记录旧镜像 ID，在 `omni-stack` 原地重建并 `--force-recreate` 替换唯一运行容器，核验运行容器 Image ID 与最新 `:latest` 镜像 ID 严格一致后**立即删除旧镜像 ID 并清理残留退出工具容器**；
  - **严禁设计或保留任何多版本并存、蓝绿部署、灰度双栈或镜像回退机制**，遇到问题只走「修改代码 → Docker 重建 → 原地替换」单向前向修复。
- **D4 WP 分包 + 代码级 Step**：6 个 WP 各具独立可交付价值，每个 Step 精确到文件路径、类/函数/组件/迁移文件名与改动原因。
- **D5 强制交接读写**：每 WP、每 Step 开始前读取 `docs/plans/mdm-governance/handoff.md` 与 `progress.md`；完成后追加结构化记录（`ID` / `状态(PASSED|BLOCKED)` / `结论` / `改动文件清单` / `验证结果` / `遗留问题` / `下一步前置条件`）。
- **D6 三级验收互不重叠**：
  - **Step 级（L1）**：只验本 Step 改动模块的局部单测/编译/迁移语法，不跑全量 reactor、不重建运行容器；
  - **WP 级（L2）**：验本 WP 跨 Step 集成、执行迁移（如含 DB）、原地重建替换本 WP 受影响容器并清理旧镜像、完成本 WP 页面/接口实测；
  - **全局级（L3）**：全部 WP 完成后执行一次全后端 `./mvnw clean install`、全前端 6 门禁、CLI 全测、跨模块全链路端到端走查、Docker 单版本卫生审计与 D7/D8 终检。
- **D7 禁改 Wiki**：严禁修改 `docs/wiki/**` 任何正文；设计规范写至 `docs/design/mdm-governance.md`，实施交接写至 `docs/plans/mdm-governance/`。
- **D8 范围锁定与零发散纪律**：
  - 本计划一经用户确认，**全部 6 个 WP / 21 个 Step、受影响模块边界、以及第六节「刻意不做的事」立即进入锁定态**；
  - 执行过程中**严禁发散需求或自行变更范围**：不得顺手新增计划外功能、不得顺手重构计划外模块、不得擅自扩大迁移/权限/前端改动面、不得降低或跳过任何 Step/WP 的既定验收标准；
  - 若执行中遇到未预见的真实技术阻塞（例如未料到的表结构/契约冲突或既有测试失败），**严禁私自扩 scope 或绕过**，必须立即按 D5 在 `handoff.md` 标记该 Step 为 `BLOCKED`、写明根因与最小影响面并暂停向用户汇报确认后再执行。

---

## 三、WP 总表

| WP 编号 | 目标 | 是否含后端/DB改动 | 前置 WP | 独立验收点（可交付价值） | Step 数 |
| --- | --- | --- | --- | --- | --- |
| **WP-MDM-01** | 治理规范建账 + `modules.yaml` 7 模块依赖/前端 glob 修复 + CLI 防漂移门禁 | 否（CLI + 脚手架目录 + 文档） | 无 | `docs/design/mdm-governance.md` 与账本落盘；`sales`/`manufacturing`/`procurement` 补齐 `master` 依赖；7 个 ERP 模块 `viewGlobs`/`apiGlobs` 齐备；CLI 防漂移测试与 `erp-full` 预设生成全绿 | 3 |
| **WP-MDM-02** | IA 归属重整（`master` 入平台域、`base` 改名「字典与编码」）+ 资产/SKU 品类与单位字典收敛 | 轻度（`MasterRequests` 编码校验 + Liquibase `0045`/`0003` + 种子） | WP-MDM-01 | 工作台 `apps` 目录中 `master` 归属「平台与治理」，`base` 显示「字典与编码」；资产页 `categoryCode` 绑 `asset_category` 下拉；SKU 表单 `baseUnit`/换算单位绑 `proc_material_unit` 下拉；迁移 + `omni-master` 与 `omni-frontend` 单版本原地替换 | 4 |
| **WP-MDM-03** | 来源映射前端批量导入闭环 + 销售 409 可恢复引导 + 制造未映射显式告警 | 是（`omni-sales` + `omni-manufacturing` + 前端） | WP-MDM-02 | 前端 `source-mapping` 页可直接调用 `/api/master/source-mappings/import` 批量导入并裁决复核；销售 409 返回结构化错误码且前端直达映射页；制造计划返回 `unmappedSupplyWarnings` 消除静默降级；受影响 3 服务单版本原地替换 | 4 |
| **WP-MDM-04** | RocketMQ 事件驱动主数据自动收敛（CRM 客户 / SRM 供应商 / 采购物料 → `omni-master`） | 是（`omni-procurement` + `omni-master` + Liquibase `md_sync_inbox`） | WP-MDM-03 | 新建/更新 CRM 客户、SRM 审批通过供应商、采购物料时，经 `ReliableMessageRelay` → RocketMQ → `MasterSourceSyncConsumer` 幂等自动建立 `md_partner`/`md_sku` 与 `ACTIVE` 映射（冲突自动进 `md_match_review`）；受影响服务单版本原地替换 | 4 |
| **WP-MDM-05** | 补齐 5 类参照数据治理接口与前端菜单（仓库/库位、会计科目、外币汇率、税务配置） | 是（`omni-inventory` + `omni-finance` + Liquibase `0046` + 种子 + 前端） | WP-MDM-02 | 新增 `inventory:warehouse`、`finance:account`、`finance:exchange-rate`、`finance:tax-config` 4 个独立菜单页及对应后端受权 CRUD；租户可在界面完整维护 5 类参照数据；迁移 + 受影响 3 服务单版本原地替换 | 4 |
| **WP-MDM-06** | 全局端到端总验收、跨模块业务闭环实测与单版本卫生审计 | 否 | WP-MDM-04 & WP-MDM-05 | 后端全量 `./mvnw clean install` + 前端 6 门禁 + CLI 全测 + 浏览器全链路闭环（新建客户→自动映射→销售下单 0 报错；新建采购物料→自动映射→MRP 0 告警；5 类参照数据维护）+ 全量 Docker 单版本卫生审计 + `docs/wiki/**` 0 改动 + D8 零越界复核 | 2 |

---

## 四、逐 WP 展开（21 个代码级 Step）

### WP-MDM-01：治理规范建账 + 脚手架目录修复 + CLI 防漂移门禁

- **WP 目标与可交付价值**：固化主数据治理架构真相文档与交接账本，一次性补全 `scaffold/catalog/modules.yaml` 中 7 个 ERP 模块缺失的 `master` 依赖与前端 `viewGlobs`/`apiGlobs`，并把「Feign 依赖与前端目录不得漏登」做成 CLI 自动化测试门禁。
- **前置读取清单（D5）**：
  1. [scaffold/catalog/modules.yaml](file:///d:/工作区/Omni-Stack/scaffold/catalog/modules.yaml)：核对 `master`、`inventory`、`finance`、`sales`、`manufacturing`、`project`、`hr`、`procurement`、`asset` 条目；
  2. [tools/omni-cli/src/catalog.ts](file:///d:/工作区/Omni-Stack/tools/omni-cli/src/catalog.ts#L268-L303)：确认 `resolveModuleClosure` 闭包展开规则；
  3. [tools/omni-cli/test/catalog.test.ts](file:///d:/工作区/Omni-Stack/tools/omni-cli/test/catalog.test.ts) 与 [presets.test.ts](file:///d:/工作区/Omni-Stack/tools/omni-cli/test/presets.test.ts)：确认现有 CLI 目录与预设校验断言。

#### WP-MDM-01-S01：初始化治理规范文档与交接账本
- **目标**：落盘主数据权威边界文档 `docs/design/mdm-governance.md` 与 `docs/plans/mdm-governance/{progress.md,handoff.md}`。
- **代码级实现**：
  - **新增** `docs/design/mdm-governance.md`（放在 `docs/design/`，不碰 `docs/wiki/**`）：明确主数据权威矩阵（`omni-master` vs `omni-base` vs 业务域参照表）、事件驱动收敛契约（CRM/SRM/Procurement → Master）、409/告警语义规范及参照数据治理清单。
  - **新增** `docs/plans/mdm-governance/progress.md` 与 `docs/plans/mdm-governance/handoff.md`。
- **前置读取**：[docs/plans/mdm-governance/plan.md](file:///d:/工作区/Omni-Stack/docs/plans/mdm-governance/plan.md)。
- **Step 局部验收**：
  - **验收标准**：3 份文档均非空，`mdm-governance.md` 包含权威归属表与事件契约表。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node -e "const fs=require('fs'); for(const p of ['/source/docs/design/mdm-governance.md','/source/docs/plans/mdm-governance/progress.md','/source/docs/plans/mdm-governance/handoff.md']){ if(!fs.readFileSync(p,'utf8').trim()) process.exit(1); } console.log('MDM_01_S01_OK');"
    ```
- **交接记录**：写入 `docs/plans/mdm-governance/handoff.md` 与 `progress.md`。

#### WP-MDM-01-S02：修复 `scaffold/catalog/modules.yaml` 依赖与 7 个 ERP 模块前端 globs + 新增 `erp-full` 预设
- **目标**：消除生成工程缺失 `omni-master` 与遗留孤立前端页面的缺陷。
- **代码级实现**：
  - **修改** [scaffold/catalog/modules.yaml](file:///d:/工作区/Omni-Stack/scaffold/catalog/modules.yaml)：
    - `sales.dependencies` 增加 `master`、`crm`；`manufacturing.dependencies` 增加 `master`、`inventory`、`procurement`；`procurement.dependencies` 增加 `master`（对齐 [OpeningStockClient.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-procurement/src/main/java/com/omni/procurement/client/OpeningStockClient.java#L13)）；`asset.optionalModules` 中的 `master` 保持明确说明或随 `procurement` 传递闭包自动纳入；
    - 为 `master`、`inventory`、`finance`、`sales`、`manufacturing`、`project`、`hr` 全部 7 个模块补齐真实 `frontend.viewGlobs`（`omni-frontend/src/views/<mod>`）、`componentGlobs`（如 `omni-frontend/src/components/<mod>` 存在时列出）、`apiGlobs`（`omni-frontend/src/api/<mod>*.ts`）；
    - 为 `master.mq.consumers` 登记 `crm-domain-event`、`srm-domain-event`、`procurement-domain-event`（提前对齐 WP-MDM-04）。
  - **新增** `scaffold/presets/erp-full.yaml`：声明完整 ERP 预设（包含 `crm`、`asset`、`master`、`inventory`、`finance`、`sales`、`manufacturing`、`project`、`hr` 与全部基础设施），不改动既有 5 个预设避免破坏现有预设回归测试。
- **前置读取**：`handoff.md`（S01 结论）、[scaffold/catalog/modules.yaml](file:///d:/工作区/Omni-Stack/scaffold/catalog/modules.yaml)。
- **Step 局部验收**：
  - **验收标准**：CLI 目录校验与预设闭包测试通过，`resolveModuleClosure(catalog, ['sales'])` 与 `resolveModuleClosure(catalog, ['manufacturing'])` 均包含 `'master'`。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm test -- test/catalog.test.ts test/presets.test.ts
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（记录更新后的 7 模块 `dependencies` 与 `viewGlobs`/`apiGlobs` 清单）。

#### WP-MDM-01-S03：在 CLI 测试中固化 Feign 依赖与前端目录防漂移门禁
- **目标**：防止后续新增跨服务 Feign 调用或前端业务页面时再次漏写 `modules.yaml`。
- **代码级实现**：
  - **修改** [tools/omni-cli/test/catalog.test.ts](file:///d:/工作区/Omni-Stack/tools/omni-cli/test/catalog.test.ts)：新增 2 条自动化防漂移用例：
    1. 扫描 `omni-backend/omni-*/src/main/**/*Client*.java` 中全部 `@FeignClient(name = "omni-xxx")` 调用，断言目标服务 `xxx`（排除自身与核心必选 `auth`/`base`）必须出现在该模块 `modules.yaml` 的 `dependencies` 或 `optionalModules` 中；
    2. 扫描 `omni-frontend/src/views/<mod>`，断言凡是目录中存在真实视图文件的业务模块，其在 `modules.yaml` 中的 `frontend.viewGlobs` 与 `frontend.apiGlobs` 均不得为空数组 `[]`。
- **前置读取**：`handoff.md`（S02 结论）、[tools/omni-cli/test/catalog.test.ts](file:///d:/工作区/Omni-Stack/tools/omni-cli/test/catalog.test.ts)。
- **Step 局部验收**：
  - **验收标准**：新增 2 条防漂移门禁断言通过，0 遗漏服务依赖、0 空 `viewGlobs`/`apiGlobs`。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm test -- test/catalog.test.ts
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-01 总体验收（L2）
- **验什么**：CLI 全量测试套件（含 `preset-generator.test.ts` 验证生成的 `erp-full` 与 `sales` 工程包含 `omni-master` 与对应前端文件）+ 前端 `deployment-modules.test.ts` 回归。
- **不验什么**：不跑 Java Maven 构建（本 WP 无 Java 代码变动）；不重建运行容器。
- **验收标准**：CLI 全量 `npm test` 退出码 `0`；前端 `deployment-modules.test.ts` 与 `menu-generation.test.ts` 退出码 `0`。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm test
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/deployment-modules.test.ts tests/navigation/menu-generation.test.ts
  ```

---

### WP-MDM-02：IA 归属重整（`master` 入平台域、`base` 更名）+ 品类/单位受控字典收敛

- **WP 目标与可交付价值**：消除「基础数据（`base`）」与「主数据（`master`）」的命名歧义和错误域归属；终结资产 `categoryCode` 与主数据 SKU `baseUnit`/`categoryCode` 自由文本失控，全部收敛到标准字典下拉与后端格式校验。
- **前置读取清单（D5）**：
  1. `docs/plans/mdm-governance/handoff.md`（WP-MDM-01 结论）；
  2. [workspace-domains.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/utils/workspace-domains.ts#L40-L85) 与 [workspace-domains.test.ts](file:///d:/工作区/Omni-Stack/omni-frontend/tests/navigation/workspace-domains.test.ts)；
  3. [asset/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/asset/asset/index.vue#L458-L485)、[sku/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/master/sku/index.vue)、[MasterRequests.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/dto/MasterRequests.java#L100-L132)；
  4. [scripts/sql/seed/base.sql](file:///d:/工作区/Omni-Stack/scripts/sql/seed/base.sql#L85-L160)（核对 `proc_material_unit` 与 `asset_category` 字典键值）。

#### WP-MDM-02-S01：工作台业务域重整（`master` 迁入 `platform-gov`）与 `base` 菜单更名为「字典与编码」
- **目标**：从信息架构与四语文案上彻底分离「主数据治理（`master`）」与「字典与编码（`base`）」，并将 `master` 归入平台治理域。
- **代码级实现**：
  - **修改** [workspace-domains.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/utils/workspace-domains.ts#L61-L73)：将 `'master'` 从 `hr-master` 移至 `platform-gov.moduleCodes`（`['master', 'system', 'base', 'monitor', 'job', 'workflow']`），原 `hr-master` 重构为 `hr-org`（`titleKey: 'workspace.domains.hrOrg'`，`moduleCodes: ['hr']`）。
  - **修改** 四语 locale 文件 `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`：
    - 将 `menu.base`（`base` 根菜单名）由「基础数据 / Basic Data」精准更新为「字典与编码 / Dictionaries & Codes / 辞書・コード / 사전 및 코드」；
    - 将 `workspace.domains.hrOrg` 补齐四语（「人力与组织 / HR & Organization / 人事・組織 / 인사 및 조직」），保留旧键兼容或同步更新 [workspace-domains.test.ts](file:///d:/工作区/Omni-Stack/omni-frontend/tests/navigation/workspace-domains.test.ts)。
  - **新增** `database/changelog/auth/0045-rename-base-menu-label.yaml`（纳入 `db.changelog-auth.yaml`）：前向执行 `UPDATE sys_permission SET permission_name = '字典与编码' WHERE permission_code = 'base'`（仅改中文显示名，不改 `permission_code`）。
  - **修改** [scripts/sql/seed/auth.sql](file:///d:/工作区/Omni-Stack/scripts/sql/seed/auth.sql#L113)：将 id=50 `base` 的 `permission_name` 同步更新为 `'字典与编码'`，并立即刷新 `database/seed/manifest.yaml` 中 `auth.sql` 的 SHA-256 校验和，确保本 WP 自包含闭合、不留跨 WP 悬空状态。
- **前置读取**：`handoff.md`（WP-MDM-01 结论）、[workspace-domains.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/utils/workspace-domains.ts)。
- **Step 局部验收**：
  - **验收标准**：`workspace-domains.test.ts`、`ui:i18n:parity`、`ui:i18n:check` 全绿；`resolveWorkspaceDomain('master') === 'platform-gov'` 且 `resolveWorkspaceDomain('hr') === 'hr-org'`。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/workspace-domains.test.ts
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:parity
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:check
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-02-S02：资产台账 `categoryCode` 收敛至既有 `asset_category` 字典下拉
- **目标**：消除 [asset/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/asset/asset/index.vue#L462) 已有 `asset_category` 字典却使用自由 `<el-input>` 的割裂问题。
- **代码级实现**：
  - **修改** [asset/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/asset/asset/index.vue)：
    - 通过既有字典工具 `useDictOptions('asset_category')`（或 `getDictDataByType('asset_category')`）加载资产品类选项；
    - 将 L462 `<el-input v-model="form.categoryCode" maxlength="64" />` 替换为 `<el-select v-model="form.categoryCode" filterable clearable style="width: 100%">`，列表展示列同步用字典标签渲染（未知历史值安全回退原编码，不丢数据）；
    - 检索条件区同步提供 `asset_category` 下拉筛选。
  - **新增** `omni-frontend/tests/base/asset-category-dict.test.ts`（`node:test`）：断言 `views/asset/asset/index.vue` 消费 `asset_category` 字典且不再用裸 `<el-input v-model="form.categoryCode"`。
- **前置读取**：`handoff.md`（S01 结论）、[asset/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/asset/asset/index.vue)、[tests/base/dict-options.test.ts](file:///d:/工作区/Omni-Stack/omni-frontend/tests/base/dict-options.test.ts)。
- **Step 局部验收**：
  - **验收标准**：`asset-category-dict.test.ts` 与 `dict-options.test.ts` 全绿；`vue-tsc` 0 错误。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npx vue-tsc -b --noEmit
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/base/asset-category-dict.test.ts tests/base/dict-options.test.ts
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-02-S03：主数据 SKU `baseUnit` / 换算单位与 `categoryCode` 字典受控 + 后端格式校验
- **目标**：终结 SKU 与单位换算的自由文本输入，收敛到标准单位字典 `proc_material_unit` 与物料品类字典 `md_sku_category`（并支持关联既有采购品类编码）。
- **代码级实现**：
  - **修改** [scripts/sql/seed/base.sql](file:///d:/工作区/Omni-Stack/scripts/sql/seed/base.sql)：新增标准字典类型 `md_sku_category`（初始化常用标准编码：`RAW_MATERIAL`、`COMPONENT`、`FINISHED_GOOD`、`CONSUMABLE`、`IT_HARDWARE`、`OFFICE_SUPPLY`），并在 `database/changelog/base/` 新增前向迁移 `0003-md-sku-category-dict.yaml`；同步刷新 `database/seed/manifest.yaml`。
  - **修改** [MasterRequests.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/dto/MasterRequests.java#L100-L130)：为 `baseUnit`、`fromUnit`、`toUnit` 增加 `@Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{0,31}")`，为非空 `categoryCode` 增加 `@Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{1,63}")`，并在 `MasterDataServiceImpl` 写入前统一 `.trim().toUpperCase(Locale.ROOT)` 标准化；补充单元测试 `MasterDataServiceValidationTest.java`。
  - **修改** [views/master/sku/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/master/sku/index.vue)：
    - 加载 `proc_material_unit` 与 `md_sku_category` 字典选项；
    - 新建/编辑 SKU 弹窗中的 `baseUnit` 与 `categoryCode`、单位换算弹窗中的 `fromUnit` 与 `toUnit` 全部改为 `<el-select filterable>`（绑定字典值，保留已有历史值回显），消除大小写与拼写漂移。
- **前置读取**：`handoff.md`（S02 结论）、[MasterRequests.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/dto/MasterRequests.java)、[views/master/sku/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/master/sku/index.vue)。
- **Step 局部验收**：
  - **验收标准**：`omni-master` 单测全绿（含小写/非法字符拦截测试）；前端 `vue-tsc` 0 错误。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-master -am test
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npx vue-tsc -b --noEmit
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-02-S04：执行字典迁移并原地替换 `omni-master` 与 `omni-frontend`
- **目标**：在本地 `omni-stack` 中将 WP-MDM-02 后端字典迁移、主数据服务校验与前端页面全部原地生效。
- **代码级实现**：无业务源码改动；执行 `omni-db-migrator`、原地重建替换 `omni-master` 与 `omni-frontend` 并清理旧镜像与悬空镜像。
- **前置读取**：`handoff.md`（S03 结论）。
- **Step 局部验收**：
  - **验收标准**：`omni-db-migrator` 退出码 `0`；`omni-master` 与 `omni-frontend` 运行容器镜像 ID 严格等于最新 `:latest` 且旧镜像已删除。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack --profile full run --rm omni-db-migrator
    foreach ($svc in @("omni-master","omni-frontend")) {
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
- **交接记录**：写入 `handoff.md` 与 `progress.md`（记录两个新镜像 ID）。

#### WP-MDM-02 总体验收（L2）
- **验什么**：前端全量 5 门禁（`build` / `lint` / `test:unit` / `ui:i18n:parity` / `ui:i18n:check`）+ 浏览器走查工作台 `apps` 目录域归属、资产新增弹窗品类下拉、SKU 新建弹窗单位/品类下拉。
- **不验什么**：不重复 S04 的容器构建与迁移命令。
- **验收标准**：前端 5 门禁全绿；浏览器确认 `master` 在「平台与治理」域、`base` 标题为「字典与编码」、资产与 SKU 表单均无自由文本品类/单位输入框。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npm run build && npm run lint && npm run test:unit && npm run ui:i18n:parity && npm run ui:i18n:check"
  ```

---

### WP-MDM-03：来源映射前端导入闭环 + 销售 409 可恢复引导 + 制造未映射显式告警

- **WP 目标与可交付价值**：彻底打通存量与人工来源映射的界面操作（前端正式消费 `/api/master/source-mappings/import`），把销售下单 409 从死胡同变为可一键恢复的引导流，并消除制造 MRP 侧的无声静默降级。
- **前置读取清单（D5）**：
  1. `docs/plans/mdm-governance/handoff.md`（WP-MDM-02 结论）；
  2. [SourceMappingController.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/controller/SourceMappingController.java) 与 [MasterRequests.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/dto/MasterRequests.java#L160-L205)；
  3. [SalesOrderServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java#L479-L492) 与 [ManufacturingPlanServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-manufacturing/src/main/java/com/omni/manufacturing/service/impl/ManufacturingPlanServiceImpl.java#L315-L360)；
  4. [api/master.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/api/master.ts) 与 [views/master/source-mapping/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/master/source-mapping/index.vue)。

#### WP-MDM-03-S01：前端接入 `/api/master/source-mappings/import` 并补齐批量导入与单条补录 UI
- **目标**：消灭「后端有导入接口但前端无调用方」的断链。
- **代码级实现**：
  - **修改** [api/master.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/api/master.ts#L188-L203)：新增类型 `MasterSourceImportItem`、`MasterSourceImportRequest`、`MasterSourceImportResult` 与导出函数 `importSourceMappings(data: MasterSourceImportRequest)`（调用 `POST /master/source-mappings/import`）。
  - **修改** [views/master/source-mapping/index.vue](file:///d:/工作区/Omni-Stack/omni-frontend/src/views/master/source-mapping/index.vue)：
    - 在顶部操作区增加受 `v-permission="'master:mapping:import'"` 保护的「导入来源映射」按钮与弹窗（支持选择来源域 `CRM`/`SRM`/`PROCUREMENT`、来源类型 `CUSTOMER`/`SUPPLIER`/`MATERIAL`、填入单条或多行来源 ID/编码/名称/税号，提交后实时展示 `createdCount`/`matchedCount`/`reviewCount` 并自动刷新待复核列表）；
    - 支持路由 query 参数预填（如 `/admin/master/source-mapping?domain=CRM&type=CUSTOMER&sourceId=101` 自动弹出预填导入框，供销售页 409 引导跳转）。
  - **修改** 四语 locale 文件：在 `master` 下补齐导入弹窗相关词条。
  - **新增** `omni-frontend/tests/base/master-source-mapping-import.test.ts`（`node:test`）：断言 `api/master.ts` 导出 `importSourceMappings` 指向 `/master/source-mappings/import`，且 `views/master/source-mapping/index.vue` 声明 `v-permission="'master:mapping:import'"` 并调用该方法。
- **前置读取**：`handoff.md`（WP-MDM-02 结论）、[SourceMappingController.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/controller/SourceMappingController.java)。
- **Step 局部验收**：
  - **验收标准**：`master-source-mapping-import.test.ts`、`ui:i18n:parity`、`ui:i18n:check`、`vue-tsc` 全绿。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npx vue-tsc -b --noEmit
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/base/master-source-mapping-import.test.ts
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npm run ui:i18n:parity && npm run ui:i18n:check"
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-03-S02：销售下单 409 结构化提示与前端一键跳转补建映射
- **目标**：当历史或未同步的 CRM 客户触发 409 时，给出明确错误码与直达补齐路径，不再让业务员卡死。
- **代码级实现**：
  - **修改** [SalesOrderServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java#L479-L492)：缺失映射时仍抛 `BusinessException(409, ...)`，消息携带稳定标识 `MASTER_MAPPING_MISSING:CRM:CUSTOMER:<customerId>`（同步补充 `SalesOrderServiceImplTest` 断言）。
  - **修改** `omni-frontend/src/views/sales/order/index.vue`（及 `quote/index.vue` 若涉及客户解析）：捕获 409 且识别 `MASTER_MAPPING_MISSING` 语义时，弹出带「前往主数据补齐映射」操作按钮的提示框，点击跳转 `/admin/master/source-mapping?domain=CRM&type=CUSTOMER&sourceId=...`（无 `master:mapping:import` 权限时仅提示联系主数据管理员，不暴露死链）。
- **前置读取**：`handoff.md`（S01 结论）、[SalesOrderServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-sales/src/main/java/com/omni/sales/service/impl/SalesOrderServiceImpl.java#L479-L492)。
- **Step 局部验收**：
  - **验收标准**：`omni-sales` 单元测试全绿；前端 `vue-tsc` 0 错误。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-sales -am test
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npx vue-tsc -b --noEmit
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-03-S03：制造 MRP 取消静默降级，显式记录日志并返回 `unmappedSupplyWarnings`
- **目标**：保持制造在途匹配对未映射采购物料的 404 容错，但不再无声掩盖数据孤岛。
- **代码级实现**：
  - **修改** [ManufacturingPlanServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-manufacturing/src/main/java/com/omni/manufacturing/service/impl/ManufacturingPlanServiceImpl.java#L316-L358) 与 `ManufacturingDtos.java`：
    - 当 `resolveSku` 对 `materialId` 与 `materialCode` 均返回 `Optional.empty()` 时，记录 `@Slf4j` 结构化 `log.warn("MRP 采购在途物料未建立主数据 SKU 映射: tenantId={}, materialId={}, materialCode={}", ...)`，并将该条目加入 `PlanView.unmappedSupplyWarnings`（非持久化派生告警列表，零 DB 变更）；
    - 在 `omni-manufacturing` 单测中补充未映射物料触发 `unmappedSupplyWarnings` 非空的断言。
  - **修改** `omni-frontend/src/views/manufacturing/plan/index.vue`：当计划结果 `unmappedSupplyWarnings.length > 0` 时展示可关闭的 `<el-alert type="warning">`，提示未映射物料编码并提供跳转 `/admin/master/source-mapping` 链接。
- **前置读取**：`handoff.md`（S02 结论）、[ManufacturingPlanServiceImpl.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-manufacturing/src/main/java/com/omni/manufacturing/service/impl/ManufacturingPlanServiceImpl.java#L315-L360)。
- **Step 局部验收**：
  - **验收标准**：`omni-manufacturing` 单测全绿（含新增 `unmappedSupplyWarnings` 断言）；前端 `vue-tsc` 0 错误。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-manufacturing -am test
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npx vue-tsc -b --noEmit
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-03-S04：原地构建替换 `omni-sales`、`omni-manufacturing`、`omni-frontend` 并实测导入闭环
- **目标**：在 `omni-stack` 原地交付 WP-MDM-03 全部 3 个受影响服务并清理旧镜像。
- **代码级实现**：无源码改动；执行三服务原地重建替换与镜像校验。
- **前置读取**：`handoff.md`（S03 结论）。
- **Step 局部验收**：
  - **验收标准**：`omni-sales`、`omni-manufacturing`、`omni-frontend` 全部健康（`healthy`/运行中），容器运行镜像 ID 严格等于最新 `:latest`，旧镜像均已清理。
  - **验收步骤**：
    ```powershell
    foreach ($svc in @("omni-sales","omni-manufacturing","omni-frontend")) {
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
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-03 总体验收（L2）
- **验什么**：前端 5 门禁 + 浏览器实测 `/admin/master/source-mapping` 弹窗导入一条 CRM 客户映射并返回 `200`、反查解析命中、以及制造计划页告警组件渲染正常。
- **不验什么**：不重复 S04 的容器重建命令。
- **验收标准**：前端 5 门禁全绿；浏览器实测通过且 Console 0 报错。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npm run build && npm run lint && npm run test:unit && npm run ui:i18n:parity && npm run ui:i18n:check"
  ```

---

### WP-MDM-04：RocketMQ 事件驱动主数据自动收敛（从根源消除双写与三写）

- **WP 目标与可交付价值**：让 CRM 客户、SRM 审批通过供应商、采购物料的新增与变更通过既有的 Transactional Outbox（`ReliableMessageRelay`）+ RocketMQ 自动投递给 `omni-master`，经幂等消费表 `md_sync_inbox` 自动建立或更新 `md_partner` / `md_sku` 与 `md_source_mapping`（冲突自动落入复核队列），从根源告别人工双写与三写。
- **前置读取清单（D5）**：
  1. `docs/plans/mdm-governance/handoff.md`（WP-MDM-03 结论）；
  2. [docs/mq-reliability.md](file:///d:/工作区/Omni-Stack/docs/mq-reliability.md)（确认 `ReliableMessageRelay.send(bindingName, payload, tenantId, eventId)` 规范）；
  3. `omni-crm` `CustomerServiceImpl.java`、`omni-srm` `SupplierServiceImpl.java`、`omni-procurement` `MaterialServiceImpl.java`（确认已有与待补充的事件载荷字段）；
  4. `omni-master` `pom.xml`、`application.yml`、`MasterTenantTablePolicy.java`、`database/changelog/master/db.changelog-master.yaml`。

#### WP-MDM-04-S01：在 `omni-master` 新增幂等收件箱表 `md_sync_inbox` 与内部同步服务
- **目标**：确保 RocketMQ 重复投递或并发事件下主数据自动同步严格幂等、租户隔离且不污染 `sys_mq_message`。
- **代码级实现**：
  - **新增** `database/changelog/master/0003-md-sync-inbox.yaml`（并在 `db.changelog-master.yaml` 引入）：创建 `md_sync_inbox`（`id`、`tenant_id`、`event_id`、`source_domain`、`source_type`、`source_id`、`status`、`create_time`，唯一约束 `uk_md_sync_inbox_tenant_event(tenant_id, event_id)`）。
  - **修改** [MasterTenantTablePolicy.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-master/src/main/java/com/omni/master/security/MasterTenantTablePolicy.java)：纳入 `md_sync_inbox` 到 `md_*` 租户拦截策略。
  - **新增** `MdSyncInbox.java`、`MdSyncInboxMapper.java` 与 `MasterSourceSyncService` / `MasterSourceSyncServiceImpl`：
    - 接收 `(tenantId, eventId, sourceDomain, sourceType, sourceId, code, name, taxNo, baseUnit, categoryCode)`；
    - 在同一事务内先尝试插入 `md_sync_inbox`（冲突即幂等跳过），再以显式 `ServiceIdentityContext` 调用既有 `MasterDataService.importSources(...)`（自动完成建档、建映射或转入 `md_match_review(PENDING)`），并在 `finally` 清理 `ServiceIdentityContext`。
  - **新增** `MasterSourceSyncServiceTest.java`：验证首次同步生成 `ACTIVE` 映射、重复 `eventId` 幂等跳过、编码冲突落入 `md_match_review`。
- **前置读取**：`handoff.md`（WP-MDM-03 结论）、`database/changelog/master/db.changelog-master.yaml`。
- **Step 局部验收**：
  - **验收标准**：`omni-master` 单测全绿（含幂等、冲突转复核、租户隔离 3 场景）。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-master -am test
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-04-S02：采购物料补发领域事件并统一 CRM/SRM/Procurement 事件契约
- **目标**：保证三大业务源（CRM 客户、SRM 已核准供应商、采购物料）在本地事务提交时全部通过 `ReliableMessageRelay` 发出可被 `omni-master` 消费的标准化事件。
- **代码级实现**：
  - **修改** `omni-procurement` `MaterialServiceImpl.java`：在 `createMaterial` 与 `updateMaterial` 本地事务内调用既有 `reliableMessageRelay.send("procurement-domain-out-0", event, tenantId, eventId)` 发送 `PROC_MATERIAL_UPSERTED`（携带 `materialId`、`materialCode`、`materialName`、`unit`、`categoryCode`、`tenantId`、`eventId`）。
  - **核对并补齐** `omni-crm` `CustomerServiceImpl.java`（确认 `CRM_CUSTOMER_CREATED` / `UPDATED` 载荷含 `customerId`、`customerNo`、`name`、`taxNo`）与 `omni-srm` 供应商核准发布点（确认 `SRM_SUPPLIER_APPROVED` / `UPDATED` 载荷含 `supplierId`、`supplierNo`、`name`、`taxNo`）；补充对应 Service 单元测试验证 Outbox 记录落库且带显式 `tenantId`。
- **前置读取**：`handoff.md`（S01 结论）、`CustomerServiceImpl.java`、`MaterialServiceImpl.java`。
- **Step 局部验收**：
  - **验收标准**：`omni-crm`、`omni-srm`、`omni-procurement` 各自单测全绿。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-crm,omni-srm,omni-procurement -am test
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`（记录三类事件类型名与 JSON 载荷字段表）。

#### WP-MDM-04-S03：在 `omni-master` 实现 `MasterSourceSyncConsumer` 与 RocketMQ 绑定配置
- **目标**：消费 `crm-domain-event`、`srm-domain-event`、`procurement-domain-event` 三条主题，实时驱动主数据收敛。
- **代码级实现**：
  - **新增** `omni-backend/omni-master/src/main/java/com/omni/master/consumer/MasterSourceSyncConsumer.java`：声明 Spring Cloud Function `Consumer<Message<String>>` Bean（`crmCustomerSync`、`srmSupplierSync`、`procurementMaterialSync`），过滤非目标事件类型、校验 `tenantId` 与 `eventId`，委托 `MasterSourceSyncService` 执行幂等收敛。
  - **修改** `omni-backend/omni-master/src/main/resources/application.yml`（及 Nacos 配置模板 `omni-master.yml`）：配置 `spring.cloud.function.definition` 与 3 个 RocketMQ 输入绑定（独立消费者组 `omni-master-sync-group`），不影响其他服务的既有消费组。
  - **新增** `MasterSourceSyncConsumerTest.java`：验证 3 类事件反序列化、无关事件静默忽略、非法租户报文拒绝。
- **前置读取**：`handoff.md`（S02 结论）、`omni-master/src/main/resources/application.yml`。
- **Step 局部验收**：
  - **验收标准**：`omni-master` 单测全绿（含 `MasterSourceSyncConsumerTest`）。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-master -am test
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-04-S04：执行 `md_sync_inbox` 迁移并原地替换 `omni-master` / `omni-procurement`（及有改动的 `omni-crm`/`omni-srm`）
- **目标**：在本地 `omni-stack` 激活事件驱动主数据自动同步链路。
- **代码级实现**：无源码改动；执行迁移与原地容器替换。
- **前置读取**：`handoff.md`（S03 结论）。
- **Step 局部验收**：
  - **验收标准**：`omni-db-migrator` 退出码 `0`；受影响后端服务容器均 `healthy`，运行镜像 ID 与 `:latest` 一致，旧镜像已删除；启动日志显示 `omni-master` 3 个 RocketMQ 消费者订阅成功。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack --profile full run --rm omni-db-migrator
    foreach ($svc in @("omni-master","omni-procurement","omni-crm","omni-srm")) {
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
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-04 总体验收（L2）
- **验什么**：实测事件驱动自动收敛——在浏览器中于 CRM 新建一个客户（或于采购新建一个物料），等待 MQ Relay 投递后，直接进入 `/admin/master/partner`（或 `/admin/master/sku`）与 `/admin/master/source-mapping` 反查确认已自动生成 `ACTIVE` 映射与主数据记录；再用该新客户创建销售订单，确认不再出现 409。
- **不验什么**：不重复 S04 的镜像构建命令。
- **验收标准**：新客户/新物料在 15 秒内自动同步至 `omni-master`，`md_sync_inbox` 记入幂等记录，销售下单成功 0 报错。
- **验收步骤**：在浏览器按上述路径执行人工闭环验证，并查 `docker logs --tail 50 omni-stack-omni-master-1` 确认消费成功日志无异常堆栈。

---

### WP-MDM-05：补齐 5 类参照数据治理接口与前端菜单（仓库/库位、科目、汇率、税务配置）

- **WP 目标与可交付价值**：彻底消灭 `InvWarehouse`、`InvLocation`、`FinAccount`、`FinExchangeRate`、`FinTaxConfiguration`「有表无治理菜单」的运维盲区，保持严格 RBAC 权限、操作日志与四语规范。
- **前置读取清单（D5）**：
  1. `docs/plans/mdm-governance/handoff.md`（WP-MDM-02 结论）；
  2. [InventoryWarehouseService.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-inventory/src/main/java/com/omni/inventory/service/InventoryWarehouseService.java)、[InvWarehouse.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-inventory/src/main/java/com/omni/inventory/entity/InvWarehouse.java)、[InvLocation.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-inventory/src/main/java/com/omni/inventory/entity/InvLocation.java)；
  3. [FinAccount.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/entity/FinAccount.java)、[MultiLedgerController.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/controller/MultiLedgerController.java#L64-L84)、[TaxConfigurationController.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/controller/TaxConfigurationController.java)；
  4. [0044-erp-menu-ia-normalization.yaml](file:///d:/工作区/Omni-Stack/database/changelog/auth/0044-erp-menu-ia-normalization.yaml)（对齐最新权限 ID 段与迁移写法）。

#### WP-MDM-05-S01：后端补齐仓库/库位控制器（`omni-inventory`）与会计科目控制器（`omni-finance`）
- **目标**：补齐仅缺 REST 暴露层的两类参照数据 API（汇率与税务配置后端接口已就绪，直接复用）。
- **代码级实现**：
  - **新增** `omni-backend/omni-inventory/src/main/java/com/omni/inventory/controller/WarehouseController.java`：
    - `GET /api/inventory/warehouses`（`@PreAuthorize("hasAuthority('inventory:warehouse:list')")`）
    - `POST /api/inventory/warehouses` / `PUT /api/inventory/warehouses/{id}`（`@PreAuthorize("hasAuthority('inventory:warehouse:manage')")` + `@OperLog`）
    - `GET /api/inventory/warehouses/{warehouseId}/locations` / `POST /api/inventory/warehouses/{warehouseId}/locations`（同权限 + `@OperLog`）
    - 补齐 `InventoryWarehouseService` 对应方法与 `WarehouseControllerSecurityTest.java`。
  - **新增** `omni-backend/omni-finance/src/main/java/com/omni/finance/controller/AccountController.java`（及 `AccountService`/`AccountServiceImpl`）：
    - `GET /api/finance/accounts`（`@PreAuthorize("hasAuthority('finance:account:list')")`）
    - `POST /api/finance/accounts` / `PUT /api/finance/accounts/{id}/status`（`@PreAuthorize("hasAuthority('finance:account:manage')")` + `@OperLog`）
    - 补齐 `AccountControllerSecurityTest.java`。
- **前置读取**：`handoff.md`（WP-MDM-04 结论）、[InvWarehouse.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-inventory/src/main/java/com/omni/inventory/entity/InvWarehouse.java)、[FinAccount.java](file:///d:/工作区/Omni-Stack/omni-backend/omni-finance/src/main/java/com/omni/finance/entity/FinAccount.java)。
- **Step 局部验收**：
  - **验收标准**：`omni-inventory` 与 `omni-finance` 单测全绿（含新增安全与租户隔离测试）。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-inventory,omni-finance -am test
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-05-S02：新增前向权限迁移 `0046`、更新种子与 `manifest.yaml`、登记路由与四语词条
- **目标**：严格按 Omni-Stack 单一导航真值链路注册 4 个参照数据治理菜单（`inventory:warehouse`、`finance:account`、`finance:exchange-rate`、`finance:tax-config`）及对应写权限。
- **代码级实现**：
  - **新增** `database/changelog/auth/0046-mdm-reference-governance-menus.yaml`（纳入 `db.changelog-auth.yaml`）：
    - 在 `inventory` 下新增 `MENU` `inventory:warehouse` + `API` `inventory:warehouse:list` / `inventory:warehouse:manage`；
    - 在 `finance:gl` 二级分组下新增 `MENU` `finance:account` + `API` `finance:account:list` / `finance:account:manage`；
    - 在 `finance:treasury-tax` 二级分组下新增 `MENU` `finance:exchange-rate` 与 `MENU` `finance:tax-config`（复用已有 `finance:report:read`、`finance:invoice:create`、`finance:tax:read`、`finance:tax:configure`）；
    - 授予 `SUPER_ADMIN` 及对应财务/仓储管理角色。
  - **同步更新** `scripts/sql/seed/auth.sql`（或独立种子文件）并刷新 `database/seed/manifest.yaml` SHA-256 与校验断言。
  - **修改** [omni-frontend/src/constants/menu.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/constants/menu.ts)、[omni-frontend/src/router/index.ts](file:///d:/工作区/Omni-Stack/omni-frontend/src/router/index.ts)（`iconMap`）、四语 locale 文件。
- **前置读取**：`handoff.md`（S01 结论）、[0044-erp-menu-ia-normalization.yaml](file:///d:/工作区/Omni-Stack/database/changelog/auth/0044-erp-menu-ia-normalization.yaml)、`database/seed/manifest.yaml`。
- **Step 局部验收**：
  - **验收标准**：`omni-db-migrator` 迁移与种子校验退出码 `0`；前端 `menu-generation.test.ts`、`erp-menu-ia.test.ts`、`ui:i18n:parity` 全绿。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack --profile full run --rm omni-db-migrator
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend node --experimental-vm-modules --experimental-strip-types --test tests/navigation/menu-generation.test.ts tests/navigation/erp-menu-ia.test.ts
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend npm run ui:i18n:parity
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-05-S03：开发 4 个参照数据独立治理页面与 API 客户端
- **目标**：让租户管理员可通过界面维护 5 类参照数据（仓库+库位合页，科目、汇率、税务配置各独立页），所有写按钮均声明 `v-permission`。
- **代码级实现**：
  - **修改** `omni-frontend/src/api/inventory.ts` 与 `omni-frontend/src/api/finance.ts`：补充仓库/库位、会计科目、汇率（`/finance/multibook/rates`）、税务配置（`/finance/tax/configurations`）类型与请求函数。
  - **新增** 4 个独立 Vue 3 页面（严格遵循 `<script setup lang="ts">` → `<template>` → `<style scoped lang="scss">` 与中文注释）：
    1. `omni-frontend/src/views/inventory/warehouse/index.vue`（左/主表维护 `InvWarehouse`，抽屉/子表维护该仓下 `InvLocation`）；
    2. `omni-frontend/src/views/finance/account/index.vue`（会计科目表查询、新建与停启用）；
    3. `omni-frontend/src/views/finance/exchange-rate/index.vue`（按账簿查询与保存外币汇率快照）；
    4. `omni-frontend/src/views/finance/tax-config/index.vue`（查询已发布税务配置版本与受控发布新版本）。
- **前置读取**：`handoff.md`（S02 结论）、[docs/frontend-patterns.md](file:///d:/工作区/Omni-Stack/docs/frontend-patterns.md)。
- **Step 局部验收**：
  - **验收标准**：`vue-tsc`、`lint`、`ui:i18n:check`（0/0）全绿。
  - **验收步骤**：
    ```powershell
    docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npx vue-tsc -b --noEmit && npm run lint && npm run ui:i18n:check"
    ```
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-05-S04：原地替换 `omni-inventory`、`omni-finance`、`omni-frontend`
- **目标**：在 `omni-stack` 原地交付全部 5 类参照数据治理能力并清理旧镜像。
- **代码级实现**：无源码改动；执行 3 个服务原地重建替换与镜像一致校验。
- **前置读取**：`handoff.md`（S03 结论）。
- **Step 局部验收**：
  - **验收标准**：3 服务健康且运行镜像 ID 与最新 `:latest` 一致，旧镜像已删除。
  - **验收步骤**：
    ```powershell
    foreach ($svc in @("omni-inventory","omni-finance","omni-frontend")) {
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
- **交接记录**：写入 `handoff.md` 与 `progress.md`。

#### WP-MDM-05 总体验收（L2）
- **验什么**：前端全量 `build` + `test:unit` + 浏览器实测 4 个新治理菜单的列表加载、新建与停启用（0 Console/Network 报错）。
- **不验什么**：不重复 S04 的容器重建；不重复 WP-MDM-04 的 MQ 同步实测。
- **验收标准**：全量前端门禁绿；4 个新菜单在侧栏按 RBAC 准确呈现、写按钮受 `v-permission` 控制且实操保存成功。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npm run build && npm run test:unit"
  ```

---

### WP-MDM-06：全局端到端总验收（L3）与归档

- **WP 目标与可交付价值**：对全仓后端、前端、CLI 脚手架、数据库迁移、跨模块主数据闭环及 Docker 单版本卫生做最终一次性签收。
- **前置读取清单（D5）**：`docs/plans/mdm-governance/progress.md` 与 `handoff.md`（确认 WP-MDM-01 ~ WP-MDM-05 全部为 `PASSED`）。

#### WP-MDM-06-S01：全量构建与全量自动化测试门禁（后端 + 前端 + CLI）
- **目标**：验证全仓 Maven reactor、前端 6 门禁、CLI 全测零回归。
- **验收标准**：全部命令退出码 `0`，无新增编译警告、0 Lint warning、0 i18n 缺键/硬编码。
- **验收步骤**：
  ```powershell
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw clean install
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npm run build && npm run lint && npm run test:unit && npm run ui:i18n:parity && npm run ui:i18n:check && npm run typecheck:e2e"
  docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm test
  ```

#### WP-MDM-06-S02：跨模块业务闭环实景走查 + Docker 全容器单版本卫生审计 + D7/D8 终检
- **目标**：端到端验证主数据根治后全部 6 类问题均已闭环消除，并核验全 Docker 单版本运行态、零改 Wiki（D7）与零范围发散（D8）。
- **验收标准**：
  1. 浏览器走查 5 条核心链路全部 0 报错：(a) 工作台 `apps` 目录中 `master` 位于「平台与治理」，`base` 显示「字典与编码」；(b) CRM 新建客户 → 自动同步至 `md_partner` 与 `ACTIVE` 映射 → 销售直接下单成功（无 409）；(c) 采购新建物料 → 自动同步至 `md_sku` → 制造 MRP 0 未映射告警；(d) 资产与 SKU 表单均使用受控字典下拉；(e) 仓库/库位、会计科目、外币汇率、税务配置 4 个新治理菜单均可正常维护；
  2. **Docker 全容器单版本卫生审计（D2/D3）**：
     - 全部受影响服务（`omni-master` / `omni-procurement` / `omni-crm` / `omni-srm` / `omni-sales` / `omni-manufacturing` / `omni-inventory` / `omni-finance` / `omni-frontend`）各自仅存在 **1 个 `:latest` 镜像**且正在运行的唯一容器 Image ID 严格等于 `:latest`；
     - 悬空镜像（`dangling=true`）数量为 `0`；残留退出 `omni-stack-tools` 容器数量为 `0`；宿主机无任何应用/前端进程监听业务端口；
  3. **D7 与 D8 终检**：`git status --porcelain docs/wiki` 输出为空（`0` 改动）；实际改动文件清单与计划内 21 个 Step 一一对应，无计划外发散改动；`progress.md` 全部 WP/Step 状态为 `PASSED`。
- **验收步骤**：
  ```powershell
  foreach ($svc in @("omni-master","omni-procurement","omni-crm","omni-srm","omni-sales","omni-manufacturing","omni-inventory","omni-finance","omni-frontend")) {
    $imgs = @(docker images $svc --format "{{.Repository}}:{{.Tag}} {{.ID}}")
    $latestId = docker image inspect "${svc}:latest" --format "{{.Id}}"
    $runId = docker inspect "omni-stack-${svc}-1" --format "{{.Image}}"
    Write-Output "$svc | imageCount=$($imgs.Count) | match=$($latestId -eq $runId)"
    if ($imgs.Count -ne 1 -or $latestId -ne $runId) { throw "SINGLE_VERSION_VIOLATION_$svc" }
  }
  docker images -f "dangling=true" -q
  docker ps -a --filter "label=com.docker.compose.project=omni-stack-tools" --format "{{.Names}}"
  git status --porcelain docs/wiki
  ```

---

## 五、风险清单（纯前向修复，无回退设计）

| 风险 | 触发条件 | 前向缓解与修复措施（修改代码 → Docker 重建 → 原地替换） |
| --- | --- | --- |
| **R1 存量历史自由文本 `categoryCode`/`baseUnit` 不在新字典中** | WP-MDM-02-S02/S03 上线后，旧资产或旧 SKU 记录持有历史非标字符串 | 前端 `<el-select>` 在选项列表未命中当前值时动态追加 1 条只读回显项（不清空原值）；如遇业务需扩展新编码，直接在「字典与编码」界面新增字典项并刷新缓存；若格式正则过严则放宽 `MasterRequests` 正则并重建原地替换 `omni-master`。 |
| **R2 MQ 事件延迟或积压导致刚建好的 CRM 客户立即下销售单仍遇 409** | 用户创建 CRM 客户后 1 秒内立刻切到销售页下单，XXL-JOB `mqRelayHandler` 尚未完成投递 | `SalesOrderServiceImpl` 返回结构化 `MASTER_MAPPING_MISSING`，销售前端给出「立即补建映射」引导直达 `/admin/master/source-mapping` 一键完成（或稍候重试），同时可在管理端「消息记录」检查并重发 Outbox 消息；若需进一步降低延迟，前向调优 `mqRelayHandler` 调度间隔并原地替换。 |
| **R3 自动同步遇到同名/同税号客户与供应商冲突** | CRM 客户与 SRM 供应商使用相同税号或冲突编码触发同步 | `MasterSourceSyncServiceImpl` 复用 `importSources` 既有冲突判定逻辑，自动落入 `md_match_review(PENDING)` 而不覆盖既有主数据；主数据管理员在 `/admin/master/source-mapping` 人工裁决合并，确保零静默数据覆盖。 |
| **R4 CLI 防漂移门禁在修改 `modules.yaml` 后暴露其余历史遗漏** | WP-MDM-01-S03 启用 Feign 与 `viewGlobs` 静态扫描后发现其他模块也有未声明依赖 | 直接在 `scaffold/catalog/modules.yaml` 一次性补齐真实依赖与目录 globs，经 Docker `cli npm test` 验证全绿，不通过跳过测试规避。 |
| **R5 权限种子更新导致既有 `seed` 断言或校验和失败** | WP-MDM-02/05 修改 `auth.sql` / `base.sql` 后忘记刷新 `manifest.yaml` | 严格在同一 Step 内刷新 `database/seed/manifest.yaml` SHA-256，并用 `omni-db-migrator` 在 Docker 内直接验证幂等迁移与种子校验通过。 |

---

## 六、刻意不做的事（范围边界）

1. **禁止修改 `docs/wiki/**` 任何正文（D7）**：设计文档写入 `docs/design/mdm-governance.md`，实施与交接账本写入 `docs/plans/mdm-governance/`，Wiki 留待下一阶段统一同步。
2. **不强行拆除 `proc_material`、`crm_customer`、`srm_supplier` 表做单库合并**：保留微服务数据库独立性与既有 `@ServiceDataScope` 行级安全模型，用 Hub-and-Spoke 事件收敛 + 权威映射解决双写/三写，避免破坏性大重构。
3. **不迁移领域专属业务配置到 `omni-master`**：`procurement:approval-route`（采购审批条件路由）、`manufacturing:rate`（工作中心费率）、`srm:risk:config`（供应商风险指标）属领域专属业务规则，留在各自业务域是正确的边界划分。
4. **不修改 `base:operlog`、`base:mqmessage` 的权限码前缀**：二者由 `omni-base` 提供接口、菜单归在「运维监控」下，强行改前缀会破坏历史租户角色授权且无实质业务收益。
5. **不动 `hr_account_mapping` 与资产台账 `ast_asset`**：前者已有显式映射表，后者属实物业务事实，均非主数据治理问题。
6. **不设计任何版本并存、蓝绿部署或镜像回退机制（D3）**：全部服务必须在本地 Docker 中严格单版本运行并原地替换。
7. **执行过程严禁发散需求或变更范围（D8）**：锁定全部 6 个 WP / 21 个 Step 与上述不做的边界；未经用户明确确认，不得顺手加需求、不得扩重构面、不得修改既定验收标准。
