# CARGO-PRICING-2026 实时交接账本（Handoff Ledger）

> **交接铁律**：任何会话或执行者在开始工作前必须先读本页顶部状态表；每完成一个 Step 或遇到阻塞时，必须立即刷新本页状态指针与时间线日志，确保下一会话无需重读全量历史即可精准续接。

## 一、当前执行状态总表

| 字段 | 当前值 |
|---|---|
| 计划标识 | `CARGO-PRICING-2026`（航空货运运价功能完整增强） |
| 当前阶段 | **`WP-P01` ~ `WP-P09` 全部 9 个 WP / 38 Steps 100% 交付收官** |
| 当前 WP / Step | `ALL DONE`（9 / 9 WP，38 / 38 Steps 全部退出门实库实流全绿） |
| 基线范围 | `omni-pricing`（8116）、`omni-booking`（8117）、`omni-workflow`（8103）、`omni-frontend`（3000）、`database/changelog/pricing/`、`docs/wiki/` |
| 最新已验证迁移版本 | `pricing/0001`~`0007` + `auth/0054` + `workflow/0012`（全部 7 份运价迁移完成，52 张 `prc_*` 业务表） |
| 最新单版本镜像状态 | `omni-pricing:latest`（`sha256:1676dfb93051...`，healthy）、`omni-booking:latest`（`sha256:0b125af2a0c2...`，healthy）、`omni-frontend:latest`（`sha256:1bd31149b0f9...`，running）、`dangling_images=0` |
| 阻塞项 / 待决策 | 无阻塞（已全部验收通过） |

## 二、WP 进度总看板

| WP | 名称 | 状态 | 已完成 Step | 集成测状态 | 单版本替换 | 证据编号 |
|---|---|---|---|---|---|---|
| `WP-P01` | 地基修复与现有 4 页 CRUD 闭环 | `DONE` | 4 / 4 | `PASS` | `DONE` | `EV-P01-S01` ~ `EV-P01-S04` |
| `WP-P02` | 运价主数据与计费参数底座 | `DONE` | 4 / 4 | `PASS` | `DONE` | `EV-P02-S01` ~ `EV-P02-S04` |
| `WP-P03` | 模板、协议审批与发布读模型 | `DONE` | 5 / 5 | `PASS` | `DONE` | `EV-P03-S01` ~ `EV-P03-S05` |
| `WP-P04` | TACT、特货、杂费、调整与指导价 | `DONE` | 5 / 5 | `PASS` | `DONE` | `EV-P04-S01` ~ `EV-P04-S05` |
| `WP-P05` | 核心算价引擎 v2、票面开关、缓存与追踪 | `DONE` | 6 / 6 | `PASS` | `DONE` | `EV-P05-S01` ~ `EV-P05-S06` |
| `WP-P06` | 考核量增强、减免延期与违约金 | `DONE` | 4 / 4 | `PASS` | `DONE` | `EV-P06-S01` ~ `EV-P06-S04` |
| `WP-P07` | Excel 预检导入与订舱/门户协同 | `DONE` | 4 / 4 | `PASS` | `DONE` | `EV-P07-S01` ~ `EV-P07-S04` |
| `WP-P08` | Docker 单版本替换与整体业务通测 | `DONE` | 3 / 3 | `PASS` | `DONE` | `EV-P08-S01` ~ `EV-P08-S03` |
| `WP-P09` | 四语 Wiki 同步与真实业务截图 | `DONE` | 3 / 3 | `PASS` | `DONE` | `EV-P09-S01` ~ `EV-P09-S03` |

## 三、跨会话恢复检查清单

每次新会话接手时按以下 4 步快速恢复上下文：
1. 核对本页「一、当前执行状态总表」的下一待执行 Step 与目标验收证据 `EV-Pxx-Syy`；
2. 查阅 [work-packages.md](work-packages.md) 中对应 WP/Step 的改造文件范围与测试要求；
3. 检查本地 Docker 容器状态（`docker compose -p omni-stack ps`）与 `git status`，确认无遗留半成品；
4. 按 [execution-and-gates.md](execution-and-gates.md) 约束推进开发、测试与交接登记。

## 四、单 Step / WP 交接记录模板（后续逐条追加）

### 模板：Step 完成登记
- **时间 / 执行者**：`YYYY-MM-DD HH:mm` / `Antigravity`
- **WP / Step**：`WP-Pxx-Syy`
- **变更文件清单**：列出后端/前端/SQL/测试改动路径
- **验证命令与结果**：列出容器内单测/IT/构建命令及通过数量
- **证据编号**：`EV-Pxx-Syy`（证据文件路径）
- **对后续 Step 的契约/注意项**：列出接口/表结构/权限变更影响
- **下一步精确动作**：明确指向下一个 Step ID 与首要任务

### 模板：WP 退出门交接块
1. **退出门检查**：列出全部 Exit Gate 勾选结果；
2. **已交付契约**：新增表、API、MQ 事件、XXL-JOB、权限码；
3. **单版本镜像与迁移回执**：容器 `Image` ID 与 Liquibase 状态；
4. **下游 WP 约束**：后续 WP 必须遵守的接口或数据前置条件；
5. **遗留风险 / 延后项**：透明记录非阻塞事项；
6. **回滚边界**：说明镜像回退与数据保留策略。

---

## 五、按时间顺序的执行日志

### 2026-12-26 11:45 — `test` / `dev` 最新分支深度通读与方案定稿
- **完成内容**：通过 VPN 将 `LMP_RATE_FUNCTION` 切换至 `origin/test`（`0684470`，+223 文件增量）、将 `LMP_RATE_FRONT` 切换至 `origin/dev`（`dc5686c`，240+ 真实前端文件），完整抽取并融入 TACT 国际期次过滤、国内票面价比较扣减动态开关（含修复原仓 `scale` 缺陷）、草稿直删 vs 已发布审批删、`IS_ALL_IN` 独立解耦、TACT 佣金三条件守卫、`AddUpUtil` 累计键统一与 `(fltId, policyType)` 闭口/开口共显、考核量三调整池/空舱违约金/EQ 合并导出、6 页签运单诊断器、Blob-JSON 错误拦截、安全 `ZipUtil` 与 8 类前端避坑项。
- **交付文档**：定稿 `docs/plans/cargo-pricing-enhancement/` 全部 5 份规划与交接文档（9 WP / 38 Steps）。
- **下一步精确动作**：待项目所有者确认方案范围与优先级后，启动 `WP-P01-S01`（统一 `omni-pricing` 分页契约与响应字段并补齐单元测试）。

### 2026-12-26 12:03 — `WP-P01-S01` 完成（后端列表分页与响应契约统一）
- **时间 / 执行者**：`2026-12-26 12:03` / `Antigravity`
- **WP / Step**：`WP-P01-S01`
- **变更文件清单**：
  - `omni-backend/omni-pricing/src/main/java/com/omni/pricing/dto/PricingDtos.java`（新增 `FlightCostItemVO`，同时提供 4 位编辑精度字段与 1 位 `chargeSubtotalDisplay`）
  - `omni-backend/omni-pricing/src/main/java/com/omni/pricing/service/{AgreementQuotaService,AwbStockService,PrcFlightCostService}.java` 与对应 `*ServiceImpl.java`（新增 `pageQuotas`、`pageRanges`、`pageCosts` 并保护旧 `list*` 方法零破坏）
  - `omni-backend/omni-pricing/src/main/java/com/omni/pricing/controller/{AgreementQuotaController,AwbStockController,FlightCostController}.java`（`GET` 列表统一返回 `R<PageResult<T>>`）
  - 单测：`AgreementQuotaServiceImplTest.java`、`AwbStockServiceImplTest.java`、`PrcFlightCostServiceImplTest.java`、`PricingControllersContractTest.java`
- **验证命令与结果**：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-pricing -am test` → `BUILD SUCCESS`，`omni-pricing` 16/16 单元测试全部通过（0 failures, 0 errors）。
- **证据编号**：`EV-P01-S01`（容器单测日志通过）
- **对后续 Step 的契约/注意项**：`/api/pricing/agreement-quotas`、`/api/pricing/awb-stocks`、`/api/pricing/flight-costs` 已返回 `PageResult<T>`（字段 `records/total/size/current/pages`）；航班成本项包含 `chargeSubtotalDisplay`（1 位）和 `chargeSubtotal`/`varCostSubtotal`/`profitSubtotal`/`quotaFlightChargeT1`（4 位十进制字符串）；`InternalPricingController` 7 个内部端点零改动。
- **下一步精确动作**：执行 `WP-P01-S02`（实现 Axios Blob-JSON 错误拦截与无竞态下载工具，统一 `src/api/pricing.ts` 类型并对齐现有 4 个运价页面字段与分页）。

### 2026-12-26 12:06 — `WP-P01-S02` 完成（前端 Blob-JSON 错误拦截与 4 页契约对齐）
- **时间 / 执行者**：`2026-12-26 12:06` / `Antigravity`
- **WP / Step**：`WP-P01-S02`
- **变更文件清单**：
  - `omni-frontend/src/utils/blob-download.ts`（新增 Blob-JSON 业务错误解包、`Content-Disposition` 安全文件名提取与无 `sessionStorage` 竞态下载工具）
  - `omni-frontend/src/api/request.ts`（响应拦截器自动识别并解包 `Blob` 类型的 JSON 错误体，正常二进制流原样透传）
  - `omni-frontend/src/api/pricing.ts`（对齐全部后端 DTO/VO 字段并补齐 6 类资源完整 CRUD API）
  - `omni-frontend/src/views/pricing/{overview,tariff,agreement-quota,awb-stock}/index.vue`（修平 5 处字段/结构偏差，接入 `PageResult.records` 分页与种子默认参数 `CONTRACT`/`AGT001`）
  - 单测：`omni-frontend/tests/cargo/blob-download.test.ts`
- **验证命令与结果**：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm frontend sh -c "npm run test:unit && npm run build && npm run lint"` → 325/325 单测通过、`vue-tsc -b && vite build` 成功、`eslint . --max-warnings 0` 0 错误 0 警告。
- **证据编号**：`EV-P01-S02`
- **对后续 Step 的契约/注意项**：后续所有导出/下载与导入错误表下载统一复用 `src/utils/blob-download.ts`；`request.ts` 已自动拦截服务端返回的 Blob-JSON 错误。
- **下一步精确动作**：执行 `WP-P01-S03`（补齐现有运价页全量 CRUD 弹窗、3 段运单号粘贴清洗组件、`v-permission` 守卫与四语 i18n）。

### 2026-12-26 12:11 — `WP-P01-S03` 完成（现有 4 页全量 CRUD、3 段运单号组件与权限/四语收口）
- **时间 / 执行者**：`2026-12-26 12:11` / `Antigravity`
- **WP / Step**：`WP-P01-S03`
- **变更文件清单**：
  - `omni-frontend/src/utils/awb-input.ts`、`omni-frontend/src/components/cargo/AwbThreePartInput.vue`（3 段运单号粘贴自动清洗拆分 + 实时 Mod7 状态标记）
  - `omni-frontend/src/views/pricing/{tariff,agreement-quota,awb-stock}/index.vue`（补齐产品、销售政策、阶梯运价、协议考核量、112 号段、航班变动成本 6 类资源全量创建/编辑/删除弹窗，全部写操作加 `v-permission` 守卫，编辑采用浅拷贝隔离防污染表格行）
  - `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`（同步 40 项 `cargo.pricing.*` 四语词条）
  - 单测：`omni-frontend/tests/cargo/awb-input.test.ts`
- **验证命令与结果**：`npm run test:unit`（327/327 通过）、`npm run build`（`vue-tsc` + `vite build` 通过）、`npm run lint`（0 错误 0 警告）、`npm run ui:i18n:check`（0/0 通过）、`npm run ui:i18n:parity`（四语各 3951 键 0 缺失 0 占位符差异）。
- **证据编号**：`EV-P01-S03`
- **对后续 Step 的契约/注意项**：`<AwbThreePartInput>` 可在后续运单调整（`WP-P04`）和 6 页签运单诊断器（`WP-P05`）中直接复用。
- **下一步精确动作**：执行 `WP-P01-S04`（运行 `PricingEngineAndQuotaMysqlIT` + `InternalPricingControllerIT` + `omni-booking` 回归测试，执行 `omni-pricing` 与 `omni-frontend` 本地 Docker 单版本就地替换与实跑冒烟验收）。

### 2026-12-26 12:27 — `WP-P01-S04` 完成与 **`WP-P01` 退出门交接块**
1. **退出门检查**：
   - [x] `omni-pricing` 全部单元测试 + `InternalPricingControllerIT` + 真实 MySQL 8.4 `PricingEngineAndQuotaMysqlIT`（含新增分页与概览实库断言）100% 通过；
   - [x] `omni-booking` 70/70 单元测试 + 7 个真实 MySQL 8.4 集成测试零回归通过；
   - [x] `omni-frontend` 327/327 单元测试 + `vue-tsc -b && vite build` + `eslint --max-warnings 0` + `ui:i18n:check` (0/0) + `ui:i18n:parity` (3951 键 0 缺失) 全绿；
   - [x] `omni-pricing` 与 `omni-frontend` 单版本就地重建替换，容器镜像 ID 与最新标签一致，线上 API 冒烟（overview/quotas/awb-stocks/flight-costs/simulate/validate/CRUD）100% 通过。
2. **已交付契约**：
   - 统一分页契约：`GET /api/pricing/agreement-quotas`、`GET /api/pricing/awb-stocks`、`GET /api/pricing/flight-costs` 全部升级返回 `R<PageResult<T>>`；新增 `PricingDtos.FlightCostItemVO` 同时提供 4 位编辑精度与 1 位 `chargeSubtotalDisplay`；
   - 前端通用基础设施：`src/utils/blob-download.ts`（Blob-JSON 错误解包 + `Content-Disposition` 安全提取）与 `src/api/request.ts` 拦截器增强、`src/components/cargo/AwbThreePartInput.vue`（3 段运单号粘贴清洗与 Mod7 实时校验）；
   - 现有 4 页全量 CRUD 弹窗 + `v-permission` 守卫 + 40 项四语词条。
3. **单版本镜像与迁移回执**：
   - `omni-pricing:latest` = `sha256:47227e69e11d005b2092b7db9c5a03cf562370d33190d340c9eecdbd87c2a8ad`（容器 `omni-stack-omni-pricing-1` `healthy`）；
   - `omni-frontend:latest` = `sha256:1d5dcec28e7def1399827d337e08bbf4b26a8fd34c51530f4a9737a91138982e`（容器 `omni-stack-omni-frontend-1` `running`）；
   - 数据库迁移版本保持 `0001` + `0002` 未变更。
4. **下游 WP 约束**：后续导出下载必须复用 `src/utils/blob-download.ts`，运单号输入统一复用 `AwbThreePartInput.vue`；`InternalPricingController` 7 个旧端点继续保持向后兼容。
5. **证据编号**：`EV-P01-S04`
6. **下一步精确动作**：启动 **`WP-P02-S01`**（新增 forward-only Liquibase 迁移 `0003-pricing-master-data.yaml` 建立 12 张运价主数据与计费参数表，新增 forward-only 权限与种子脚本并同步 `database/seed/manifest.yaml`）。

### 2026-12-26 12:41 — `WP-P02-S01` 完成（运价主数据 Liquibase 迁移 `0003` 与权限基线 `0054`）
- **时间 / 执行者**：`2026-12-26 12:41` / `Antigravity`
- **WP / Step**：`WP-P02-S01`
- **变更文件清单**：
  - `database/changelog/pricing/0003-pricing-master-data.yaml`、`database/changelog/pricing/db.changelog-pricing.yaml`（新建 12 张 `prc_*` 主数据表与默认种子）
  - `scripts/sql/seed/cargo-pricing-enhanced-permissions.sql`、`database/changelog/auth/0054-cargo-pricing-enhanced-permissions.yaml`、`database/changelog/auth/db.changelog-auth.yaml`、`database/seed/manifest.yaml`（forward-only 新增 4 个管理菜单与 21 个细粒度 API 权限，仅授 `SUPER_ADMIN`/`CARGO_CONTROLLER`）
  - `omni-backend/omni-pricing/src/test/java/com/omni/pricing/security/PricingTenantTablePolicyTest.java`（全量覆盖 19 张 `prc_*` 表）
- **验证命令与结果**：`omni-db-migrator` 单元测试与 Liquibase 校验全绿，`omni-db-migrator` 镜像在真实 MySQL 8.4 上成功执行 `auth-0054`（66ms）、`pricing-0003-master-data-schema`（812ms）、`pricing-0003-master-data-seed`（47ms）；`PricingTenantTablePolicyTest` 通过。
- **证据编号**：`EV-P02-S01`
- **对后续 Step 的契约/注意项**：所有新增运价增强菜单与 API 权限码已通过 `0054` 一次性预置，后续 WP 直接在 Controller 与前端 `v-permission` 复用即可。
- **下一步精确动作**：执行 `WP-P02-S02`（完成 12 实体/Mapper、分组引用锁与 `afterCommit` 三级缓存失效、30 天三跳汇率、区域精度、并发流水号与主数据控制器及单元测试）。

### 2026-12-26 12:45 — `WP-P02-S02` 完成（运价主数据服务、三级缓存失效、30 天三跳汇率与区域精度）
- **时间 / 执行者**：`2026-12-26 12:45` / `Antigravity`
- **WP / Step**：`WP-P02-S02`
- **变更文件清单**：
  - `omni-backend/omni-pricing/pom.xml`（引入 Caffeine L1 缓存依赖）
  - 12 个实体（`PrcGroup` ~ `PrcSerialConfig`）与 12 个 Mapper、`PricingMasterDataDtos.java`
  - `PricingGroupCacheManager.java` & `PricingCacheConfig.java`（L1 Caffeine → L2 Redis → Redis Pub/Sub `prc:cache:evict` 跨节点广播，`TransactionSynchronization.afterCommit()` 严格提交后失效）
  - `PricingGroupService(Impl)`（`INCLUDE`/`EXCLUDE` 语义 + `refCount > 0` 禁止编辑/删除锁）、`CurrencyExchangeService(Impl)`（30 天窗口直兑→逆兑→CNY 桥接 6 位 `HALF_UP`）、`AreaPrecisionService(Impl)`（4 级回退舍入）、`PricingSerialService(Impl)`（乐观锁 CAS 并发日切流水号）、`PricingMasterDataService(Impl)`（重量等级/密度比唯一性校验、ULD 基重自动变更留痕、航线最低重、代理最低费）
  - `PricingMasterDataController.java`（`/api/pricing/master-data/**`，全量受 `pricing:master:list/write` + `@OperLog` 保护）
  - 单测：`CurrencyExchangeServiceTest`、`AreaPrecisionServiceTest`、`GroupCacheEvictServiceTest`、`PricingSerialAndMasterDataTest`
- **验证命令与结果**：`docker compose -p omni-stack-tools -f compose.tools.yaml run --rm backend ./mvnw -pl omni-pricing -am test` → `BUILD SUCCESS`，`omni-pricing` 23/23 单元测试全绿（0 failures, 0 errors）。
- **证据编号**：`EV-P02-S02`
- **对后续 Step 的契约/注意项**：`PricingGroupService.matchesGroup`、`CurrencyExchangeService.convert`、`AreaPrecisionService.round`、`PricingSerialService.nextSerial` 已就绪，供 `WP-P03` ~ `WP-P06` 直接注入复用。
- **下一步精确动作**：执行 `WP-P02-S03`（构建前端「运价基础配置」页面 `views/pricing/master-data/index.vue`、菜单图标路由登记与四语词条）。

### 2026-12-26 12:50 — `WP-P02-S03` 完成（前端「运价基础配置」6 页签工作台与四语同步）
- **时间 / 执行者**：`2026-12-26 12:50` / `Antigravity`
- **WP / Step**：`WP-P02-S03`
- **变更文件清单**：
  - `omni-frontend/src/api/pricing-master-data.ts`（运价主数据 8 类资源全量类型化 API 客户端）
  - `omni-frontend/src/views/pricing/master-data/index.vue`（6 页签工作台：多态分组含成员下钻抽屉与引用锁禁用、重量等级与密度比含 M 开关、ULD 基重与变更历史抽屉、航线最低重与代理最低费、区域精度、30 天三跳汇率在线试算与流水号生成器）
  - `omni-frontend/src/constants/menu.ts`、`omni-frontend/src/router/index.ts`、`omni-frontend/src/views/pricing/overview/index.vue`（菜单路由登记与概览快捷入口）
  - `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`（同步 78 项四语词条）
- **验证命令与结果**：`npm run test:unit`（327/327 通过）、`npm run build`（`vue-tsc` + `vite build` 通过）、`npm run lint`（0 错误 0 警告）、`npm run ui:i18n:check`（0/0 通过）、`npm run ui:i18n:parity`（四语各 4029 键 0 缺失）。
- **证据编号**：`EV-P02-S03`
- **下一步精确动作**：完成 `WP-P02-S04`（运行真实 MySQL 8.4 `PricingMasterDataMysqlIT` 并执行 `omni-pricing` + `omni-frontend` 单版本就地替换与线上 API 冒烟）。

### 2026-12-26 13:13 — `WP-P02-S04` 完成与 **`WP-P02` 退出门交接块**
1. **退出门检查**：
   - [x] `omni-db-migrator` 在真实 MySQL 8.4 成功执行 `pricing/0003-pricing-master-data.yaml`（12 张主数据表 + 默认种子）与 `auth/0054-cargo-pricing-enhanced-permissions.yaml`（4 菜单 + 21 权限码）；
   - [x] `omni-pricing` 27/27 单元与真实 MySQL 集成测试（`PricingMasterDataMysqlIT`、`PricingEngineAndQuotaMysqlIT`、`InternalPricingControllerIT`）100% 通过；
   - [x] `omni-frontend` 327/327 单测 + `vue-tsc` + `vite build` + `eslint --max-warnings 0` + `ui:i18n:check` (0/0) + `ui:i18n:parity` (4029 键 0 缺失) 全绿；
   - [x] 本地 Docker 单版本替换中即时发现并修复了 `PricingGroupCacheManager` 双构造器问题，重建替换后容器健康全绿，线上 API 冒烟验证 5 组多态分组、3 重量等级、4 ULD 基重、15 条区域精度及 `USD->EUR` `CNY_BRIDGE` 三跳汇率（`0.923570`）100% 正常。
2. **已交付契约**：12 张主数据表、`/api/pricing/master-data/**` 全套 REST API、`PricingGroupCacheManager` 三级缓存失效（`afterCommit` + Redis Pub/Sub `prc:cache:evict`）、`CurrencyExchangeService`、`AreaPrecisionService`、`PricingSerialService` 与前端 6 页签「运价基础配置」页面。
3. **单版本镜像与迁移回执**：
   - `omni-pricing:latest` = `sha256:5cfc4a493a83aa0f4941865e1f603131ea0dd5730b39680bc8ed2dd420eff745`（`healthy`）；
   - `omni-frontend:latest` = `sha256:27acbfb1a645cc4bfa7c69a20e642528d9bdef9004354a7b674deb53a7aa3dac`（`running`）。
4. **证据编号**：`EV-P02-S04`
5. **下一步精确动作**：启动 **`WP-P03-S01`**（新增 `0004-pricing-agreements-and-published.yaml` 建立 11 张模板/协议/3 表发布读模型表，新增 `workflow/0012-cargo-pricing-agreement.yaml` 注册双审批 BPMN 模型）。


### 2026-12-26 13:18 — `WP-P03-S01` 完成（迁移 `pricing/0004` + 审批模型 `workflow/0012`）
- **WP / Step**：`WP-P03-S01`
- **变更文件清单**：`database/changelog/pricing/0004-pricing-agreements-and-published.yaml`（11 表 + L1/L2 模板种子）、`database/changelog/pricing/db.changelog-pricing.yaml`、`scripts/sql/seed/workflow-pricing-agreement.sql`、`database/changelog/workflow/0012-cargo-pricing-agreement.yaml`、`database/changelog/workflow/db.changelog-workflow.yaml`、`database/seed/manifest.yaml`、`PricingTenantTablePolicyTest.java`（覆盖 30 张 `prc_*` 表）。
- **验证命令与结果**：`omni-db-migrator` 在真实 MySQL 8.4 执行 `workflow-0012`（67ms）、`pricing-0004-agreements-and-published-schema`（783ms）、`pricing-0004-template-seed`（20ms）全部成功。
- **证据编号**：`EV-P03-S01`
- **契约**：审批业务类型 `PRICING_AGREEMENT`（`cargo-pricing-agreement-approval`）与 `PRICING_AGREEMENT_DELETE`（`cargo-pricing-agreement-delete`）。

### 2026-12-26 13:23 — `WP-P03-S02` / `WP-P03-S03` 完成（模板/协议草稿/重叠/精确 Diff + 审批发布器与 3 表读模型）
- **WP / Step**：`WP-P03-S02`、`WP-P03-S03`
- **变更文件清单**：11 实体 + 11 Mapper、`PricingAgreementDtos`、`RateTemplateService(Impl)`、`PricingAgreementService(Impl)`、`PricingInternalFeignConfig`、`PricingWorkflowClient`（零 Flowable 依赖）、`PricingWorkflowCoordinator`、`PricingWorkflowCompletionConsumer`（`prc_event_inbox` 幂等）、`PricingAgreementController`、`application.yml`（`bookingQuotaUsageFunction;pricingWorkflowCompletionFunction`）。
- **单测**：`RateTemplateServiceImplTest`、`AgreementOverlapAndDiffTest`（`过期_` 归一化、截断建议、无 `×100` 精度 Diff）、`AgreementPublishAndDeleteWorkflowTest`（分组展开 LAX+SFO、`weightBreak ASC nullsFirst` 排序、`publishTime` 幂等重放、inbox 去重、草稿直删 vs 审批删）。
- **修复**：测试中 `BaseMapper.insert(any())` 重载歧义 → `any(PrcRatePublished.class)`。
- **验证命令与结果**：`./mvnw -pl omni-pricing -am test` → `BUILD SUCCESS`，`omni-pricing` 30/30 通过。
- **证据编号**：`EV-P03-S02`、`EV-P03-S03`
- **下一步精确动作**：`WP-P03-S04` 前端门禁（`test:unit`、`build`、`lint`、`ui:i18n:check`、`ui:i18n:parity`）。

### 2026-12-26 17:32 — `WP-P03-S04` 完成（前端二级模板、3 步协议向导、策略矩阵与原生绿红 Diff 抽屉）
- **时间 / 执行者**：`2026-12-26 17:32` / `Antigravity`
- **WP / Step**：`WP-P03-S04`
- **变更文件清单**：
  - `omni-frontend/src/api/pricing-agreement.ts`（二级模板、协议草稿/复制/重叠检测/精确 Diff/提审发布/删除审批/读模型平铺行全套类型化 API）
  - `omni-frontend/src/utils/agreement-matrix.ts`（策略矩阵路由、`WEIGHTLEVEL`/`MDBL`/`DBSY`/`ZBLJ` 预置与 `IS_ALL_IN` 独立联动纯函数）
  - `omni-frontend/src/views/pricing/agreement/components/{WeightLevelGrid,DensityMatrixGrid,UldPivotTable,ZbljTierTable,AgreementDiffDrawer}.vue`（策略化拆分子组件与零 iframe 原生绿红 Diff 抽屉）
  - `omni-frontend/src/views/pricing/agreement/index.vue`、`omni-frontend/src/views/pricing/overview/index.vue`（3 步向导、无 `dangerouslyUseHTMLString` 重叠检测对话框、草稿直删 vs 已发布审批删、发布读模型抽屉、`v-permission` 守卫）
  - `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts`（新增 75 项四语词条，总计 4104 键）
  - 单测：`omni-frontend/tests/cargo/agreement-matrix-editor.test.ts`
- **验证命令与结果**：`npm run test:unit`（333/333 通过）、`npm run build`（`vue-tsc` + `vite build` 通过）、`npm run lint`（0 错误 0 警告）、`npm run ui:i18n:check`（0/0 通过）、`npm run ui:i18n:parity`（四语各 4104 键 0 缺失）。
- **证据编号**：`EV-P03-S04`
- **下一步精确动作**：执行 `WP-P03-S05`（运行真实 MySQL 8.4 `AgreementWorkflowPublishMysqlIT` 与全量 `omni-pricing` IT，单版本就地替换 `omni-pricing` + `omni-frontend` 并完成线上 API 冒烟）。

### 2026-12-26 17:48 — `WP-P03-S05` 完成与 **`WP-P03` 退出门交接块**
1. **退出门检查**：
   - [x] `pricing/0004-pricing-agreements-and-published.yaml`（11 表 + L1/L2 模板种子）与 `workflow/0012-cargo-pricing-agreement.yaml`（双审批 BPMN 模型）在真实 MySQL 8.4 执行成功；
   - [x] `omni-pricing` 35/35 单元与真实 MySQL 8.4 集成测试（`AgreementWorkflowPublishMysqlIT`、`PricingMasterDataMysqlIT`、`PricingEngineAndQuotaMysqlIT`、`InternalPricingControllerIT`）100% 通过；
   - [x] `omni-frontend` 333/333 单元测试 + `vue-tsc` + `vite build` + `eslint --max-warnings 0` + `ui:i18n:check` (0/0) + `ui:i18n:parity` (4104 键 0 缺失) 全绿；
   - [x] `omni-pricing` 与 `omni-frontend` 本地 Docker 单版本就地替换并健康就绪，线上 API 冒烟（L1/L2 模板树、新建协议、自动流水号、复制新版本、精确 Diff `scale=2`、重叠检测、草稿直删）100% 通过。
2. **已交付契约**：11 张模板/协议/3 表发布读模型表、`/api/pricing/templates/**` 与 `/api/pricing/agreements/**` 全套 REST API、`workflow-domain-event` 幂等消费者（`publishTime != null` 守卫）、前端策略化拆分矩阵编辑器与原生绿红 Diff 抽屉。
3. **单版本镜像与迁移回执**：
   - `omni-pricing:latest` = `sha256:1a569902ac825fef5974a6169f9515d90ea6f0a66ac3111a597000339cdec213`（`healthy`）；
   - `omni-frontend:latest` = `sha256:d7d809be8460ed0dec888aab8e40eebeba0c8f90c9b2bcf706b4903a932a08ea`（`running`）。
4. **证据编号**：`EV-P03-S05`
5. **下一步精确动作**：启动 **`WP-P04-S01`**（接入 `0005-pricing-tact-extra-adjust-guide.yaml` 13 张表与默认种子并执行 `omni-db-migrator`）。

### 2026-12-26 17:58 — `WP-P04-S01` ~ `WP-P04-S04` 完成（迁移 `0005` + TACT/特货/杂费/运单调整/指导价任务与前端 6 页签工作台）
- **时间 / 执行者**：`2026-12-26 17:58` / `Antigravity`
- **WP / Step**：`WP-P04-S01`、`WP-P04-S02`、`WP-P04-S03`、`WP-P04-S04`
- **变更文件清单**：
  - 迁移：`database/changelog/pricing/0005-pricing-tact-extra-adjust-guide.yaml`（13 张业务表 + PVG→LAX 多期 TACT、`PER/AVI/VAL`、`MY/MS/AW/CG/SC`、TACT 排除、阈值、指导价配置与 4 类规则种子）
  - 后端：13 个实体与 13 个 Mapper、`PricingSpecialDtos`、`TactRateSortUtil`（国际 `PERIOD` 锁定、手工 `agmId` 优先、外航最高价、靠级取优、特货 S/M 回写 `actualRateClass`）、`ExtraChargeCalculator`（`C/J/T/K/D` 五单位、上下限、`IS_ALL_IN` 仅 `AW`、全局单次 `AW`、TACT 排除、`ADDITIONAL` 合并）、`PricingSpecialTariffService(Impl)`、`GuideGenerateJobHandler`（`@XxlJob` + `@SystemJobMeta` 双注解）、`PricingSpecialTariffController`（`/api/pricing/special/**`）
  - 单测：`TactRateSortUtilTest`、`ExtraChargeCalculatorTest`、`AwbAdjustAndGuideGenerateTest`、`PricingTenantTablePolicyTest`（覆盖 43 张 `prc_*` 表）
  - 前端：`src/api/pricing-special.ts`、`src/views/pricing/special-tariff/index.vue`（6 页签工作台，复用 `<AwbThreePartInput>`，细粒度 `v-permission`）、`src/views/pricing/overview/index.vue`、四语词条（+54 键，总计 4158 键）
- **验证命令与结果**：前端 `test:unit` (333/333)、`build`、`lint` (0/0)、`ui:i18n:check` (0/0)、`ui:i18n:parity` (4158 键 0 缺失) 全绿。
- **证据编号**：`EV-P04-S01` ~ `EV-P04-S04`
- **下一步精确动作**：确认 `TactExtraAdjustGuideMysqlIT` 实库全绿并执行 `WP-P04-S05` 本地 Docker 单版本替换与冒烟验收。

### 2026-12-26 18:22 — `WP-P04-S05` 完成与 **`WP-P04` 退出门交接块**
1. **退出门检查**：
   - [x] `pricing/0005-pricing-tact-extra-adjust-guide.yaml`（13 张表 + 多期 TACT/特货/杂费/指导价配置/4 类规则种子）在真实 MySQL 8.4 执行成功；
   - [x] `omni-pricing` 42/42 单元与真实 MySQL 8.4 集成测试（`TactExtraAdjustGuideMysqlIT` 等 5 个 IT）100% 通过；
   - [x] `omni-frontend` 333/333 单测 + `vue-tsc` + `vite build` + `eslint --max-warnings 0` + `ui:i18n:check` (0/0) + `ui:i18n:parity` (4158 键 0 缺失) 全绿；
   - [x] `omni-pricing` 与 `omni-frontend` 本地 Docker 单版本就地替换并健康就绪，线上 API 冒烟（TACT=11、特货=4、杂费=7、优先级规则=6、一键触发滚动生成 202701 期次指导价 4 条）100% 通过。
2. **已交付契约**：13 张费率与规则表、`/api/pricing/special/**` 全套 REST API、`TactRateSortUtil`、`ExtraChargeCalculator`、`guideGenerateJobHandler`（`@XxlJob` + `@SystemJobMeta` 双注解）与前端 6 页签工作台。
3. **单版本镜像与迁移回执**：
   - `omni-pricing:latest` = `sha256:66a310295ad49cc356aabedb2545872b183693da2a5020eee85549b526809c10`（`healthy`）；
   - `omni-frontend:latest` = `sha256:428c89eec8c21644e52d0fa98dd21eeeb2d55e753918c2e69f5df0d51998cd31`（`running`）。
4. **证据编号**：`EV-P04-S05`
5. **下一步精确动作**：启动 **`WP-P05-S01`**（接入 `0006-pricing-calc-log-and-abnormal.yaml` 3 张表并构建 `RateCalculationEngine v2`）。

### 2026-12-26 18:30 — `WP-P05-S01` ~ `WP-P05-S05` 完成（迁移 `0006` + `RateCalculationEngine v2` + 国内票面开关 + 双层缓存 + 6 页签诊断台）
- **时间 / 执行者**：`2026-12-26 18:30` / `Antigravity`
- **WP / Step**：`WP-P05-S01` ~ `WP-P05-S05`
- **变更文件清单**：
  - 迁移：`database/changelog/pricing/0006-pricing-calc-log-and-abnormal.yaml`（`prc_freight_calc_log`、`prc_rate_abnormal`、`prc_addup_pool`，338ms 执行通过）
  - 后端：`RateFilterLogger`、`AddUpUtil`、`IncomePreallocationKeeper`、`FlightSegmentSplitter`、`PricingFormulaCalculator`、`FaceChargeSwitchService(Impl)`（先捕获原 `scale` 再扣减并刷新 `exchangeCharge` + Redis Pub/Sub 跨节点同步）、`PricingTwoLevelCache`（Caffeine L1 + Redis L2 抖动 TTL + 单飞防击穿 + 空值缓存 + 5 错熔断 30 秒）、`RateCalculationEngineV2(Impl)`（6 步短路 + 9 步过滤含 `N[...]` 排除 + `ZDTH` 多特货就高 + `OptimalFlag` 优选阻断 + 多段 Add-on + 杂费 + TACT 三条件佣金 + 30 天三跳汇率 + 异常自愈重算）、`PricingCalcMonitorController`（`/api/pricing/calc/**`）
  - 前端：`src/api/pricing-calc.ts`、`src/views/pricing/calc-monitor/index.vue`（增强试算台 v2、国内票面价开关确认切换、6 页签运单诊断器与等宽字体追踪树、异常监控队列与一键重算）、`overview/index.vue`、四语词条（+36 键，总计 4194 键）
- **验证命令与结果**：前端 `test:unit` (333/333)、`build`、`lint` (0/0)、`ui:i18n:check` (0/0)、`ui:i18n:parity` (4194 键 0 缺失) 全绿。
- **证据编号**：`EV-P05-S01` ~ `EV-P05-S05`
- **下一步精确动作**：确认 51/51 单元与 `RateCalculationEngineV2MysqlIT` 全绿并执行 `WP-P05-S06` 本地 Docker 单版本替换与冒烟验收。

### 2026-12-26 18:38 — `WP-P05-S06` 完成与 **`WP-P05` 退出门交接块**
1. **退出门检查**：
   - [x] `pricing/0006-pricing-calc-log-and-abnormal.yaml`（3 张表）在真实 MySQL 8.4 执行成功；
   - [x] `omni-pricing` 51/51 单元与真实 MySQL 8.4 集成测试（`RateCalculationEngineV2MysqlIT` 等 6 个 IT）100% 通过；
   - [x] `omni-frontend` 333/333 单测 + `vue-tsc` + `vite build` + `eslint --max-warnings 0` + `ui:i18n:check` (0/0) + `ui:i18n:parity` (4194 键 0 缺失) 全绿；
   - [x] `omni-pricing` 与 `omni-frontend` 本地 Docker 单版本就地替换并健康就绪，线上 API 冒烟（`simulate-v2` 命中 `TACT_N` 运费 3624.00 + 杂费 530.00 + 佣金 181.20 + USD 折算 572.97、追踪日志落盘查询、国内票面价开关动态翻转 `True->False`）100% 通过。
2. **已交付契约**：`RateCalculationEngineV2`、`/api/pricing/calc/**` 全套 REST API、`FaceChargeSwitchService`（Redis + Pub/Sub + `AtomicBoolean`）、`PricingTwoLevelCache`（单飞 + 5 错 30s 熔断）、前端增强试算台与 6 页签运单诊断器。
3. **单版本镜像与迁移回执**：
   - `omni-pricing:latest` = `sha256:50309986f6d6b9d427028d92e47eff2df7c50d185b89a17e050e190f21b9b0ca`（`healthy`）；
   - `omni-frontend:latest` = `sha256:4aa7a718d6bbd8c2f5cf430eec5e653a34ed3be8e6bc1e8b540b3a86d85d0ecc`（`running`）。
4. **证据编号**：`EV-P05-S06`
5. **下一步精确动作**：启动 **`WP-P06-S01`**（接入 `0007-pricing-quota-assessment.yaml` 6 张考核量/三调整池/违约金表并构建考核量全景工作台）。

### 2026-12-26 18:43 — `WP-P06-S01` ~ `WP-P06-S03` 完成（迁移 `0007` + 考核量多周期/三调整池/空舱违约金/EQ 导出与前端 5 页签全景台）
- **时间 / 执行者**：`2026-12-26 18:43` / `Antigravity`
- **WP / Step**：`WP-P06-S01` ~ `WP-P06-S03`
- **变更文件清单**：
  - 迁移：`database/changelog/pricing/0007-pricing-quota-assessment.yaml`（6 张表 + 空舱违约金规则种子，481ms+19ms 执行通过）
  - 后端：6 实体 + 6 Mapper、`PricingQuotaEnhancedDtos`、`QuotaAssessmentService(Impl)`（仅 `SS` 计入、三调整池批量审批按 `id ASC` 防死锁、空舱违约金 `<=31` 天批次校验、EQ 清单按 `fltId` 合并且同班闭口/开口共显并剔除 IATA 参与 Pivot）、`QuotaAssessmentJobHandlers`（`quotaFlightAdjustJobHandler` + `quotaCheckCalcJobHandler` 双注解）、`QuotaAssessmentController`（`/api/pricing/quota-assessment/**`）
  - 单测与 IT：`QuotaAssessmentAndPenaltyTest`、`QuotaAssessmentMysqlIT`、`PricingTenantTablePolicyTest`（覆盖 52 张 `prc_*` 表）→ `omni-pricing` 54/54 全绿
  - 前端：`src/api/pricing-quota-assessment.ts`、`src/views/pricing/agreement-quota/index.vue`（升级为 5 页签全景工作台，复用 `src/utils/blob-download.ts`）、四语词条（+24 键，总计 4218 键）
- **证据编号**：`EV-P06-S01` ~ `EV-P06-S03`
- **下一步精确动作**：确认 `WP-P06-S03` 前端门禁并执行 `WP-P06-S04` 本地 Docker 单版本替换与冒烟验收。

### 2026-12-26 18:51 — `WP-P06-S04` 完成与 **`WP-P06` 退出门交接块**
1. **退出门检查**：
   - [x] `pricing/0007-pricing-quota-assessment.yaml`（6 表 + 违约金规则种子）在真实 MySQL 8.4 执行成功；
   - [x] `omni-pricing` 54/54 单元与真实 MySQL 8.4 集成测试（`QuotaAssessmentMysqlIT` 等 7 个 IT）100% 通过；
   - [x] `omni-frontend` 333/333 单测 + `vue-tsc` + `vite build` + `eslint --max-warnings 0` + `ui:i18n:check` (0/0) + `ui:i18n:parity` (4218 键 0 缺失) 全绿；
   - [x] `omni-pricing` 与 `omni-frontend` 本地 Docker 单版本就地替换并健康就绪，线上 API 冒烟（空舱违约金规则 2 条、EQ 合并 CSV 导出 200 及 RFC 5987 `Content-Disposition` 响应头）100% 通过。
2. **已交付契约**：6 张考核量/三调整池/违约金表、`/api/pricing/quota-assessment/**` 全套 API、2 个双注解 XXL-JOB（`quotaFlightAdjustJobHandler`/`quotaCheckCalcJobHandler`）与前端 5 页签考核量全景工作台。
3. **单版本镜像与迁移回执**：
   - `omni-pricing:latest` = `sha256:1bd6c43347a516e88a31e68a3f7fea85f4b233cc32852b921ec0bdc7f7407bff`（`healthy`）；
   - `omni-frontend:latest` = `sha256:62d580db49b8a01f44cbd3d1eb84a903e8e80773db59371e5348c3af25a18647`（`running`）。
4. **证据编号**：`EV-P06-S04`
5. **下一步精确动作**：启动 **`WP-P07-S01`**（`.xlsx` 两阶段预检导入、安全 `ZipUtil` 与 `omni-booking`/代理门户契约协同）。

### 2026-12-26 20:59 — `WP-P07-S01` ~ `WP-P07-S04` 完成与 **`WP-P07` 退出门交接块**
1. **退出门检查**：
   - [x] `SafeZipUtil`（路径遍历 `..`/盘符/UNC/保留名与 Zip-Bomb 50MB/10k/500MB 防护）、`PricingExcelImportService(Impl)`（Apache POI 5.3.0 JDK 25 原生 `.xlsx` 模板生成、阶段一逐行预检 + `IS_ALL_IN` 自动识别 + 标红错误报告导出、阶段二令牌幂等落盘与 409 防重）与 `PricingImportController` 全部交付并通过 `omni-pricing` **57/57** 单元与真实 MySQL 8.4 集成测试；
   - [x] `InternalPricingController.calculateRate` 后向兼容接入 `RateCalculationEngineV2`（保留 10 参构造 + 新增 8 项 v2 透明明细字段），`omni-booking` `InternalServiceContracts.RateCalcResult` 对齐并通过 **70/70** 单元与真实 `omni_booking` MySQL 8.4 集成测试；
   - [x] 修复联调期发现的 `PricingAgreementDtos.WorkflowModelVersionDTO` / `WorkflowStartResponse` Feign 反序列化缺省字段问题及 `workflow-pricing-agreement.sql` 中 `ABSOLUTE_UNIT` 锚点配置（同步更新 `database/seed/manifest.yaml` SHA-256）；
   - [x] 前端新增 `src/api/pricing-import.ts`、`PricingExcelImportDialog.vue` 并接入协议页/特货 TACT 页（`v-permission="'pricing:import:execute'"`），升级代理人门户 `agent-portal/index.vue` 展示 v2 主运费/杂费明细/佣金/追踪号，四语词条（+9 键，总计 4227 键）通过 `test:unit` (333/333)、`build`、`lint` (0/0)、`ui:i18n:check` (0/0)、`ui:i18n:parity` (4227 键 0 缺失)；
   - [x] `omni-pricing`、`omni-booking` 与 `omni-frontend` 本地 Docker 单版本就地替换并健康就绪，线上 `.xlsx` 模板下载（3538B `PK` 头 + RFC 5987）、两阶段预检提交（`IMP-B0A59926055B45` 落盘 1 行 + 重复提交 `409` 防重）及代理人门户实时 v2 试算（`TACT_N` 运费 `4530.00` + 杂费 `650.00` + `TRC-7CB5837833494054`）100% 通过。
2. **单版本镜像回执**：
   - `omni-pricing:latest` = `sha256:1676dfb930515e86fe0bd5e32d16597e1a44ce2b383b2def17c36ebc8971446e`（`healthy`）；
   - `omni-booking:latest` = `sha256:0b125af2a0c2d2719d3bf6b3dc3c34914d9923163fbe9c05bcc51bd82356d4ae`（`healthy`）；
   - `omni-frontend:latest` = `sha256:1bd4fdc47ced62679869474c218980e59e4d38131def40a7f7b8ffd891bd65fe`（`running`）。
3. **证据编号**：`EV-P07-S01` ~ `EV-P07-S04`

### 2026-12-26 20:59 — `WP-P08-S01` ~ `WP-P08-S03` 完成与 **`WP-P08` 退出门交接块**
1. **8 阶段端到端真实业务通测全绿（本地 Docker `omni-stack` 实库实流）**：
   - **Stage 1 主数据治理**：5 个分组、4 项 ULD 基准重、15 条区域精度规则、30 天三跳汇率 `1000 USD -> 923.5700 EUR` 命中；
   - **Stage 2 协议全生命周期与真实 Flowable 审批发布**：新建 `WEIGHTLEVEL`（`id=2136778697880498180`）→ 提审启动真实 Flowable 流程 → 审批通过 → RocketMQ 异步消费原子落盘 3 表读模型（`PUBLISHED`）；复制 v2 改价 → 精确绿红 Diff 5 处变化（0 `×100` 失真）+ 重叠检测 1 条冲突；同步创建 `MDBL` 泡重矩阵与 `DBSY` ALL-IN 集装器包板协议；草稿直删通过；
   - **Stage 3 TACT/特货/杂费/单票调整/指导价生成**：16 条 TACT、4 条特货倍率、7 条杂费、创建 `112-77000000` `ZQ` 账前调整（`18.50 CNY/kg`）与 `XH` 额外费用（`180.00`）、滚动生成 `202612` 期次 5 条指导价；
   - **Stage 4 算价引擎 v2 + 国内票面开关 + 6 页签诊断**：命中已发布 `AGREEMENT`（`150kg × 24.50 = 3675.00 CNY`，总计 `4325.00 CNY` / `596.55 USD`）、`TACT_N`（主运费 `3624.00` + 杂费 `530.00`，`572.97 USD`，`TRC-2686188B435944D6`）、`ADJUST_ZQ`（`3700.00` + 杂费 `1080.00`），动态翻转国内票面价开关 `OFF→ON→OFF` 并核验 6 页签追踪 JSON 完整落盘；
   - **Stage 5 `.xlsx` 两阶段预检导入**：模板下载 + 预检 + 提交 + 重复提交 `409` 拦截；
   - **Stage 6 代理人门户 v2 报价协同**：`cargo_agent_e2e` 实时返回透明 v2 拆分与追踪号；
   - **Stage 7 考核量全景/三调整池/空舱违约金/EQ 合并导出**：`2026-12` 周期项、`BLBK`/`BLKK`/IATA `SS` 运单明细、`REDUCTION` 300kg 批量审批、空舱违约金批次账单生成、EQ 合并行（同班闭口/开口共显且剔除 IATA）与 CSV 200 导出；
   - **Stage 8 算价异常自愈闭环**：构造 `112-77000099` 缺 `CHF` 汇率触发 `NO_FX_RATE` 异常入队（`2136806365571145731`）→ 补录 `CNY→CHF` 汇率 → 一键重算恢复 `RESOLVED`。
2. **安全与可观测性验收全绿**：
   - `CARGO_AGENT`（`cargo_agent_e2e`）访问后台协议列表、票面价开关、Excel 模板下载全部返回 `403`；
   - Gateway 阻断外部 `/api/internal/pricing/rates/calc` 返回 `404`；
   - `omni-pricing:19916` `/actuator/health` = `UP`，`/actuator/prometheus` = `200`（`1,013,304` bytes 指标完备）。
3. **证据编号**：`EV-P08-S01` ~ `EV-P08-S03`
4. **下一步精确动作**：启动 **`WP-P09-S01`**（在 Docker Playwright 中采集 8 个增强运价新/升级场景 × 4 语 = 32 张 `1440×900` 真实业务数据截图并登记入库）。

### 2026-12-26 21:30 — `WP-P09-S01` ~ `WP-P09-S03` 完成与 **`WP-P09` 退出门 & 全部 9 WP 收官交接块**
1. **真实业务数据四语实景采图（`EV-P09-S01`）**：
   - 新增 `scripts/fixtures/capture-cargo-pricing-enhanced.mjs` 与 `scripts/fixtures/register-cargo-pricing-enhanced-screenshots.mjs`，在 `mcr.microsoft.com/playwright:v1.61.1-noble`（`omni-stack_default`）采集 8 个运价增强核心场景 × 4 语（`zh-CN` / `en-US` / `ja-JP` / `ko-KR`）= **32 张 `1440×900` 浅色主题真实业务截图**（0 pageerror、0 失败 API、0 原始 i18n 键、0 同字节复用），并入库 `docs/images/<locale>/`、生成 `docs/reference/evidence/cargo-pricing-enhanced-2026.json`、登记至 `omni-frontend/e2e-docs/screenshot-manifest.yaml`（+32 条）。
2. **四语易读 Wiki 同步与全量文档质量门禁（`EV-P09-S02`）**：
   - 同步更新 5 篇核心文档的中文事实源及英/日/韩三语译文（共 20 个 Markdown 文件）：`docs/wiki/usage-cargo`、`docs/wiki/usage-cargo-capacity-pricing`、`docs/wiki/usage-cargo-portal-rules`、`docs/wiki/cargo-validation-and-pricing-engine`、`docs/cargo-booking.md`；
   - 更新 5 份 5 维度审校证据 JSON（`docs/reference/reviews/*-2026-12-26.json`）、刷新 `docs/docs-manifest.yaml`（含将 `docs/plans/cargo-pricing-enhancement/` 登记入 `source_only`）并重生成 `docs/i18n-review-queue.md`（事实源 160 篇，译文 447 篇，待复核 **0**）；
   - 全部文档质量门禁全绿：`docs:i18n:check`、`docs:screenshots:check`、`docs:quality`、`test:quality-gates`（`links/i18n/screenshots/sensitive/readme/review-queue`）、`docs npm test`（**29/29**）、`vitepress build`（628 页 + 4 语言首页，0 错误）。
3. **最终单版本 Docker 镜像与 `localhost:3000` 核验（`EV-P09-S03`）**：
   - `omni-pricing:latest` = `sha256:1676dfb930515e86fe0bd5e32d16597e1a44ce2b383b2def17c36ebc8971446e`（`healthy`，`match=True`）；
   - `omni-booking:latest` = `sha256:0b125af2a0c2d2719d3bf6b3dc3c34914d9923163fbe9c05bcc51bd82356d4ae`（`healthy`，`match=True`）；
   - `omni-frontend:latest` = `sha256:1bd31149b0f9f9a42d79276312ea83fe65ba38eb75fff28f792335643d72e3f4`（`running`，`match=True`，含完整 VitePress 628 页与 32 张新图）；
   - `omni-workflow:latest` = `sha256:efe4b7f33abdba00b549a585bd32f0d4fdd5591d6d12c33c2c6f194b6c12f32f`（`healthy`，`match=True`）；
   - `dangling_images = 0`；
   - `http://localhost:3000/wiki/{zh-CN,en-US,ja-JP,ko-KR}/wiki/usage-cargo-capacity-pricing.html` 四语均返回 `200`，新截图 `pricing-agreement-diff.png`（159,819 bytes）与 `pricing-calc-diag-drawer.png` 均在线直出 `200`。
   - **`CARGO-PRICING-2026` 全部 9 个 WP（`WP-P01` ~ `WP-P09`）圆满收官！**
