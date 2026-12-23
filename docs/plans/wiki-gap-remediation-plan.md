# Omni-Stack 代码与 Wiki 一致性全量审计报告及整改方案

> **审计基准日期**：2026-12-21  
> **审计范围**：全仓库只读实证核查——覆盖 26 个后端 Maven 子模块（15 微服务 + 10 Common 库 + 1 迁移器）、16 个数据库迁移目标、全部 Liquibase/Seed 清单、`omni-frontend` 全量路由/Store/页面/i18n、`compose*.yaml`、`scaffold/`、`tools/omni-cli/`、`observability/`，对照 `docs/docs-manifest.yaml` 登记的 **148 份文档（120 份已发布四语 Wiki + 28 份未发布文档）**、**10 份未纳管文档** 及 **1,597 张磁盘截图资产**。

---

## 一、执行摘要与量化总览

### 1.1 全局健康度仪表盘

| 审计维度 | 代码 / 配置真实基线 | Wiki / 文档现状 | P0（严重冲突/重大缺失） | P1（重要过时/缺漏） | P2（细节/卫生） | 合计 |
|---|---|---|---:|---:|---:|---:|
| **A. 架构、Compose、Presets、CLI 与 Common 库** | 15 微服务 / 26 子模块 / 16 库 / 26 网关路由 / 6 预设 / `common-core` 31 类 | `architecture.md` 等停留 8 服务 9 库；`core`/`full` Compose 与预设三方冲突 | 7 | 13 | 6 | **26** |
| **B. 认证、多租户、工作流、调度与基础平台** | 14 服务多租户矩阵（7 ERP `tenantProvisioning: none`）；10 必需工作流模型；5 系统任务 | `sys_permission` 被误写为全局无租户；工作流漏 6 个 ERP/客商/信控模型与 SoD 守卫 | 8 | 13 | 8 | **29** |
| **C. CRM / SRM / 采购 / 固定资产** | 直采/关单/退货/换货补发/合同/独立质检/采购与资产期初/资产盘点/正交黑名单 | 采购与资产缺顶层事实页；设计基线与教程多处直接断言“无直采/无关闭/无盘点” | 17 | 19 | 11 | **47** |
| **D. 主数据 / 财务 / 销售 & ERP/MDM 专题** | BP-MDM-2026 企业客商治理、三层账期/汇率、信控资金池、四重防线、期初切账 423 | 全部 `docs/wiki/**` 停在 12-08；销售 409 节点与出库应收边界失实；全景图虚构事件 | 21 | 6 | 4 | **31** |
| **E. 库存 / 制造 / 项目 / 人力** | `inv_stock_*` / `manufacturing_*`；工时管理成本；薪酬三阶段双指纹；部门主管直属下属收窄 | 多篇表名/前缀/MQ/审计注解错误；薪酬漏记外部导入与计提；工时被误写为自动记账 | 13 | 16 | 8 | **37** |
| **F. 前端架构、工作台 IA、12 篇教程与截图** | 5 Store / 7 Composable / 17 财务页 / 8 主数据页 / 16 侧栏组 / 5 个 Partner 新页 0 图 | `frontend-patterns.md` 大面积过时；7 ERP 域未入截图覆盖门；3 组审批/拒绝图同字节复用 | 6 | 11 | 5 | **22** |
| **G. Wiki IA、链接边界与文档治理门禁** | 无 `.github/workflows/`；95 处（四语 380 处）已发布→未发布链接降级 GitHub 外链；4 篇 UTF-8 BOM | `README.md` 声称存在 `quality.yml`；`docs-quality.mjs` 对代码漂移、ERP 覆盖、同字节图失明 | 5 | 8 | 3 | **16** |
| **总计（去重前按域计）** | — | — | **77** | **86** | **45** | **208** |

> [!IMPORTANT]
> **四项经双重核实的高危误判澄清（已排除假阳性）**
> 1. **`docs/master*.md` 无 Node 摘要漂移，实为 UTF-8 BOM 污染**：全仓 579 份文档中仅 `docs/master{,.en,.jp,.kr}.md` 4 个文件带 UTF-8 BOM (`0xEF 0xBB 0xBF`)；Node `contentDigest()` 保留 BOM 与 `docs-manifest.yaml` 一致，但跨平台工具（如 .NET/Python `utf-8-sig`）会产生哈希分歧，且 `docs/.vitepress/dist/` 自 12-11 起未重编、`previous_review` 链断档。
> 2. **已加 `<!-- omni:source -->` 的 372 处四语代码摘录全部通过精确匹配**：说明带源码锚点的机制有效，当前大规模腐化全部发生在**未绑定锚点的文字叙述、表格、架构图、菜单路径与 12-08 后新增功能**。
> 3. **本地文件断链为 0，但存在 95 处（四语 380 处）“站点发布边界泄漏”**：文件在磁盘存在所以 `docs-quality.mjs --scope=links` 绿灯，但因目标未发布，`prepare-site.mjs` 会把它们重写为 GitHub `blob/main` 外链。
> 4. **`.github/workflows/` 经确认完全不存在**：[README.md](../../README.md#L62) 所称的 GitHub Actions 质量门 `quality.yml` 属于文档幻觉，且 [compose.tools.yaml](../../compose.tools.yaml) 的 `documentation` 服务也不运行 `docs-quality.mjs`。

### 1.2 四大系统性根因剖析

```mermaid
flowchart TD
    R1["根因1: BP-MDM-2026 D7 实施期冻结"] --> G1["12-08 至 12-19 巨量新功能未回写 Wiki"]
    R2["根因2: 8服务旧平台基线未随7大ERP升级"] --> G2["architecture/api-contract/tenancy/workflow/observability 大面积滞后"]
    R3["根因3: 质量门只查译文同步不查代码事实"] --> G3["零CI + ERP未入截图覆盖门 + 站内链接外链化放行"]
    R4["根因4: 工程真相源自身分裂"] --> G4["Compose profile vs Preset vs modules.yaml vs 前端代码互相打架"]
```

1. **制度性断档（`BP-MDM-2026` D7 纪律）**：[partner-mdm-architecture.md](../../docs/design/partner-mdm-architecture.md#L5) 在实施期冻结了 `docs/wiki/**` 修改，导致 2026-12-15~19 落地的企业级客商治理、三层账期/客商汇率、信控资金池、AR 收款取消、销售四重防线、3 个客商/信控工作流模型完全缺席 Wiki。
2. **平台层基线断层（10 月基线 vs 12 月 15 服务 ERP 架构）**：大量 P0 级平台工程事实（[architecture.md](../../docs/architecture.md)、[api-contract.md](../../docs/api-contract.md)、[core-flows.md](../../docs/core-flows.md)、[mq-reliability.md](../../docs/mq-reliability.md)、[scheduling.md](../../docs/scheduling.md)）和底座原理专题（`authentication-*`、`tenancy-*`、`workflow-*`、`observability-*`、`logging-*`、`mq-*`、`distributed-jobs-*`）停留在 10 月中下旬，仍按 8 微服务 / 9 数据库 / 8100–8107 / 19900–19907 描述。
3. **质量门禁结构性盲区**：`docs-quality.mjs` 仅保证“中文与三语译文一致”和“已登记模块有合法 PNG”，无法检测代码与文档事实漂移、未登记的 7 个 ERP 模块、同字节伪多态截图、未纳管文件及站内链接外链化。
4. **工程配置与代码多头漂移**：`compose.apps.yaml`、`compose.yaml`、`scaffold/presets/*.yaml`、`scaffold/catalog/modules.yaml`、CLI 黄金脚本及前端部分页面本身存在不一致，必须先裁决单一真相源再写 Wiki。

---

## 二、全量 Gap 分类详细清单

### 域 A：平台架构、Compose / Presets / CLI、10 个 Common 库与可观测/调度/MQ 底座

| 编号 | 级别 | 受影响文档 | Wiki 当前说法 | 代码 / 配置真实情况 | 整改动作 |
|---|---|---|---|---|---|
| **A-01** | **P0** | [preset-core.md](../../docs/wiki/preset-core.md#L72-L81)、[preset-full.md](../../docs/wiki/preset-full.md#L98-L117)、[preset-erp-full.md](../../docs/wiki/preset-erp-full.md#L77-L86)、[docker-deployment.md](../../docs/docker-deployment.md#L26) | `--profile core` 启 8 容器不含业务/MQ；`--profile full` 分别被写成 15+1、9 应用或 23 容器 | [compose.apps.yaml](../../compose.apps.yaml#L597-L601) 中 `omni-master` 挂了 `core` profile 且依赖 `rocketmq-broker`；全部 7 个 ERP 服务均挂了 `full` profile（实际拉起 **23 容器**）；[compose.yaml](../../compose.yaml#L8-L13) `x-omni-profile-modules` 仅列 8 服务；`start.sh/bat` 不支持 `erp-full` | **先统一工程口径**（拆出 `erp-full` profile 并把 `omni-master` 移出 `core`，或明确 `--profile full` = `erp-full`），再同步刷新 4 篇文档 |
| **A-02** | **P0** | [architecture.md](../../docs/architecture.md#L90-L135)、[L234-L321](../../docs/architecture.md#L234-L321) | 8 个微服务、19/20 Maven 项目、端口 `8100–8107`、9 数据库目标、7 业务库 Outbox、4 套租户前缀 | [pom.xml](../../omni-backend/pom.xml#L21-L48) 为 **26 子模块 / 27 项目、15 微服务（`8100–8114` / 管理 `19900–19914`）**；[MigrationTargetCatalog.java](../../omni-backend/omni-db-migrator/src/main/java/com/omni/dbmigrator/migration/MigrationTargetCatalog.java) 为 **16 目标（14 业务库 + 2 厂商库）**；**11 个业务库**含 `sys_mq_message`；**11 服务**使用 `omni-common-service` 与 11 套租户表前缀 | 全面重写 `architecture.md` §4/5/9/10/11 |
| **A-03** | **P0** | [preset-dependency-matrix.md](../../docs/preset-dependency-matrix.md#L16-L27) | `master` 可选模块为“无”；`sales` 必选依赖漏 `finance` | [modules.yaml](../../scaffold/catalog/modules.yaml#L218) `master.optionalModules` 含 5 项；[L663-L669](../../scaffold/catalog/modules.yaml#L663-L669) `sales` 强依赖 `finance`；同时 `modules.yaml` 自身漏 `inventory` 端口 `9909` 与 `warehouseReceiptRetryHandler` | 先修 `modules.yaml`，再运行 `npm run docs:preset` 重生成四语矩阵 |
| **A-04** | **P0** | [api-contract.md](../../docs/api-contract.md#L127-L162) | Gateway 12 条显式路由（2 条 `no://op`）；`AuthFilter` 精确白名单 6 条 | [application.yml](../../omni-backend/omni-gateway/src/main/resources/application.yml#L32-L165) 实为 **26 条路由（9 条 `no://op` + 7 条新 ERP 路由）**；[AuthFilter.java](../../omni-backend/omni-gateway/src/main/java/com/omni/gateway/filter/AuthFilter.java#L321-L329) 精确白名单 7 条（漏 `/api/auth/session-check`） | 补全 26 路由、9 屏蔽路由与 `/api/auth/session-check` |
| **A-05** | **P0** | [common-core.md](../../docs/wiki/common-core.md#L24)、[L367-L405](../../docs/wiki/common-core.md#L367-L405) | Mermaid 图标注 `omni-gateway` 依赖 `common-core`；称仅 18 个 Java 文件 | `omni-gateway` **不依赖 `common-core`**；`omni-common-core` 实为 **31 个 Java 文件**，漏记 `partner`(2)、`finance`(4)、`workflow`(4) 契约族及 3 个内部 DTO | 删除 Gateway 依赖箭头，更新类数为 31 并补写 3 个新增契约族 |
| **A-06** | **P0** | [outbox-development.md](../../docs/wiki/outbox-development.md#L7-L17) | 宣称 `--profile full` + `compose.teaching.yaml` 实现 16 服务“零宿主端口”隔离 | `compose.teaching.yaml` 未重置 7 个 ERP 服务端口，执行命令会直接绑定宿主机 `8108–8114` 产生端口冲突 | 补齐 `compose.teaching.yaml` 7 服务端口重置或改用 CLI 预设启动，并决定该文归档/更新 |
| **A-07** | **P0** | [preset-quick-selection.md](../../docs/preset-quick-selection.md#L44)、[harness-secondary-development.md](../../docs/wiki/harness-secondary-development.md#L183) | 宣称 `test:preset-golden` 与结构门覆盖“全部六预设” | `preset-golden.mjs` 等 4 个 CLI 黄金脚本硬编码 `OFFICIAL_PRESETS = ['core','workflow','crm','supply-chain','full']`（5 预设），传入 `erp-full` 直接报错 | 将 `erp-full` 接入 4 个黄金脚本，或在文档中如实标注当前仅覆盖 5 预设 |
| **A-08** | **P1** | [docker-deployment.md](../../docs/docker-deployment.md#L65-L504)、[AGENTS.md](../../AGENTS.md#L107-L122)、[backend-patterns.md](../../docs/backend-patterns.md#L187-L346) | 后端 8 服务、端口 `8100–8107` / `19900–19907`、种子清单 `1.0.3-erp-repair`（33 sources / 44 assertions） | 实为 15 服务、`8100–8114` / `19900–19914`；[manifest.yaml](../../database/seed/manifest.yaml) 已升至 **`1.0.22-partner-mdm-hardening`（67 sources / 12 modules / 74 assertions）** | 同步端口总表、服务清单、种子清单口径及 `.env.example` |
| **A-09** | **P1** | [observability.md](../../docs/observability.md)、[observability-design.md](../../docs/wiki/observability-design.md)、[observability-principles.md](../../docs/wiki/observability-principles.md)、[observability-metrics.md](../../docs/wiki/observability-metrics.md) | 管理端口 `19900–19907`、8 个抓取目标、Service RED 3 面板、MQ Outbox 3 面板、Inbox 仅 3 服务 | [prometheus.yml](../../observability/prometheus/prometheus.yml#L35-L53) 已抓取全部 **15 目标（`19900–19914`）**；`service-red.json` 现有 **20 面板**（含 17 个 ERP 业务面板）、`mq-outbox.json` 现有 **5 面板**；Inbox 覆盖 6 服务 + 1 公共组件；漏记 4 个自定义业务指标 | 同步 15 目标、新面板清单、4 个业务指标与 Inbox 全覆盖范围 |
| **A-10** | **P1** | [scheduling.md](../../docs/scheduling.md)、[common-job.md](../../docs/wiki/common-job.md)、[distributed-jobs-principles.md](../../docs/wiki/distributed-jobs-principles.md)、[distributed-jobs-project.md](../../docs/wiki/distributed-jobs-project.md) | 仅列 `operLogArchiveHandler` 与 `mqRelayHandler` 2 个系统任务；`/api/job/system-job/*` 未标明仅代理 `omni-base` | 实际存在 **5 个双注解系统任务**，新增 `creditReconciliationJobHandler`、`creditTempLimitExpiryJobHandler`（`omni-finance`）、`warehouseReceiptRetryHandler`（`omni-inventory`）；11 个执行器 AppName（端口 `9900–9911` 不含 `9902`） | 补全 5 个系统任务清单、11 个执行器范围与 `/api/job/system-job/*` 单服务边界 |
| **A-11** | **P1** | [preset-supply-chain.md](../../docs/wiki/preset-supply-chain.md)、[preset-full.md](../../docs/wiki/preset-full.md)、[preset-erp-full.md](../../docs/wiki/preset-erp-full.md) | `supply-chain`/`full` 漏 `master` 端口 `9908`、`8108` 检查、`omni-master.yml` 及原位替换镜像；`erp-full` 将宿主端口标为“内部端口”、漏 `omni-db-migrator` 且依赖图与 `modules.yaml` 不符 | `master` 端口为 `[8108, 19908, 9908]`；`supply-chain` 实为 9 应用 / 35 端口记录（34 唯一）；`full` 实为 10 应用 / 38 记录（37 唯一）；`erp-full` 为 23 Compose 服务 | 修正端口表口径、总数、Nacos 配置、原位命令与依赖图 |
| **A-12** | **P1** | [common-mqlog.md](../../docs/wiki/common-mqlog.md)、[common-service.md](../../docs/wiki/common-service.md)、[common-operlog.md](../../docs/wiki/common-operlog.md)、[mq-reliability.md](../../docs/mq-reliability.md) | `common-mqlog` 15 类、`common-service` 29 类（4 服务）、`@OperLog` 5 服务 28 文件；`mq-reliability` 漏 ERP 主题 | 实际：`common-mqlog` **17 类**（增 `StockPostingEvent`/`StockPostingProjection`、`MqRelayJobRegistrar`）；`common-service` **35 类 / 11 服务**（增 `OrderOpening*`、`ApprovedTaxProjection`、`ProjectOrder*/ProfitDelegation`）；`@OperLog` **9 服务 55 文件**；新增 9 个 ERP MQ 主题 | 全面更新 3 篇 Common 文档及 `mq-reliability.md` |
| **A-13** | **P1** | [source-map.md](../../docs/reference/source-map.md)、[custom-preset-tutorial.md](../../docs/custom-preset-tutorial.md)、[preset-maintenance.md](../../docs/preset-maintenance.md)、[scaffold-development.md](../../docs/guides/scaffold-development.md) | `source-map.md` 完全缺少 7 大 ERP 服务后端入口及 `omni-db-migrator`/`omni-common-operlog`；旧脚手架文档仍写“五预设” | 7 个 ERP 服务均已正式存在；正式预设已增至 6 套；`README.md:62` 虚构 `.github/workflows/quality.yml` | 补全 `source-map.md` 后端入口；统一“六预设”；修复或补建 `quality.yml` |
| **A-14** | **P2** | [common.md](../../docs/wiki/common.md#L59)、[common-redis-reactive.md](../../docs/wiki/common-redis-reactive.md#L72)、[common-workflow.md](../../docs/wiki/common-workflow.md#L5)、[logging-audit.md](../../docs/wiki/logging-audit.md)、[harness-secondary-development.md](../../docs/wiki/harness-secondary-development.md#L27-L61)、[preset-core/workflow/crm.md](../../docs/wiki/preset-core.md#L89) | 源码行号微漂移（`JacksonConfig:36`→`38`、`MqLogAutoConfiguration:101-118`→`101-122`）；Servlet 服务与工作流调用方未含 ERP；`stop` 命令漏 7 个 ERP 容器；步骤 3 缺 `cd` | 14 Servlet 服务；6 工作流接入服务；`manufacturing/project/hr` 未引入 `@OperLog` | 逐项修补行号、清单与操作命令 |

---

### 域 B：认证授权、多租户与数据权限、工作流引擎、基础平台

| 编号 | 级别 | 受影响文档 | Wiki 当前说法 | 代码 / 配置真实情况 | 整改动作 |
|---|---|---|---|---|---|
| **B-01** | **P0** | [tenancy-background.md](../../docs/wiki/tenancy-background.md#L64)、[tenancy-design.md](../../docs/wiki/tenancy-design.md#L56) | 将 `sys_permission` 归类为“全局无租户权限码目录” | [0001-auth-schema.yaml](../../database/changelog/auth/0001-auth-schema.yaml#L119-L137) 强制 `tenant_id NOT NULL`；`AuthTenantTemplateProvisioner` 开通新租户时按模板克隆权限树 | 立即纠正 `sys_permission` 为**按租户隔离表**，仅 `sys_tenant`/`sys_user_job_type`/`oauth2_registered_client` 为全局目录 |
| **B-02** | **P0** | [tenancy-request.md](../../docs/wiki/tenancy-request.md#L93-L104)、[tenancy-permissions.md](../../docs/wiki/tenancy-permissions.md#L79-L89) | 仅覆盖 CRM/SRM/Procurement/Asset 四套表前缀与数据权限 | **7 大 ERP 服务全开 `TenantLine`**，但**仅 4 个开 `data-scope`**（`master` 含法人上下文、`finance` 信控 4 表、`project` 含成员表、`hr` 含 `@HrAnyDataScope` 及薪酬 3 表限 `ALL/TENANT`），**`inventory`/`sales`/`manufacturing` 明确 `data-scope.enabled=false`**；`asset` 已增 `ast_stocktake` 子表 | 补全 14 服务多租户与数据权限真相矩阵 |
| **B-03** | **P0** | 全套 `docs/wiki/tenancy-*.md`（6 篇） | 完全缺失新租户开通编排及各模块初始化能力边界 | `TenantProvisionServiceImpl` 维护 `PROVISIONING/ACTIVE/FAILED` 状态机；[modules.yaml](../../scaffold/catalog/modules.yaml) 中 6 服务为 `event` 自动初始化，**7 大 ERP 服务全部为 `tenantProvisioning: none`**（新租户无默认法人/科目/仓库/假别等业务种子） | 新增《新租户开通编排与模块初始化边界》小节并警示 ERP `none` 约束 |
| **B-04** | **P0** | [workflow.md](../../docs/workflow.md#L179)、[core-flows.md](../../docs/core-flows.md#L1383) | `RequiredWorkflowModelInitializer` 仅校验默认租户 4 个必需模型 | [RequiredWorkflowModelInitializer.java](../../omni-backend/omni-workflow/src/main/java/com/omni/workflow/config/RequiredWorkflowModelInitializer.java#L38-L51) 现强制校验并发布 **10 个模型**（新增付款、HR 休假、盘点处置、客商两阶段准入、客商变更、临时授信），且对 3 个 BP-MDM/信控模型执行旧版自动升级重发 | 更新为 10 个必需模型清单与旧版自动升级机制 |
| **B-05** | **P0** | [workflow-design.md](../../docs/wiki/workflow-design.md#L52) | 声称 `omni-workflow` 仍通过“直接 JDBC”读 Auth 库 | 跨库直连 JDBC 已彻底移除，全部收口至 `AuthInternalClient` → `InternalWorkflowIdentityController`（13 端点）与 `InternalUserController` | 更正为内部 HTTP Feign 边界（顺便清理 `WorkflowIdentityService.java:10` 旧 Javadoc） |
| **B-06** | **P0** | [workflow.md](../../docs/workflow.md)、全套 `docs/wiki/workflow-*.md`（7 篇） | `workflow.md` 缺 6.4 客商/信控模型；7 篇原理 Wiki 完全未涵盖 6 个 ERP/客商/信控专用模型及 `omni-workflow → omni-master` 依赖 | 新增 `partner_onboarding_two_stage`、`partner_change_approval`、`credit_temp_limit_approval`；`ScopedRoleAssignmentListener` 新增 3 条专用分派短路分支；新增 `PaymentApprovalMasterClient` 实时查 `omni-master` 法人权限 | 在 `workflow.md` 新增 6.4 节，同步更新 `workflow-design/assignment/models/events.md` |
| **B-07** | **P0** | [workflow.md](../../docs/workflow.md#L107)、[workflow-tasks.md](../../docs/wiki/workflow-tasks.md#L55-L77) | 声称审批 `complete` 不过滤保留变量，且所有任务处理人均可加签/减签/委派 | [WorkflowApprovalServiceImpl.java](../../omni-backend/omni-workflow/src/main/java/com/omni/workflow/service/impl/WorkflowApprovalServiceImpl.java#L63-L207) 对 4 类受控流程（付款/休假/盘点/客商信控）**400 拒绝任何附加 variables、409 禁用加减签与委派、403 执行严格 SoD 与实时复核** | 拆分为“通用流程”与“受控财务/HR/客商/信控专用流程”双守卫矩阵 |
| **B-08** | **P0** | [usage-platform.md](../../docs/wiki/usage-platform.md#L285-L294) | 将「消息记录」页写成全平台统一死信处理入口 | [MqMessageAggregationServiceImpl.java](../../omni-backend/omni-base/src/main/java/com/omni/base/service/impl/MqMessageAggregationServiceImpl.java#L35-L42) **仅聚合 `omni-base` 与 `omni-crm` 两库**，其余 9 个含 Outbox 的服务均不显示；且 `FAILED`/`DEAD_LETTER` 均可重发 | 在 5.2 节显著位置披露聚合范围边界与状态动作条件 |
| **B-09** | **P1** | [core-flows.md](../../docs/core-flows.md#L33-L52)、[L921](../../docs/core-flows.md#L921) | 租户查询漏 `provisioning_status = 'ACTIVE'`；登录后跳转写“工作台”；`base.sql` 写 3 类型/7 条 | `TenantServiceImpl` 拒绝非 `ACTIVE` 租户（409）；内部登录默认跳官网首页 `/`；租户 1 实际拥有 **18 字典类型 / 90 条数据** | 同步修正 Flow 1 与 Flow 9 |
| **B-10** | **P1** | [authentication-password.md](../../docs/wiki/authentication-password.md)、[authentication-security.md](../../docs/wiki/authentication-security.md) | 缺失 D01 租户登录失败策略（乐观锁/Lua 窗口冻结/503 fail-closed）与 D02 登录记录只读投影 API（90 天窗口/脱敏/白名单） | 已落地 `sys_auth_login_policy`、`SystemConfigController`、`LoginRecordController` | 补充 D01/D02 机制与排障说明 |
| **B-11** | **P1** | [workflow.md](../../docs/workflow.md#L39)、[L135-L137](../../docs/workflow.md#L135-L137)、[workflow-assignment.md](../../docs/wiki/workflow-assignment.md#L16-L50)、[common-workflow.md](../../docs/wiki/common-workflow.md#L148) | 声称幂等不比对变量摘要；`ProcessInstanceServiceImpl` 漏盘点变量与受控模型禁直发；误称 `UserGroupLookup` 被候选人监听器调用；`modelKey` 禁下划线但 3 个官方模型含下划线 | 受控意图强制 SHA-256 `intentHash` 比对；普通入口禁发付款/休假/盘点模型；`UserGroupLookup` 仅供 Flowable `CandidateManager`；3 个 BP-MDM 模型经 SQL 种子绕过 HTTP `@Pattern` | 逐项精准纠偏并刷新 `workflow-assignment.md` 源码摘录 |
| **B-12** | **P1/P2** | [usage-platform.md](../../docs/wiki/usage-platform.md)、[authentication-security.md](../../docs/wiki/authentication-security.md)、[authentication-framework.md](../../docs/wiki/authentication-framework.md)、[tenancy-request.md](../../docs/wiki/tenancy-request.md) | 未说明工作台由前端直连聚合（`omni-base` 无 BFF）；漏 `RedisKeyStoreLoader`、`OAuth2TokenEventListener`、Jackson 3 PTV 白名单、`omni-auth` 4 组内部控制器、网关 `TenantHeaderValidationFilter (order=100)` 与 `0052` 新角色体系 | 源码全部已实现 | 分别补入对应专题与排障索引 |

---

### 域 C：CRM / SRM / 采购（Procurement）/ 固定资产（Asset）

| 编号 | 级别 | 业务域与受影响文档 | Wiki 当前说法 | 代码真实情况 | 整改动作 |
|---|---|---|---|---|---|
| **C-01** | **P0** | **CRM**：[crm.md](../../docs/crm.md)、[crm-design.md](../../docs/design/crm-design.md)、[usage-crm.md](../../docs/wiki/usage-crm.md) | ① 删除仅校验商机；② 主权限表漏 `rename/tax-change`；③ 正交黑名单文内自相矛盾且教程错写“仅活跃可拉黑、恢复回活跃”；④ 缺失信用代码去空白大写规范化与租户唯一守卫（409） | ① `MasterInternalClient` 删除前校验 Master 下游引用（409/503 fail-closed）；② `CustomerServiceImpl.update` 强校 `crm:customer:rename` 与 `crm:customer:tax-change`（403）；③ `0005` 支持任意非黑名单态拉黑并按 `pre_blacklist_status` 恢复；④ `0004/0006` 生成列 `active_credit_code_guard` 唯一守卫 | 合并 `crm.md` 文末错位 `5.5` 节入正文，同步修订状态机、权限表、Master 依赖及 `usage-crm.md` |
| **C-02** | **P1** | **CRM**：[crm.md](../../docs/crm.md)、[usage-crm.md](../../docs/wiki/usage-crm.md) | 漏 `InternalOpportunityController`；Outbox 漏 6 类事件且误称 Master 回写 CRM；教程漏「查看统一客商 360」按钮、黑名单双标签与无 PII 编辑字段置灰 | CRM 为单向事件发布方（共 11 类事件，无 `partnerId` 列及回写消费者）；前端已增 `goPartner360` 按钮与 `!canViewPii` 禁编 | 补全 11 类事件、内部商机接口与教程操作说明 |
| **C-03** | **P0** | **SRM**：[srm.md](../../docs/srm.md)、[srm-design.md](../../docs/design/srm-design.md)、[usage-srm.md](../../docs/wiki/usage-srm.md) | ① 正交黑名单文内重号 `## 6.` 矛盾，教程错写恢复一律回 `APPROVED`；② 漏 `GET /api/srm/supplier/{supplierId}/performance`（外部端点实为 78 非 77）及跨 Procurement 内部调用 | ① `0004` 与 `SrmStateMachine` 支持 `SUSPENDED ↔ BLACKLISTED` 并恢复原态；② `SupplierInsightController` + `ProcurementInternalClient` 已提供供应商采购履约查询 | 消除重号 `## 6.`，更新状态机、78 端点表与教程 |
| **C-04** | **P1** | **SRM**：[srm.md](../../docs/srm.md)、[usage-srm.md](../../docs/wiki/usage-srm.md) | Outbox 漏 `srm.supplier.updated.v1`（13 类非 12 类）；教程漏「查看统一客商 360」按钮与准入自动初始化首条综合风险评估 | `SupplierServiceImpl` 发布 `srm.supplier.updated.v1`（注意门户修改资料暂不发）；准入通过自动转正 `TMP-` 编号并初始化风险评估 | 补齐 13 类事件、门户边界、自动风险评估与前端 360 按钮说明 |
| **C-05** | **P0** | **采购**：[procurement-design.md](../../docs/design/procurement-design.md)、[usage-procurement.md](../../docs/wiki/usage-procurement.md) | ① 多处断言“订单只由 RFQ 定点生成、无外部 create”；② 断言“无关闭订单入口”；③ 采购退货与已关单换货自动补发（`REPLACEMENT` PO）工程文档全缺失、教程未指明入口藏在概览底部；④ 采购合同仍标 Phase 2 未实现；⑤ 期初导入与税务配置冻结全缺失；⑥ 财务预算占用/释放与 Master 供应商法人绑定/黑名单强拦截（`RfqServiceImpl`/`PurchaseOrderServiceImpl`）全缺失；⑦ 独立质检权限（`procurement:goods-receipt:quality`）文内自相矛盾且教程未讲职责分离 | `0004`~`0012` 共 9 个迁移已全栈落地：直采 `POST /purchase-order/direct`（4 种 PO 来源）、关单 `POST /{id}/close`、退货 `proc_purchase_return` + 双向 MQ + 换货草稿补单（禁删）、合同 `proc_contract`（后端 API 已上，前端 UI 待补）、期初 `POST /opening`、税务 `erp_tax_configuration_projection`、财务预算 `FinanceBudgetClient`、Master 法人绑定复核、独立质检 SoD；端点已增至 **63 外部 + 9 内部**，新增 **6 个权限码** | **新建 `docs/procurement.md`** 承载现行契约，收敛 `procurement-design.md` 为设计历史；重写 `usage-procurement.md` 消除矛盾并补齐直采/关单/退货/独立质检/项目/税务/过账回执章节 |
| **C-06** | **P1** | **采购**：[procurement-design.md](../../docs/design/procurement-design.md)、[usage-procurement.md](../../docs/wiki/usage-procurement.md) | 漏全链路 `project_id` 与 `(materialId, projectId)` 行唯一规则；漏 `proc_stock_posting`、5 类新发布事件、4 个新消费函数、前端 `StockPostingResults` 与新表租户/数据权限边界 | 迁移 `0007`/`0010` 与前端已全面接入 | 补齐项目归属、15 发布事件 + 7 消费者与权限边界 |
| **C-07** | **P0** | **固定资产**：[asset-design.md](../../docs/design/asset-design.md)、[usage-asset.md](../../docs/wiki/usage-asset.md) | ① 断言“资产盘点不进入 MVP / 归 Phase 2”、仅 5 张表，漏 4 个 `/api/asset/stocktake` 端点、`FinanceAssetClient` 盘亏核销凭证、`StocktakeDialog.vue`；② 漏实物资产期初 `POST /api/asset/asset/opening`（`asset:asset:opening`）、`InternalAssetOpeningController`（`GET /api/internal/asset/opening-cards/{id}`）与 `AssetOpeningMasterClient`；③ 外部/内部端点数仍写 32+1（实为 **37 外部 + 2 内部**）；④ 教程 `asset-transfer-approval.png` 与 `asset-disposal-approval.png` 与 `platform-approvals.png` **三图同字节** | 迁移 `0003`/`0004`/`0005` 已落地第 6 张表 `ast_stocktake`、盘点四端点与财务凭证联动、实物期初导入与内部核对接口；前端新增 `StocktakeDialog.vue` 与 `asset-stocktake.ts` | **新建 `docs/asset.md`** 承载现行契约；补齐盘点操作步骤与期初建账说明；重拍真实独立调拨/处置审批待办截图 |

---

### 域 D：主数据（Master / BP-MDM-2026）、财务（Finance）、销售（Sales）与 ERP/MDM 专题

| 编号 | 级别 | 受影响文档 | Wiki 当前说法 | 代码真实情况 | 整改动作 |
|---|---|---|---|---|---|
| **D-01** | **P0** | [usage-master.md](../../docs/wiki/usage-master.md) | ① 仅列 4 个台账（缺 3 新页）；② 客商章完全缺失建档向导/预判重、统一 360 抽屉、法人绑定与 5 类子资源、正交三态/黑名单、更名/停用防线、PII 脱敏；③ 完全缺失「客商审核台」「客商治理策略」「关联客商群组」三大页面；④ 漏“我方法人自动同步 `INT-*` 内部客商” | `0051` 新增 `master:partner-review/policy/group` 共 **8 页**；`PartnerCreateWizard` + `PartnerOverviewDrawer` + `PartnerGovernanceController` + `PartnerPolicyController` + `PartnerGroupController` + `PartnerWorkflowConsumer` 全部已落地 | 全面重构 `usage-master.md`（新增 3 章并重写第 1/3 章），补拍 3 新页与 360 抽屉四语图 |
| **D-02** | **P0** | [usage-finance.md](../../docs/wiki/usage-finance.md)、[finance.md](../../docs/finance.md#L24-L38) | ① 教程称 14 页、`finance.md` §3 称 14 页（与自身 §5 矛盾）；② 教程完全缺失「财务客商与账期汇率（`finance:partner-finance`）」与「客商信控与资金池（`finance:credit-pool`）」及 2 个信控 XXL-JOB；③ AR 3.3 节漏账期/到期日、收款单页签与取消收款回滚；④ `finance.md` §5 多写了 2 张未被 `FinanceDataPermissionHandler` 拦截的表（`fin_partner_settlement_rule`/`fin_partner_fx_rate`） | 财务实为 **1 概览 + 16 独立页 = 17 页**；`0039`~`0042` 落地付款条件、三层结算规则、客商汇率、信控资金池 5 表与方案 A 预收缓冲、AR 收款取消红冲；[FinanceDataPermissionHandler.java](../../omni-backend/omni-finance/src/main/java/com/omni/finance/security/FinanceDataPermissionHandler.java#L36-L53) 仅拦 4 张信控表 | 补全 `usage-finance.md` 2 个新页面与 AR 新能力章节；统一 `finance.md` 17 页口径并核定 2 张表数据权限是补代码还是改文档 |
| **D-03** | **P0** | [usage-sales.md](../../docs/wiki/usage-sales.md)、[sales.md](../../docs/sales.md#L11-L18) | ① 错将 409 映射缺失拦截写在“确认下单/转单”阶段；② 错称出库/销退经 Outbox 自动驱动财务应收开票与红字冲减；③ 完全缺失下单四重防线（法人权限/客商三态与法人绑定/逾期硬拦截/信控冻结+事务回滚补偿+销退解冻）；④ 缺失含税报价、项目归属、库存预留/释放与销售期初导入（`sales:order:opening`） | `createQuote()` 触发 409 映射缺失；`omni-sales` **零 Outbox 发送**（仅消费 3 主题投影，同步 Feign 调库存/信控，应收开票由财务主动拉单）；`confirmQuote()` 执行四重防线，`returnGoods()` 触发信控解冻；`0007` 落地期初导入 | 彻底修正 `sales.md` 与 `usage-sales.md` 触发节点、跨服务边界，补全四重防线、含税/项目报价与期初导入 |
| **D-04** | **P0** | [erp-architecture-panorama.md](../../docs/wiki/erp-architecture-panorama.md) | 时序图 L23 虚构 `CRM/Sales ->> FIN: Outbox 事件 → 生成应收与收入凭证`；同步防线未含 BP-MDM-2026 客商准入/逾期/信控冻结 | `INV ->> FIN`（Outbox 成本凭证）+ `FIN ->> SAL`（同步 Feign 拉单开票/外部税务回执）+ `SAL ->> MDM/FIN`（四重同步防线） | 重绘跨模块全景时序图与四条铁律表 |
| **D-05** | **P0** | [mdm-event-sync-inbox.md](../../docs/wiki/mdm-event-sync-inbox.md)、[mdm-why-hub-and-spoke.md](../../docs/wiki/mdm-why-hub-and-spoke.md) | 消费组仍写单一 `omni-master-sync-group`；漏 `master-domain-event` 出站广播、信用代码第一优先归并、工作流回执收件箱；断言 `omni-master` 无行级数据权限 | 已拆为 **4 个独立消费组**；`MasterDomainEventPublisher` 广播 v2 信封出站事件；`MasterDataPermissionHandler` 已对 `md_partner_legal_entity` 与 `md_partner_change_request` 启用行级与法人隔离 | 更新 2 篇 MDM 专题反映双向事件、4 消费组与 SAP BP 三层视图隔离 |
| **D-06** | **P1** | [mdm-authority-boundaries.md](../../docs/wiki/mdm-authority-boundaries.md)、[mdm-fallback-and-guardrails.md](../../docs/wiki/mdm-fallback-and-guardrails.md)、[erp-auto-posting-closing.md](../../docs/wiki/erp-auto-posting-closing.md) | 权威矩阵缺客商子表/账期/信控归属；降级矩阵缺 BP-MDM-2026 Fail-Closed vs 财务 `PartnerMasterGuard` Fail-Open 对照；自动过账专题缺 **7 类受控子账凭证禁直冲规则**、**四维期初开账与切账冻结（HTTP 423）**、税务引擎、盘点两阶段审批与银行受控绑定 | `LedgerPostingServiceImpl`、`OpeningCutoverController`、`TaxReceiptController`、`BankController`、`MultiLedgerController`/`BudgetController`/`FixedAssetController`（后三者后端 API 已就绪、前端待开菜单）全部已落地 | 补全 3 篇架构专题的新增治理与会计保护机制 |
| **D-07** | **P1/P2** | [partner-mdm-architecture.md](../../docs/design/partner-mdm-architecture.md)、[mdm-governance.md](../../docs/design/mdm-governance.md)、[master.md](../../docs/master.md#L39) | `partner-mdm-architecture.md` 第 2/3/5 章残留 **8 处初稿表名/列名/枚举**（如虚构 `md_partner_change_diff`、KV 式 `md_partner_policy`）且 L5 仍冻结 Wiki；`mdm-governance.md` 消费组过时；`master.md:39` 简写内部路径有歧义且漏 2 个内部端点 | 以 `database/changelog/master/0006~0008` 与 `InternalMasterDataController` 为准 | 按最终 DDL 修正 8 处偏差，解除 L5 冻结条款，补全 `master.md` 完整内部路径 |

---

### 域 E：库存（Inventory）、制造（Manufacturing）、项目（Project）、人力（HR）

| 编号 | 级别 | 业务域与受影响文档 | Wiki 当前说法 | 代码真实情况 | 整改动作 |
|---|---|---|---|---|---|
| **E-01** | **P0** | **库存**：[inventory.md](../../docs/inventory.md)、[erp-inventory-valuation.md](../../docs/wiki/erp-inventory-valuation.md) | ① 表名写 `inv_balance`/`inv_movement`；② 写存在 `inventory-domain-event` 主题且销售/制造经 MQ 消费；③ 将 `reservedQty` 写成独立第四物理桶且宣称支持“工单预留” | ① 真实表名 **`inv_stock_balance` / `inv_stock_movement`**；② 不存在 `inventory-domain-event`，真实 Outbox 为 `inventory-stock-movement-event` + `inventory-supplier-return-event`，消费者仅 2 个（采购收货/退货），销售/制造全走同步 HTTP；③ `reservedQty` 为 `availableQty` 内部销售预留占用（自由可用=`available-reserved`），无工单预留 | 全面纠偏表名、MQ/HTTP 边界与三桶+预留占用语义 |
| **E-02** | **P0** | **制造**：[manufacturing.md](../../docs/manufacturing.md)、[usage-manufacturing.md](../../docs/wiki/usage-manufacturing.md)、[erp-mfg-project-hr-integration.md](../../docs/wiki/erp-mfg-project-hr-integration.md) | ① 表前缀写 `mfg_`、声称含 `sys_mq_message` 与 `@OperLog`、称经事件联动库存/财务；② 声称每笔成本均有可点击直链 `voucherId`；③ MRP 未映射在途物料写反为“跳过该条在途供给” | ① 全部 17 张表前缀为 **`manufacturing_`**，**零 MQ / 零 `sys_mq_message` / 零 `@OperLog`**，全部同步 Feign；② 仅 `OPERATION`/`SCRAP` 回写 `voucherId`（`MATERIAL`/`COMPLETION` 恒 `null`），且前端为纯文本不可点击；③ MRP 未跳过，而是退化按 `(materialCode, unit)` 兜底匹配，且告警横幅不落库刷新即失 | 修正表前缀、同步调用架构、`voucherId` 适用范围与 MRP 兜底逻辑 |
| **E-03** | **P0** | **项目**：[project.md](../../docs/project.md)、[usage-project.md](../../docs/wiki/usage-project.md)、[erp-mfg-project-hr-integration.md](../../docs/wiki/erp-mfg-project-hr-integration.md) | ① 声称工时确认“推送财务记账，每分利润均有总账依据”；② 称项目利润页可按“会计期间”查询且未提权限分层；③ `project.md` 声称含 `sys_mq_message` 与 `@OperLog` | ① `confirmTimesheet` 仅写 `prj_rate_snapshot` 费率快照，工时为**管理成本（`voucherId` 恒 `null`）**，不生凭证；② 前端 `views/project/profit/index.vue` **无期间选择器（硬编码 `'2026-11'`）**，且后端按 `read/detail/voucher:list` 四层裁剪；③ 零 `sys_mq_message`、零 `@OperLog` | 更正工时管理成本口径、补充四层盈利权限裁剪与前端期间现状（或补前端控件） |
| **E-04** | **P0** | **人力**：[hr.md](../../docs/hr.md)、[usage-hr.md](../../docs/wiki/usage-hr.md)、[erp-mfg-project-hr-integration.md](../../docs/wiki/erp-mfg-project-hr-integration.md) | ① 薪酬跳过“外部算薪导入 `hr_payroll_batch` + 财务计提交接 `hr_payroll_handoff`”，错写成冻结输入后直交财务付款；② 错称 `DEPT_LEADER` 可见本部门全部员工；③ `hr.md` 声称含 `sys_mq_message` 与 `@OperLog` | ① 实为**三阶段 + 三指纹**：输入封存（`sourceSha256`）→ 外部结果导入与批准（`contentSha256`）→ 交接财务生成计提凭证（`requestSha256`）→ 财务付款生成付款凭证；② `HrServiceImpl` 服务层对非 HR 硬收窄为**本人 + 直属下属（`manager_user_id`）**，敏感字段仅 `HR_ADMIN`/`hr:employee:sensitive` 可见；③ 零 `sys_mq_message`（仅消费）、零 `@OperLog` | 重写薪酬三阶段链路，对齐 `DEPT_LEADER` 实际权限边界与审计现状 |
| **E-05** | **P1** | 4 域工程事实、使用教程与专题 | 漏记：① 库存期初（`inv_opening_batch`）、盘点批次切片与财务两步审批（`erp-stocktake-resolution`）、归零尾差 `0.01` 保护与 `inv_issue_valuation_exception`、历史估值重算、乱序质检重试任务、库位仅参照未落账实核算；② 制造独立质检 `OMNI_INDEPENDENT_MANUFACTURING_QUALITY_TENANT_ID`、WIP 双口径与四类分录/失败阻塞、BOM/退料仅后端 API、报工单位为分钟；③ `ProjectDataPermissionHandler` + 跨服务 HMAC `ProjectProfitDelegation`、成员/预算仅后端 API、项目任务上下布局与工具栏预填费率交互；④ HR 无编辑/调岗/离职 API、列表无账号映射列、`HrAnyDataScope` + 工资三表限 `ALL/TENANT`、请假流程 `DRAFT` 发布前置与 `ERP_LEAVE_MANAGER`/`ERP_LEAVE_HR` 角色 | 全部已在源码核实 | 分域系统补齐高价值机制与真实前后端边界 |

---

### 域 F：前端架构、云控制台工作台 IA、12 篇使用教程与截图资产

| 编号 | 级别 | 受影响文档 / 资产 | 当前问题 | 真实代码 / 磁盘事实 | 整改动作 |
|---|---|---|---|---|---|
| **F-01** | **P0** | [frontend-patterns.md](../../docs/frontend-patterns.md#L46-L256) | 称 3 Store、3 Composable；写反 `permissionStore` 无代次守卫；写错工作台 5 域编码名称与 68%/32% 同页布局；写财务仅 1+11 页 | 实为 **5 Store**（增 `workspace.ts`/`workspaceSignals.ts`）、**7 Composable**；已实现 `sessionEpoch` 并发回填守卫；5 域为 `finance-tax/supply-sales/mfg-project/hr-org/platform-gov`；财务实为 **1+16 = 17 页** | 全面刷新 `frontend-patterns.md` 并同步四语 |
| **F-02** | **P0** | 12 篇 `docs/wiki/usage-*.md` 菜单显示名 | 菜单路径与 `0044/0045/0046/0051` 后的 `zh-CN.ts` 系统性不符（如写 `物料管理`/`审批路由`/`询价管理`/`收货管理`/`法人组织`/`制造概览`/`项目概览`/`人事概览`/`应付三单匹配`） | 实际显示：`物料目录`/`请购审批规则`/`询价比价`/`收货确认`/`法人实体`/`制造执行`/`项目与工时`/`员工与考勤`/`应付发票匹配`/`应收往来`/`项目费控与付款` | 建立菜单词条核对表，批量统一 12 篇四语教程菜单名 |
| **F-03** | **P0** | [screenshot-coverage.yaml](../../omni-frontend/e2e-docs/screenshot-coverage.yaml) + Partner MDM 5 新页 | **7 大 ERP 域全部缺席 `screenshot-coverage.yaml`**（删图不报错）；Partner MDM 5 个新页面 + 客商 360 抽屉 + 建档向导 **0 图**；旧 5 篇截图停在 10 月缺 12 月新 UI | 磁盘 1,597 图（ERP 7 域仅 43 唯一中文图、平均 6.3 张/篇且缺失败/权限态）；Partner 新页无采图脚本 | 将 7 大 ERP 域纳入 `screenshot-coverage.yaml`；补写 Partner MDM 采图脚本并更新旧 5 篇变更界面图 |
| **F-04** | **P0** | [usage-asset.md](../../docs/wiki/usage-asset.md#L153-L179)、[capture-polish-workspace-asset.mjs](../../scripts/fixtures/capture-polish-workspace-asset.mjs)、[capture-workspace-mdm-tutorial.mjs](../../scripts/fixtures/capture-workspace-mdm-tutorial.mjs) | `platform-approvals.png`、`asset-transfer-approval.png`、`asset-disposal-approval.png` **3 图字节完全相同**；`crm-employee-403.png` 与 `platform-access-denied.png` **2 图同字节**；采图脚本含坏选择器 `.console-header__apps-btn`/`.ws-nav__item` | 脚本对同一审批面板连续截 3 次另存不同文件名；坏选择器导致静默跳过点击留下脏证据 | 修复脚本选择器并加显式可见断言；构造独立调拨/处置真实待办重新采图 |
| **F-05** | **P1** | [workspace-navigation-and-perf.md](../../docs/wiki/workspace-navigation-and-perf.md#L9)、[workspace-signal-governance-telemetry.md](../../docs/wiki/workspace-signal-governance-telemetry.md#L96-L102)、[usage-platform.md](../../docs/wiki/usage-platform.md#L36-L38)、[workspace-ia.md](../../docs/design/workspace-ia.md#L31) | ① 宣称 `ApplicationDrawer` 按 5 域分组；② 宣称遥测覆盖 4 种入口面；③ 宣称首页“默认浅色”；④ 痛点长度上限写 120 字符（实际 160） | ① `ApplicationDrawer.vue` 未引入 `workspace-domains.ts`（按应用平铺）；② `app_drawer` 与 `recent_entry` 零埋点；③ `stores/app.ts` 默认 `'dark'`（仅采图脚本强设 `'light'`） | **逐项决策代码与文档对齐**（详见第六章决策点 4） |
| **F-06** | **P1** | [screenshot-manifest.yaml](../../omni-frontend/e2e-docs/screenshot-manifest.yaml) | 184 条记录 `image_sha256` 与 `sha256` 互不相等；320 条缺时间戳；47 路径重复登记；YAML 首键不统一 | 历次局部重拍未清理旧字段 | 编写一次性清洗脚本规范 manifest 结构并统一由门禁校验 |

---

### 域 G：Wiki IA、站内链接边界、未发布/未纳管文档与质量门禁

| 编号 | 级别 | 受影响文档 / 脚本 | 当前问题 | 真实事实 | 整改动作 |
|---|---|---|---|---|---|
| **G-01** | **P0** | [prepare-site.mjs](../../docs/scripts/prepare-site.mjs#L178-L208) + 95 处已发布文档链接 | **95 处（四语 380 处）**已发布 Wiki 链接指向未发布/未纳管 `.md`（旧 `guides/` 32 处、旧 `wiki/` 14 处、`docs/plans/` 12 处、3 份核心设计文档 9 处、元数据/ADR 24 处等），被静默重写为 GitHub `blob/main` 外链 | 本地/内网/iframe 读者点击会被踢出 Wiki 站点或跳至已过时/内部计划文档 | 改写旧 `guides/`/`wiki/`/`plans/` 链接至现行已发布页；纳管并发布 3 份核心设计基线 |
| **G-02** | **P0** | [README.md](../../README.md#L62)、[compose.tools.yaml](../../compose.tools.yaml#L53)、[docs-quality.mjs](../../tools/omni-cli/scripts/docs-quality.mjs) | 仓库无 `.github/workflows/quality.yml`（`README.md` 误宣称存在）；`compose.tools.yaml` `documentation` 不跑 `docs-quality.mjs`；门禁存在 6 类盲区（不查代码事实、不查 ERP 覆盖、未接入 `screenshot-evidence-audit.mjs` 同字节检查、不查双 SHA 冲突、不查站内发布边界、跳过 10 份未纳管文件） | 造成“门禁全绿但文档大面积过期”的假安全感 | 补建 `.github/workflows/quality.yml`；在 `compose.tools.yaml` 串联 `docs-quality.mjs`；升级门禁脚本堵住 6 类盲区 |
| **G-03** | **P1** | [prepare-site.mjs](../../docs/scripts/prepare-site.mjs#L11-L37)、[usage-platform.md](../../docs/wiki/usage-platform.md#L36-L38)、[index.md](../../docs/wiki/index.md#L12)、[docs-manifest.yaml](../../docs/docs-manifest.yaml) | ① `WIKI-09` 空置致侧栏实际 **16 组**（`usage-platform.md` 与 `capture-polish-home.mjs` 仍写/断言 17 组）；② `index*.md` 角色路径漏 `usage-project` 与 `usage-hr`；③ `usage-platform/crm/srm` 缺 `article_kind: usage` 绕过 `usage-articles.test.mjs` | `WIKI-09` 内容已合并进 `WIKI-02` | 正式退役 `WIKI-09`；补齐四语 `index*.md` 路径与 3 篇 `article_kind: usage`；在 `usage-articles.test.mjs` 强断言 `WIKI-03` 必含 `article_kind: usage` |
| **G-04** | **P1** | 28 份未发布文档 + 10 份未纳管文档 + `docs/adr/0004-*` + `*-i18n-status.yaml` | 12 篇旧 `guides/*` 与 7 篇旧 `wiki/*`（含被 `source-excerpts.test.mjs` 硬编码保活的 2 篇）已停发却仍占翻译维护负担；`partner-mdm-architecture`/`mdm-governance`/`workspace-ia` 游离门禁外；ADR `0004` 编号冲突；5 份 `*-i18n-status.yaml` 滞后；`docs/master*.md` 4 文件含 UTF-8 BOM；`docs/.vitepress/dist/` 自 12-11 未重建 | 造成文档资产割裂与冗余 | 纳管 3 份核心设计文档 + 5 份 ADR；正式归档/退役已替代的旧指南与旧 wiki；清除 BOM；清理冗余 `*-i18n-status.yaml`；修复 `preset-docs.mjs` Windows CRLF 哈希漏洞与 `browser-check.mjs` 外链检查 |

---

## 三、审计附带发现的 10 处代码 / 配置真实缺陷（需先修或与 Wiki 同步裁决）

> [!WARNING]
> 以下问题属于**源码或配置文件自身缺陷**，不应在 Wiki 中“为 Bug 粉饰”，建议在 **Phase 0** 优先修复或由项目负责人裁决处理口径：

1. **前端路由准入漏洞（P0）**：[access.ts](../../omni-frontend/src/utils/access.ts#L17-L43) `hasManagementAccess()` 漏掉 `procurement:`、`master:`、`sales:`、`manufacturing:`、`project:`、`hr:` 及非概览的 `inventory:*`/`finance:*` 前缀，纯 ERP 专岗账号会被踢出 `/admin/*`。
2. **AR 收款取消潜在 400 故障（P0）**：[ArDtos.java](../../omni-backend/omni-finance/src/main/java/com/omni/finance/dto/ArDtos.java) `CancelReceiptCmd.reason` 为 `@NotBlank`，但 [ar/index.vue](../../omni-frontend/src/views/finance/ar/index.vue#L35) 调用 `cancelArReceipt` 未传 `reason`（且视图类型字段落后于后端）。
3. **客商变更撤回可能触发 DB CHECK 异常（P0）**：`PartnerGovernanceServiceImpl.cancel()` 写入 `change_source = "CANCEL_CMD"`，但 [0007-md-partner-governance.yaml](../../database/changelog/master/0007-md-partner-governance.yaml#L100) 的 `chk_md_change_source` 仅允许 `('DIRECT','WORKFLOW_APPROVAL','BLACKLIST_CMD','SYNC')`。
4. **Compose Profile 与 Preset 语义分裂（P0）**：[compose.apps.yaml](../../compose.apps.yaml#L597-L601) 中 `omni-master` 挂了 `core` profile 且依赖 `rocketmq-broker`；7 个 ERP 服务挂了 `full` profile；[compose.yaml](../../compose.yaml#L8-L13) 与 `start.sh/bat` 未同步。
5. **CLI 黄金脚本 & Lite 模式遗漏 ERP 服务（P1）**：`preset-golden.mjs` 等 4 脚本硬编码 5 预设拒绝 `erp-full`；[development.ts](../../tools/omni-cli/src/development.ts#L16-L20) 的 `LITE_UNSAFE_CONSUMER_SERVICES` 漏 5 个含 MQ 消费者的 ERP 服务、`OBSERVABILITY_SERVICES` 漏 `grafana-image-renderer`；`compose.apps.yaml` 7 个 ERP 服务硬编码 `SPRING_PROFILES_ACTIVE: default` 无法切 lite。
6. **`modules.yaml` 库存元数据缺失（P1）**：[modules.yaml](../../scaffold/catalog/modules.yaml#L504-L549) 漏 `inventory` 端口 `9909`、`xxl.handlers: [mqRelayHandler, warehouseReceiptRetryHandler]` 及 `optionalModules`。
7. **社交登录审计原因枚举不匹配（P1）**：`SocialLoginServiceImpl.java:175` 写 `"account_disabled"`，而 `LoginRecordServiceImpl.java:45` 白名单为 `"user_disabled"`，导致按停用原因筛选失败。
8. **前端概览快捷入口与控件缺口（P1）**：[master/overview/index.vue](../../omni-frontend/src/views/master/overview/index.vue) 漏 3 个 Partner 新菜单；[finance/overview/index.vue](../../omni-frontend/src/views/finance/overview/index.vue) 漏 5 个新菜单；[project/profit/index.vue](../../omni-frontend/src/views/project/profit/index.vue#L14) 硬编码期间 `'2026-11'`、无期间选择器；[project/list/index.vue](../../omni-frontend/src/views/project/list/index.vue#L100) 「添加任务」按钮缺 `v-permission="'project:task:create'"`；[hr/leave/index.vue](../../omni-frontend/src/views/hr/leave/index.vue#L52) 硬编码查询年份 `2026`。
9. **工作台实现与设计偏差（P1）**：`ApplicationDrawer.vue` 未接入 `workspace-domains.ts` 做 5 域分组；`app_drawer`/`recent_entry` 缺 `emitWorkspaceClick` 埋点；`stores/app.ts` 默认主题仍为 `'dark'` 与浅色云控制台基调冲突；`FinanceDataPermissionHandler` 未拦截 `fin_partner_settlement_rule`/`fin_partner_fx_rate`。
10. **脚本编码与选择器缺陷（P1）**：`preset-docs.mjs:48` Windows 下未做 LF 归一化；`capture-workspace-mdm-tutorial.mjs` 存在 2 个错误 CSS 选择器；`capture-polish-home.mjs:29` 断言 `groups >= 17` 必然失败；`docs/master*.md` 4 文件含 UTF-8 BOM。

---

## 四、分阶段可执行 Wiki 整改方案（Phase 0 → Phase 4）

```mermaid
flowchart LR
    P0["Phase 0: 止血与真相统一 (1-2d)"] --> P1["Phase 1: 平台工程事实与底座重建 (3-4d)"]
    P1 --> P2["Phase 2: BP-MDM与ERP领域/专题对齐 (4-5d)"]
    P2 --> P3["Phase 3: 12篇教程与四语截图升级 (4-6d)"]
    P3 --> P4["Phase 4: IA链接治理、四语签核与长效门禁 (2-3d)"]
```

> **核心执行原则**
> 1. **先代码/配置对齐，后中文事实源，最后四语同步与站点重建**——避免返工和反复刷 `docs-manifest.yaml`。
> 2. **中文为唯一内容基准**：每完成一个 Phase 的中文事实源，统一用受控 `AI_REVIEW` 流程同步 `en-US`/`ja-JP`/`ko-KR`、生成 `docs/reference/reviews/*.json` 证据并刷新 `docs/docs-manifest.yaml` 与 `docs/i18n-review-queue.md`。
> 3. **禁止继续往历史设计快照堆叠新契约**：统一业务域事实归属模式（`docs/<domain>.md` 维护现行事实、`docs/design/<domain>-design.md` 保留设计决策与历史快照）。

---

### Phase 0：立即止血与单一真相源统一（预计 1–2 天）

**目标**：消除配置/代码/脚本中的真相分裂，解除历史 Wiki 冻结，打通本地与 CI 校验链路。

- **WP-0.1 解除冻结与编码清洗**
  - 移除 [partner-mdm-architecture.md](../../docs/design/partner-mdm-architecture.md#L5) 的临时 D7 “严禁修改 `docs/wiki/**`”条款，按 `database/changelog/master/0006~0008` 修正其第 2/3/5 章的 8 处初稿表名/列名/枚举偏差。
  - 剥离 `docs/master{,.en,.jp,.kr}.md` 的 UTF-8 BOM 头，修复 `docs/docs-manifest.yaml` 中 `service-master` 的 `previous_review` 历史链并刷新摘要。
- **WP-0.2 统一 Compose / Preset / `modules.yaml` / CLI 口径**
  - 修正 [modules.yaml](../../scaffold/catalog/modules.yaml) `inventory` 端口（补 `9909`）与 XXL-JOB（补 `warehouseReceiptRetryHandler`、`mqRelayHandler`），修正 [preset-docs.mjs](../../tools/omni-cli/scripts/preset-docs.mjs#L48) LF 归一化，重新生成四语 [preset-dependency-matrix.md](../../docs/preset-dependency-matrix.md)。
  - 按拍板决策统一 [compose.apps.yaml](../../compose.apps.yaml)、[compose.yaml](../../compose.yaml)、`start.sh/bat`、`scripts/fixtures/compose.teaching.yaml` 与 4 个 CLI 黄金脚本（`erp-full` 纳管 + `LITE_UNSAFE_CONSUMER_SERVICES` + `grafana-image-renderer`）。
- **WP-0.3 修复会直接阻塞后续截图/文档验证的高危代码缺陷**
  - 修复 `hasManagementAccess()`（补 ERP 6 域前缀）、AR `cancelArReceipt` 传 `reason` 与类型对齐、`PartnerGovernanceServiceImpl.cancel()` `change_source` 约束、Master/Finance 概览页快捷卡片缺失、`SocialLoginServiceImpl` reason 枚举对齐，以及按拍板决定是否修补 `ApplicationDrawer` 5 域分组、2 处遥测埋点与 `stores/app.ts` 默认浅色主题。

**阶段验收**：
- `npm run docs:preset:check` 绿灯；
- 后端 `omni-backend` 在 Docker 内 `./mvnw clean install` 绿灯，前端 `npm run build && npm run lint && npm run test:unit` 绿灯。

---

### Phase 1：平台级核心工程事实与底座 Wiki 重建（预计 3–4 天）

**目标**：将停留在“8 服务 / 9 库”时代的平台事实与底座原理全部升级至当前“15 微服务 / 26 子模块 / 16 数据库 / 11 Outbox”现行基线。

- **WP-1.1 刷新平台 P0 工程事实与总入口（7 份）**
  - [architecture.md](../../docs/architecture.md)：更新为 15 微服务、26/27 Maven 项目、`8100–8114` / `19900–19914`、16 数据库目标、11 Outbox 业务库、11 `common-service` 接入服务、11 套租户表前缀与新依赖图。
  - [api-contract.md](../../docs/api-contract.md)：补全 Gateway 26 条路由（含 9 条 `no://op` 屏蔽路由）与 `AuthFilter` 7 条精确白名单（补 `/api/auth/session-check`）。
  - [backend-patterns.md](../../docs/backend-patterns.md) & [frontend-patterns.md](../../docs/frontend-patterns.md)：刷新服务/端口列表、5 Store、7 Composable、`sessionEpoch` 并发守卫、工作台 5 域真实编码、财务 17 页与动态路由 `meta`。
  - [docker-deployment.md](../../docs/docker-deployment.md)、[AGENTS.md](../../AGENTS.md)、[README.md](../../README.md)、[source-map.md](../../docs/reference/source-map.md)：补全 15 服务端口/管理端口表、种子清单 `1.0.22-partner-mdm-hardening`（67/12/74）、7 大 ERP 后端源码入口与 `omni-db-migrator`/`omni-common-operlog`、修正 `.env.example` 与 `README.md` CI 路径描述。
- **WP-1.2 刷新预设与脚手架专题（10 份）**
  - 对齐 [presets-overview.md](../../docs/wiki/presets-overview.md)、[preset-core.md](../../docs/wiki/preset-core.md)、[preset-workflow.md](../../docs/wiki/preset-workflow.md)、[preset-crm.md](../../docs/wiki/preset-crm.md)、[preset-supply-chain.md](../../docs/wiki/preset-supply-chain.md)、[preset-full.md](../../docs/wiki/preset-full.md)、[preset-erp-full.md](../../docs/wiki/preset-erp-full.md)、[preset-quick-selection.md](../../docs/preset-quick-selection.md)、[custom-preset-tutorial.md](../../docs/custom-preset-tutorial.md)、[scaffold-development.md](../../docs/guides/scaffold-development.md)、[harness-secondary-development.md](../../docs/wiki/harness-secondary-development.md) 的六预设口径、端口/镜像清单、原位 `stop` 命令与 `cd` 步骤。
- **WP-1.3 刷新 10 个 Common 公共支撑库与横切底座专题（18 份）**
  - Common 库：重点更新 [common-core.md](../../docs/wiki/common-core.md)（删 Gateway 误连、更新 31 类与 3 新契约族）、[common-mqlog.md](../../docs/wiki/common-mqlog.md)（17 类 + `StockPosting*` + `MqRelayJobRegistrar`）、[common-service.md](../../docs/wiki/common-service.md)（35 类 / 11 服务 + 期初/税务/项目委托）、[common-operlog.md](../../docs/wiki/common-operlog.md)（9 服务 55 文件）、[common-job.md](../../docs/wiki/common-job.md)（5 系统任务）、[common-workflow.md](../../docs/wiki/common-workflow.md)（6 接入服务 + `UserGroupLookup` 纠偏）、[common-redis-reactive.md](../../docs/wiki/common-redis-reactive.md)、[common.md](../../docs/wiki/common.md)。
  - 认证/多租户/工作流/调度/MQ/可观测/日志：
    - `tenancy-*`（6 篇）：纠正 `sys_permission` 租户归属，补全 14 服务多租户/DataScope 矩阵、网关 `TenantHeaderValidationFilter` 与《新租户开通编排与 7 ERP `tenantProvisioning: none` 边界》；
    - [workflow.md](../../docs/workflow.md) & `workflow-*`（7 篇）：更新 10 必需模型、删“直连 JDBC”谬误、增 6.4 客商/信控模型与 `omni-workflow → omni-master` 依赖、补受控流程 400/409/403 守卫与 `intentHash` 幂等；
    - [core-flows.md](../../docs/core-flows.md) & `authentication-*`（7 篇）：补 D01 登录策略、D02 登录记录只读投影、JWK Redis 加密、`OAuth2TokenEventListener`、`omni-auth` 4 组内部接口清单与 Flow 1/9 修正；
    - [scheduling.md](../../docs/scheduling.md) & `distributed-jobs-*`、[mq-reliability.md](../../docs/mq-reliability.md)、[observability.md](../../docs/observability.md) & `observability-*`、`logging-*`：同步 5 系统任务、11 Outbox 服务与新主题、15 抓取目标（`19900–19914`）、20+5 看板面板与 4 个新增业务指标。

---

### Phase 2：11 大业务域工程事实与 ERP / MDM / 工作台架构专题全面对齐（预计 4–5 天）

**目标**：消除所有业务域工程事实与架构专题的事实谬误和 BP-MDM-2026 / ERP 深度能力缺口。

- **WP-2.1 CRM / SRM / 采购 / 资产 4 域工程事实重构**
  - [crm.md](../../docs/crm.md)：合并错位 `5.5` 节，补 Master 删除前引用校验、字段级权限（`rename/tax-change`）、正交黑名单、信用代码唯一守卫、内部商机接口与 11 类单向 Outbox 事件。
  - [srm.md](../../docs/srm.md)：合并重号 `## 6.`，补正交黑名单（`SUSPENDED ↔ BLACKLISTED`）、供应商履约端点（78 外部端点）、13 类事件（含 `updated.v1` 与门户边界）及准入自动风险评估。
  - **新建 `docs/procurement.md`**（同步四语与 manifest）：完整记录 63 外部 + 9 内部端点、直采、关单、退货与换货补单、合同、期初导入、税务快照、独立质检 SoD、财务预算占用、Master 法人绑定复核、行级项目归属与 15 发布 / 7 消费 MQ 契约；[procurement-design.md](../../docs/design/procurement-design.md) 收敛为设计决策与历史快照。
  - **新建 `docs/asset.md`**（同步四语与 manifest）：完整记录 6 张 `ast_*` 表、37 外部 + 2 内部端点、资产盘点与财务核销凭证联动、实物资产期初导入（`asset:asset:opening` + `/opening-cards/{id}`）；[asset-design.md](../../docs/design/asset-design.md) 收敛为设计快照。
- **WP-2.2 主数据 / 财务 / 销售 / 库存 / 制造 / 项目 / 人力 7 大 ERP 工程事实纠偏**
  - [master.md](../../docs/master.md)、[finance.md](../../docs/finance.md)、[sales.md](../../docs/sales.md)：补全 Master 内部路径；统一 Finance 17 页与 DataScope 覆盖表；修正 Sales 409 触发节点、零 Outbox 与同期初/含税契约。
  - [inventory.md](../../docs/inventory.md)、[manufacturing.md](../../docs/manufacturing.md)、[project.md](../../docs/project.md)、[hr.md](../../docs/hr.md)：彻底修正表名（`inv_stock_*`、`manufacturing_*`）、删除虚构的 `sys_mq_message`/`@OperLog`/`inventory-domain-event`；补齐库存期初/尾差保护/盘点两步/质检重试、制造独立质检/WIP 双口径/BOM 后端边界、项目 `ProjectDataPermissionHandler` + HMAC 委托/双口径盈利、HR 薪酬三阶段/`DEPT_LEADER` 直属下属边界/`HrAnyDataScope`/请假草稿发布前置。
- **WP-2.3 11 篇业务架构专题全面升级（`WIKI-14` / `WIKI-15` / `WIKI-16`）**
  - `WIKI-14`（4 篇）：修正 [erp-architecture-panorama.md](../../docs/wiki/erp-architecture-panorama.md) 时序图并加入 BP-MDM-2026 四重防线；修正 [erp-inventory-valuation.md](../../docs/wiki/erp-inventory-valuation.md) 表名与三桶+预留语义并补归零尾差与历史估值重算；扩充 [erp-auto-posting-closing.md](../../docs/wiki/erp-auto-posting-closing.md)（7 类禁直冲凭证、四维期初切账 HTTP 423、税务/盘点两阶段/银企）；修正 [erp-mfg-project-hr-integration.md](../../docs/wiki/erp-mfg-project-hr-integration.md) 工单 `voucherId` 范围、工时管理成本口径、项目 HMAC 委托与薪酬三阶段。
  - `WIKI-15`（4 篇）：全面升级 `mdm-why-hub-and-spoke`、`mdm-authority-boundaries`、`mdm-event-sync-inbox`、`mdm-fallback-and-guardrails`，覆盖 SAP BP 三层视图数据隔离、4 个独立消费组、`master-domain-event` 出站广播、账期/信控归属裁决与 Fail-Closed vs Fail-Open 分级矩阵。
  - `WIKI-16`（3 篇）：对齐 `workspace-ia-evolution`、`workspace-navigation-and-perf`、`workspace-signal-governance-telemetry` 与 [workspace-ia.md](../../docs/design/workspace-ia.md) 中的 `ApplicationDrawer`、4 面遥测与 160 字符上限。

---

### Phase 3：12 篇图文使用教程升级与四语截图体系重建（预计 4–6 天）

**目标**：让 12 篇 `usage-*.md` 全部与现行 UI 菜单、交互和业务功能 100% 一致，补齐截图覆盖盲区并彻底根除假多态复用。

- **WP-3.1 12 篇使用教程文案与功能重写**
  - 统一核对 `omni-frontend/src/locales/{zh-CN,en-US,ja-JP,ko-KR}.ts` 菜单译文，修正全部 12 篇中的旧菜单名。
  - 重点增补/重写：
    - [usage-master.md](../../docs/wiki/usage-master.md)：补齐 8 页面结构、建档向导与预判重、统一客商 360 抽屉、审核台、治理策略、关联群组与内部客商联动；
    - [usage-finance.md](../../docs/wiki/usage-finance.md)：补齐 17 页面结构、财务客商与账期汇率、客商信控与资金池、AR 双页签与收款取消、期初切账冻结、税务/银行/盘点操作；
    - [usage-sales.md](../../docs/wiki/usage-sales.md)：修正 409 触发点与出库应收边界，补齐四重下单防线、含税/项目报价、预留/释放与期初导入；
    - [usage-procurement.md](../../docs/wiki/usage-procurement.md) & [usage-asset.md](../../docs/wiki/usage-asset.md)：消除正文内部矛盾，补齐直采、关单、退货（概览页入口）、换货补发、独立质检职责分离、过账回执、资产盘点全流程与实物期初建账；
    - [usage-crm.md](../../docs/wiki/usage-crm.md) & [usage-srm.md](../../docs/wiki/usage-srm.md)：补齐「查看统一客商 360」入口、正交黑名单恢复原态规则、CRM 信用代码唯一拦截与更名/改税号权限提示；
    - [usage-inventory.md](../../docs/wiki/usage-inventory.md)、[usage-manufacturing.md](../../docs/wiki/usage-manufacturing.md)、[usage-project.md](../../docs/wiki/usage-project.md)、[usage-hr.md](../../docs/wiki/usage-hr.md)：按真实 UI 交互修正库位边界、概览内容、报工分钟单位、工单 `voucherId`、MRP 兜底、项目上下布局与工具栏费率、工时管理成本口径、HR 薪酬三阶段与员工建档范围；
    - [usage-platform.md](../../docs/wiki/usage-platform.md)：修正 16 侧栏组、财务 17 菜单、默认主题说明、工作台前端聚合归属，并在 5.2 节显著提示「消息记录」仅聚合 `omni-base + omni-crm`。
- **WP-3.2 真实 Docker 容器补拍与重拍四语截图**
  - 修复 `capture-workspace-mdm-tutorial.mjs` 坏选择器与 `capture-polish-home.mjs` 侧栏断言（`>= 16`）。
  - **新增 Partner MDM 四语采图脚本**：补拍 `master:partner-review/policy/group`、`finance:partner-finance/credit-pool`、`PartnerCreateWizard`、`PartnerOverviewDrawer`（5 Tab + 法人绑定 + Diff）、新版 `finance/ar` 双页签、新版 CRM/SRM 列表（「客商 360」按钮 + 黑名单双标签）。
  - **重拍违规同字节与过时图**：为 `asset-transfer-approval.png`、`asset-disposal-approval.png` 分别构造真实独立调拨/处置待办任务重新采图；补拍采购直采/关单/退货、资产盘点、销售 409 恢复与 ERP 关键失败/隔离态截图。
- **WP-3.3 截图清单与覆盖门禁正规化**
  - 在 [screenshot-coverage.yaml](../../omni-frontend/e2e-docs/screenshot-coverage.yaml) 补全 7 个 ERP 教程模块（`master-tutorial` ~ `hr-tutorial`），强制四语与必填 flow 覆盖。
  - 编写清洗脚本修复 [screenshot-manifest.yaml](../../omni-frontend/e2e-docs/screenshot-manifest.yaml) 的 184 条双 SHA 冲突、320 条缺时间戳与 47 处重复登记。

---

### Phase 4：Wiki IA 治理、站内链接收口、四语签核与长效防漂移门禁（预计 2–3 天）

**目标**：彻底根除“文档改了就漂、门禁绿灯却过时”的结构性顽疾。

- **WP-4.1 Wiki IA 清理与发布边界收敛**
  - 正式退役空置的 `WIKI-09`（从 `WIKI_SECTIONS`、`WIKI_DISPLAY_ORDER` 与四语 `.vitepress/locales/*.json` 移出）。
  - 在四语 [index.md](../../docs/wiki/index.md#L12) 补齐 `usage-project` 与 `usage-hr` 入口；在 `docs-manifest.yaml` 为 `usage-platform/crm/srm` 补齐 `article_kind: usage` 并统一 `WIKI-03` 的 `type`。
  - **纳管 3 份核心设计基线 + 5 份 ADR**：将 `partner-mdm-architecture.md`、`mdm-governance.md`、`workspace-ia.md` 纳入 `docs-manifest.yaml` 并标记 `wiki_published: true`（可选 `language_scope: zh-CN` + `reason` 或四语发布）；解决 `docs/adr/0004-*` 编号冲突；清理或归档冗余的 5 份 `*-i18n-status.yaml`。
  - **消除全部 95 处（四语 380 处）外链化泄漏链接**：将已发布页面中指向旧 `guides/*`、旧 `wiki/feature-tour|outbox-development|workflow-development|source-debugging|interface-reference` 与 `docs/plans/*` 的链接全部改指现行已发布站内页面（`docs/plans/erp/contracts.md` 中的长期有效契约抽入正式 `docs/*.md`）。
  - **处置 28 份未发布历史文档**：对已被 `WIKI-03~13` 替代的 12 篇 `docs/guides/*.md` 与 7 篇旧 `docs/wiki/*.md` 统一迁入 `docs/archive/` 或正式删除，并解除 `source-excerpts.test.mjs` 对停发旧文的硬编码绑定。
- **WP-4.2 长效防漂移质量门禁升级（核心工程治理交付物）**
  - **新增 `.github/workflows/quality.yml`**，并在 [compose.tools.yaml](../../compose.tools.yaml) 的 `documentation` 服务串联执行：
    1. `node tools/omni-cli/scripts/docs-quality.mjs --scope=all`
    2. `npm --prefix docs test && npm --prefix docs run build`
    3. `npm --prefix tools/omni-cli run docs:preset:check`
  - **升级 [docs-quality.mjs](../../tools/omni-cli/scripts/docs-quality.mjs)** 堵住全部 6 类盲区：
    1. **发布边界守卫**：禁止已发布页面包含指向未发布 `.md` 或 `docs/plans/` 的相对链接（仅豁免根仓库白名单如 `AGENTS.md`）；
    2. **孤立文档守卫**：扫描 `docs/`（排除 `plans/`/`evidence/`/`archive/`），发现未登记于 `docs-manifest.yaml` 的文件即报错；
    3. **BOM 与编码守卫**：拒绝任何含 UTF-8 BOM 的 Markdown 文档；
    4. **截图强门禁**：整合 `screenshot-evidence-audit.mjs` 的同字节跨状态复用检测；校验全部 `usage-*.md` 对应模块已登记在 `screenshot-coverage.yaml`；拒绝 `sha256` 与 `image_sha256` 冲突及缺时间戳记录；
    5. **架构事实自动断言测试（新增 `docs/scripts/architecture-facts.test.mjs`）**：自动交叉比对 `pom.xml` 模块数、`compose.apps.yaml` 端口与服务名、`MigrationTargetCatalog.java` 数据库数、`omni-gateway/application.yml` 路由数、`workspace-domains.ts` 域编码、`omni-frontend/src/stores` 列表与 `docs/architecture.md` / `docs/api-contract.md` / `docs/frontend-patterns.md` / `AGENTS.md`，做到**代码增删服务/路由/库/Store 后文档未同步即红灯**；
    6. 增强 [usage-articles.test.mjs](../../docs/scripts/usage-articles.test.mjs)（强制所有 `WIKI-03` 声明 `article_kind: usage`）与 [browser-check.mjs](../../docs/scripts/browser-check.mjs)（断言渲染后零站内 `.md` 退化 GitHub 外链）。
- **WP-4.3 四语同步签核与站点产物重建**
  - 对 Phase 1–3 所有改动的中文事实源批量同步 `en-US` / `ja-JP` / `ko-KR` 译文，生成对应 `docs/reference/reviews/*.json` 审校证据，刷新 `docs/docs-manifest.yaml` 与 `docs/i18n-review-queue.md`。
  - 在容器内重建 `docs/.vitepress/dist/` 并执行 `docs/scripts/browser-check.mjs` 四语全页巡检。

---

## 五、需要您拍板的 6 项关键决策

在启动实施前，请确认以下 6 项架构与治理决策，以避免中途返工：

| # | 决策主题 | 选项 A（推荐） | 选项 B |
|---|---|---|---|
| **D1** | **Compose Profile 与 Preset 语义统一** | 在 `compose.apps.yaml` 新增 `erp-full` profile，将 6 个新 ERP 服务移出 `full`，将 `omni-master` 移出 `core`，同步 `compose.yaml` 与 `start.sh/bat`，使 `--profile` 与 `scaffold/presets/*.yaml` 1:1 对齐 | 保持 `compose.apps.yaml` 现状，在文档明确声明：`--profile full` 等价于全栈 `erp-full`（23 容器），按精确预设启动一律走 `omni dev up --preset <id>` |
| **D2** | **采购与资产顶层工程事实文档** | 按 CRM/SRM/ERP 统一范式新建 `docs/procurement.md` 与 `docs/asset.md` 承载现行契约，将 `procurement-design.md`/`asset-design.md` 收敛为设计历史 | 维持现状，继续直接大幅重写 `docs/design/procurement-design.md` 与 `docs/design/asset-design.md` |
| **D3** | **28 份未发布历史文档处置（12 旧 `guides/*` + 7 旧 `wiki/*`）** | 正式迁移归档或删除（已 100% 被新版 `WIKI-03~13` 取代），大幅降低四语翻译维护成本并彻底消除站内跳转污染 | 保留文件不动，仅清理所有已发布 Wiki 指向它们的链接，并在旧文顶部加弃用横幅 |
| **D4** | **代码与设计冲突的 5 处对齐方向** | **以设计为目标修代码**：① `ApplicationDrawer` 接入 5 域分组；② 补齐 `app_drawer`/`recent_entry` 遥测埋点；③ `stores/app.ts` 默认主题改为 `'light'`；④ `FinanceDataPermissionHandler` 补拦账期/客商汇率 2 表；⑤ 修复 AR 取消收款 / `CANCEL_CMD` / `hasManagementAccess` | 仅修 3 个明确 Bug（`hasManagementAccess`、AR 取消收款、`CANCEL_CMD`），其余 4 项（抽屉分组、遥测、默认深色主题、2 表不拦）改为按代码现状回写 Wiki |
| **D5** | **7 大 ERP 域截图覆盖深度标准** | 先保证“全页面覆盖 + 关键交互/失败态核心图”（补齐 Partner MDM 5 新页、360 抽屉、销售 409、MRP 告警、过账回执等约 25–30 场景 × 4 语），同步纳入 `screenshot-coverage.yaml` | 严格对标旧 5 域 7 状态全套（`entry/list/detail/create/action/success/failure`，预计 70+ 场景 × 4 语），拉长 Phase 3 周期 |
| **D6** | **3 份核心设计基线的语言范围** | `partner-mdm-architecture.md`、`mdm-governance.md`、`workspace-ia.md` 纳入 `docs-manifest.yaml` 并发布，采用 `language_scope: zh-CN`（仅维护中文架构规范，外语页自动显示中文源入口，维护成本低） | 全部补齐四语翻译并执行完整 `AI_REVIEW` 签核 |
