# 详细工作包与 Step 任务书（WP-P01 ~ WP-P09，共 38 Steps）

> 本文已全量吸收 `LMP_RATE_FUNCTION (origin/test @ 0684470)` 与 `LMP_RATE_FRONT (origin/dev @ dc5686c)` 的最新生产级规则与前端交互设计。每个 Step 严格闭环：**需求映射 → 改造范围 → 实现要点 → Step 单元测试 → 验收证据（`EV-Pxx-Syy`）→ 更新 `handoff.md` 交接**；每个 WP 末尾必过 **WP 集成测试** 与 **退出门审查**。

---

## WP-P01：地基修复、现有契约对齐与写操作闭环（4 Steps）

- **目标**：彻底修平 `omni-frontend` 现有 4 个运价页与 `omni-pricing` 后端的 5 处字段/结构契约偏差，补齐统一分页、CRUD 弹窗、`v-permission` 守卫以及 Axios **Blob-JSON 错误拦截**与无竞态下载工具，奠定干净可靠的工程基线。
- **前置条件**：当前主线编译通过，`omni-stack` 本地 Docker 环境健康。
- **退出门**：现有 4 页 KPI/表格无 `undefined`、全量 CRUD 受 `v-permission` 保护、后端单测与前端 `build`/`lint` 全绿、Docker 实测 4 页读写正常且 `omni-booking` 零回归。

| Step | 名称与改动范围 | 核心实现要点 | Step 单测与验收证据 |
|---|---|---|---|
| `WP-P01-S01` | 后端列表分页与响应契约统一（`AgreementQuotaController`、`AwbStockController`、`FlightCostController`、`PricingOverviewController`） | 考核量、112 号段、航班成本列表统一升级为 `R<PageResult<T>>`；核对 `PricingOverviewVO` 与 `PrcFlightCost` 展示字段（含 `chargeSubtotalDisplay`） | 补齐 4 个 Controller/Service 单元测试；证据 `EV-P01-S01` |
| `WP-P01-S02` | 前端 API 类型、Blob-JSON 错误拦截与 4 页契约对齐（`src/utils/request.ts`、`src/api/pricing.ts`、`views/pricing/{overview,tariff,agreement-quota,awb-stock}/index.vue`） | 新增通用 Blob-JSON 错误拦截与 `{ blob, filename }` 响应头解析（杜绝 `sessionStorage` 竞态）；修平 Overview KPI、Tariff 规范行表、Policy/Product/AWB 字段、`PageResult.records` 分页与种子默认参数 | `vue-tsc` + `npm run lint` + API/下载工具单测；证据 `EV-P01-S02` |
| `WP-P01-S03` | 补齐现有 4 页 CRUD 表单弹窗、3 段运单号粘贴清洗与 `v-permission` 守卫 | 为产品、销售政策、运价、协议考核量、112 号段、航班成本补全创建/编辑/启停/删除弹窗；新增 3 段运单号粘贴自动去分隔符与模 7 校验输入组件；全部写按钮加 `v-permission`（`display: none`），同步四语 i18n | `ui:i18n:check` + 前端构建/Lint；证据 `EV-P01-S03` |
| `WP-P01-S04` | **WP-P01 集成测试与 Docker 单版本验证** | 单版本重建替换 `omni-pricing` 与 `omni-frontend`，在 Docker MySQL 验证 4 页读写闭环及 `omni-booking` 回归零破坏 | `PricingEngineAndQuotaMysqlIT` + 实跑冒烟；证据 `EV-P01-S04` |

---

## WP-P02：运价主数据、三级缓存失效与计费参数底座（4 Steps）

- **目标**：建立分组主数据（含 `EXCLUDE` 排除语义、引用锁与跨节点三级缓存失效）、重量等级与密度比模板、ULD 基重与变更历史、航线最低重、代理最低运费、区域精度、30 天三跳汇率与流水号生成器。
- **前置条件**：`WP-P01` 退出门通过。
- **退出门**：迁移 `0003` 空库与升级库双通，全部基础参数 API + 前端页面可用，分组缓存失效/汇率三跳/区域精度单测 100% 通过。

| Step | 名称与改动范围 | 核心实现要点 | Step 单测与验收证据 |
|---|---|---|---|
| `WP-P02-S01` | Liquibase 迁移（`0003-pricing-master-data.yaml`）与权限/种子基线 | 建表：`prc_group`、`prc_group_member`（按 `group_id` 关联，不依赖跨类重复的 `group_code`）、`prc_weight_level`、`prc_weight_level_item`、`prc_weight_level_scale`、`prc_uld_base_weight`、`prc_uld_base_weight_log`、`prc_area_precision`、`prc_line_min_weight`、`prc_agent_min_charge`、`prc_fx_rate`、`prc_serial_config`；更新 `pricing.sql`、`cargo-permissions.sql` 与 `database/seed/manifest.yaml` | `omni-db-migrator` 校验 + `PricingTenantTablePolicyTest`；证据 `EV-P02-S01` |
| `WP-P02-S02` | 主数据 CRUD、引用锁、三级缓存失效与核心工具服务 | 实现分组 `INCLUDE`/`EXCLUDE` 匹配、协议引用禁止编辑锁与 `TransactionSynchronization.afterCommit()` 三级缓存失效（L1 Caffeine → L2 Redis → Redis Pub/Sub 广播）；实现 `CurrencyExchangeService`（30 天窗口直兑 → 逆兑 → CNY 桥接，6 位 `HALF_UP`）、`AreaPrecisionService`（按 `PRICE`/`CHARGE`/`EXTRA`/`HANDLE` 动态精度）、`PricingSerialService` | `CurrencyExchangeServiceTest`、`AreaPrecisionServiceTest`、`GroupCacheEvictServiceTest`；证据 `EV-P02-S02` |
| `WP-P02-S03` | 前端「运价基础配置」页面群（`views/pricing/master-data/`） | 分组维护（多态成员选择器 + 点击下钻弹窗）、重量等级与密度比（分界点唯一校验 + `M` 开关）、ULD 基重与历史抽屉、航线最低重/代理最低运费、区域精度与汇率管理（使用局部 `v-loading`，克隆编辑对象防直接污染表格行） | `npm run build` + `npm run lint` + `ui:i18n:check`；证据 `EV-P02-S03` |
| `WP-P02-S04` | **WP-P02 集成测试** | 真实 MySQL + Redis IT 验证分组引用保护、跨节点缓存失效、跨租户隔离、ULD 变更留痕、汇率三跳与并发流水号唯一性 | `PricingMasterDataMysqlIT`；证据 `EV-P02-S04` |

---

## WP-P03：运价模板、草稿→Flowable 审批→发布读模型与删除治理（5 Steps）

- **目标**：落地二级元数据运价模板、3 步协议向导、草稿直删 vs 已发布审批删除、`IS_ALL_IN` 独立解耦、基于 `omni-workflow` 回调的 3 表发布读模型与精确版本 Diff。
- **前置条件**：`WP-P02` 退出门通过。
- **退出门**：可从模板经 3 步向导新建多计价方式协议 → 校验重叠/过期流程/基准价 → 查看精度安全的绿红 Diff → 提交 `omni-workflow` 审批并自动发布至 3 表读模型；草稿可直删，已发布协议走审批删除。

| Step | 名称与改动范围 | 核心实现要点 | Step 单测与验收证据 |
|---|---|---|---|
| `WP-P03-S01` | Liquibase 迁移（`0004-pricing-agreements-and-published.yaml`）与审批模型种子 | 建表：`prc_rate_template_l1`、`prc_rate_template_l2`（含 `pricing_meth`、`package_type`、`pm_flag`、`optimal_flag`、`booking_flag`）、`prc_agreement`、`prc_agreement_item`（含独立 `is_all_in` 字段）、`prc_agreement_item_price`、`prc_agreement_date_range`、`prc_agreement_base_price`（强制绑定 `sales_policy_code_list`）、`prc_agreement_delete`、`prc_rate_published_group`、`prc_rate_published`、`prc_rate_published_price`；在 `workflow` 注册 `cargo-pricing-agreement-approval` 与 `cargo-pricing-agreement-delete` 流程模型 | 迁移校验 + 租户表策略单测；证据 `EV-P03-S01` |
| `WP-P03-S02` | 模板、协议草稿/复制、提交前校验与精度安全 Diff 后端 | 实现 L1/L2 模板发布；协议草稿 CRUD + 365 天有效期校验 + 重叠协议检测（归一化 `"过期_"` 前缀并给出自动截断建议）+ 基准价联动重算折扣价 + 代理人航线方向校验（可开关控制有效期检查）；实现 `AgreementDiffService`（按 `prc_area_precision` 计算 `BigDecimal` 差值字符串，支持 `MDBL` 等全计价方式，彻底修复 `×100` 缺陷） | `RateTemplateServiceImplTest`、`AgreementOverlapAndDiffTest`；证据 `EV-P03-S02` |
| `WP-P03-S03` | 审批发布器、草稿直删 vs 已发布审批删与 3 表读模型构建（零 Flowable 侵入） | 未提审草稿直接删除不走流程；已发布协议删除写入 `prc_agreement_delete` 走 `omni-workflow`；消费 `workflow-domain-event`（幂等落 `prc_event_inbox`，以 `publishTime != null` 判重防工作流先置 `END` 坑）：审批通过原子展开分组落盘 3 表发布读模型并失效缓存；PDF/导出价格列统一按 `weightBreak ASC (nullsFirst)` + `code ASC` 排序 | `AgreementPublishAndDeleteWorkflowTest`（覆盖幂等重放、草稿直删、已发布审批删与排序）；证据 `EV-P03-S03` |
| `WP-P03-S04` | 前端：模板管理 + 3 步向导 + 策略化计价矩阵编辑器 + 原生 Diff 抽屉 | 将计价编辑器按策略拆分为独立子组件（`WeightLevelGrid`、`DensityMatrixGrid`、`UldPivotTable`、`ZbljTierTable`、`MultiRouteMatrix`、`SpecialCargoRowTable`、`CharterBlockTable`），拒绝 3500 行巨无霸文件；3 步向导支持过期流程检查、重叠协议截断弹窗（用 `el-dialog` 替代 `dangerouslyUseHTMLString`）、`IS_ALL_IN` 联动动态加载杂费列表、原生绿红 Diff 抽屉（零 iframe 传 token）与分组成员下钻 | `npm run build` + `npm run lint` + 策略矩阵组件单测；证据 `EV-P03-S04` |
| `WP-P03-S05` | **WP-P03 集成测试** | Docker 实跑：建模板 → 3 步向导建 `WEIGHTLEVEL` + `MDBL` + `DBSY` 协议 → 走 `omni-workflow` 审批发布 → 验证 3 表读模型与缓存失效 → 验证草稿直删 vs 已发布审批删与绿红 Diff | `AgreementWorkflowPublishMysqlIT`；证据 `EV-P03-S05` |

---

## WP-P04：TACT（含期次过滤）、特货、杂费、账前账后调整、指导价与规则配置（5 Steps）

- **目标**：完整落地 TACT 公布运价（含国际 `PERIOD` 期次与外航排序）、特货倍率与最低运费、杂费/服务费与 TACT 排除规则、账前/账后/额外费用调整与阈值、销售指导价及 XXL-JOB 自动分位数生成，以及 4 类算价规则配置。
- **前置条件**：`WP-P02` 退出门通过。
- **退出门**：5 大费率家族 + 4 类规则均可通过界面维护并发布，`guideGenerateJobHandler` 在真实库滚动生成指导价并收口旧有效期。

| Step | 名称与改动范围 | 核心实现要点 | Step 单测与验收证据 |
|---|---|---|---|
| `WP-P04-S01` | Liquibase 迁移（`0005-pricing-tact-extra-adjust-guide.yaml`）与种子基线 | 建表：`prc_tact_rate`（含 `period` 期次与 `agm_id` 来源）、`prc_special_cargo_rate`、`prc_extra_charge_rate`、`prc_rule_tact_extra`、`prc_awb_adjust_rate`（含 `ZQ/ZH/SPAZQ/SPAZH`、`is_all_in`、`bulky_rate`）、`prc_awb_adjust_extra`、`prc_awb_additional_fee`、`prc_adjust_threshold`、`prc_guide_rate`、`prc_guide_gen_config`、`prc_rule_match_priority`、`prc_rule_bottom_match`、`prc_rule_linkage`；预置 PVG→LAX TACT（含两期 `PERIOD` 验证数据）、`MY`/`MS`/`AW` 杂费、冷链 `PER` 倍数、默认匹配优先级与兜底策略 | 迁移与 `manifest.yaml` 校验通过；证据 `EV-P04-S01` |
| `WP-P04-S02` | TACT（期次排序工具 `TactRateSortUtil`）、特货倍率、杂费/服务费与 TACT 排除规则后端 | 实现国际 TACT 优先级评分（`cargo +10`/`carrier +1` → `agmId` → `startDate` → `period`）+ 单期次过滤与外航最高价排序；实现杂费 `C/J/T/K/D` 五类计费单位、排除清单与单票 `ADDITIONAL` 附加费 | `TactRateSortUtilTest`、`ExtraChargeCalculatorTest`；证据 `EV-P04-S02` |
| `WP-P04-S03` | 账前/账后运单调整、调整阈值、指导价自动生成任务与 4 类规则配置后端 | 运单调整支持重复单号拦截与 `omni-booking` 运单航段重量反查；实现 `guideGenerateJobHandler`（`@XxlJob` + `@SystemJobMeta` 双注解，按分位数生成指导价并收口旧版 `endDate = startDate - 1`）；实现优先级/兜底/TACT 排除/多线联动规则 CRUD | `AwbAdjustServiceImplTest`、`GuideGenerateJobHandlerTest`、`MatchRuleConfigServiceTest`；证据 `EV-P04-S03` |
| `WP-P04-S04` | 前端：TACT/特货、杂费/服务费、账前/账后/额外费用调整、指导价与 4 类算价规则管理页 | 严格类型化 API（规避原仓 `createBy`/`updateBy` 列错绑等复制缺陷）；支持运单号 3 段输入反查、优先级 1–20 排序、兜底互斥政策多选、指导价一键触发生成与历史期次查看 | `npm run build` + `npm run lint` + `ui:i18n:check`；证据 `EV-P04-S04` |
| `WP-P04-S05` | **WP-P04 集成测试** | 真实 MySQL + XXL-JOB 执行器验证 TACT 期次过滤、杂费排除、运单调整审批发布、`guideGenerateJobHandler` 滚动生成与 4 类规则读取 | `TactExtraAdjustGuideMysqlIT`；证据 `EV-P04-S05` |

---

## WP-P05：新一代核心算价引擎 v2、票面开关、双层缓存与 6 页签诊断器（6 Steps）

- **目标**：完整构建 `RateCalculationEngine v2`：6 步短路链、多段 Add-on 拆分、9 步属性过滤、`AddUpUtil` 统一累计键与 `(fltId, policyType)` 分组、可配置优先级链、全计价公式 + 零漂移分摊、杂费/TACT 佣金/国内票面价比较扣减动态开关/汇率/精度、双层缓存、结构化算价追踪与异常监控。
- **前置条件**：`WP-P03`、`WP-P04` 退出门通过。
- **退出门**：全部黄金算价场景 100% 通过单测与 MySQL/Redis IT；增强试算台与 6 页签诊断器可查看完整费用拆解与追踪树；动态票面开关与异常重算工作正常。

| Step | 名称与改动范围 | 核心实现要点 | Step 单测与验收证据 |
|---|---|---|---|
| `WP-P05-S01` | Liquibase 迁移（`0006-pricing-calc-log-and-abnormal.yaml`）与追踪/异常底座 | 建表：`prc_freight_calc_log`（结构化过滤轨迹、命中协议、杂费/佣金/汇率明细）、`prc_rate_abnormal`（`NO_RATE`/`NO_FX_RATE`/`NO_EXTRA_RATE`，支持挂起/手工消除/一键重算）、`prc_addup_pool`（累计池）；实现 `RateFilterLogger`（并发子会话有序归并）与 `AddUpUtil`（5 类累计键单一事实源 + `(fltId, policyType)` 多段订舱分组 + ULD `max` 非叠加聚合） | `AddUpUtilTest`、`RateFilterLoggerTest`、`RateAbnormalServiceTest`；证据 `EV-P05-S01` |
| `WP-P05-S02` | 6 步短路匹配链、多航段 Add-on 拆分、9 步过滤与可配置优先级链 | 实现 `FlightSegmentSplitter`（1/2/3 段组合与 `ADDON` 指定绑定）、9 步有序 `RateMatchHandler`（含 `N[...]` 排除）、可组合 `PriorityChain`（`ZDHP` → `ZDTH` 特货就高分叉 → `BJ`/`BC`/`ZDDC` → `OptimalFlag` 优选阻断 → `BottomPriority` → `AgmRulePriority` 含 `AA>AC>CA>CC` 与最新生效/发布日） | `CommonMatchRatesEngineTest`（覆盖 6 步短路、多特货就高、优选阻断、多段 Add-on、闭口/开口同班共显与站点粒度）；证据 `EV-P05-S02` |
| `WP-P05-S03` | 全计价方式计算器 + 杂费/TACT 佣金/国内票面扣减开关/汇率/精度 | 实现 `WT`/`MDBL`/`DBSY`/`ZBLJ`/`DBLJ`/`DXLD`/`THLD`/`BJMS`/`BCMS`/`KCBC`/`TACT`（SCR→父品名→GCR→M + 特货倍率 + 回写 `actualRateClass`）及 `IncomePreallocationKeeper` 零漂移分摊；实现杂费（`IS_ALL_IN` 仅收 `AW`、`AW` 全局仅一次、TACT 排除、附加费）；实现 TACT 佣金三条件精确守卫（`pricingMeth=TACT && feeType=Y && grossFeeRate>0`）；实现 `FaceChargeSwitchService`（Redis + Pub/Sub + `AtomicBoolean`）与修复原仓精度 bug 后的国内票面价比较扣减 | `PricingMethodsFormulaTest`、`TactCommissionGuardTest`、`FaceChargeSwitchAndDeductionTest`；证据 `EV-P05-S03` |
| `WP-P05-S04` | 双层缓存（L1 Caffeine + L2 Redis 单飞防击穿 + 熔断）与自动失效 | 实现 `PricingTwoLevelCache`（Caffeine L1 + Redis L2 随机抖动 TTL + `CompletableFuture` 单飞防击穿 + 空值缓存 + Redis 连续 5 错熔断 30 秒直通 DB）；发布协议/TACT/杂费/汇率/分组时精准失效并广播；保持旧 `prc_rate_tariff` 平滑回退兼容 | `PricingTwoLevelCacheTest`（并发单飞 + 熔断降级模拟）；证据 `EV-P05-S04` |
| `WP-P05-S05` | 前端：增强试算台、票面价开关、6 页签运单诊断器与异常监控页 | 试算台支持多段/特货/板箱/密度/币种录入与费用拆解展示；算价管理页集成「国内票面价对比开关」（带确认弹窗与实时状态）与批量/单票重算（填单号自动放宽批次必填）；实现 6 页签运单诊断抽屉（含命中协议多态下钻与等宽字体追踪日志）；异常页支持树级筛选、批量手工消除与一键重算 | `npm run build` + `npm run lint` + `ui:i18n:check`；证据 `EV-P05-S05` |
| `WP-P05-S06` | **WP-P05 集成测试** | 真实 MySQL + Redis 集成测试覆盖全部 6 步短路、TACT 期次、国内票面开关切换、杂费/佣金/汇率/精度、双层缓存失效、追踪日志与异常重放 | `RateCalculationEngineV2MysqlIT`；证据 `EV-P05-S06` |

---

## WP-P06：考核量增强、三类调整池、空舱违约金与闭口/EQ 闭环（4 Steps）

- **目标**：把单表协议配额升级为完整的“3 类考核（总量/板箱/航班动态）+ 三口径完成追踪 + 延期/减免/错账三调整池 + 空舱违约金 + EQ 清单导出”闭环，并保持对 `booking-domain-event` 幂等消费的 100% 兼容。
- **前置条件**：`WP-P02` 退出门通过。
- **退出门**：订舱事件自动扣减考核量 → 航班调整/三类调整池审批生效 → 到期自动算清达成率与空舱违约金 → EQ 清单按 `fltId` 合并板箱导出且同班开口政策共显。

| Step | 名称与改动范围 | 核心实现要点 | Step 单测与验收证据 |
|---|---|---|---|
| `WP-P06-S01` | Liquibase 迁移（`0007-pricing-quota-assessment.yaml`） | 建表：`prc_quota_period_item`（多周期拆分 + 市场/财务/订舱三口径完成量与 ULD 计数）、`prc_quota_awb_detail`（运单明细）、`prc_quota_adjust`（总量与航班动态调整）、`prc_quota_relief`（`DELAY` 延期 / `REDUCTION` 减免 / `WRONG_ACCOUNT` 错账三类调整池与批次号）、`prc_penalty_rule`（固定单价 vs 参考价百分比）、`prc_penalty_record` | 迁移校验 + 租户表策略测试；证据 `EV-P06-S01` |
| `WP-P06-S02` | 考核量增强服务、三调整池审批、空舱违约金、EQ 导出与 2 个 XXL-JOB | 兼容升级 `BookingQuotaUsageConsumer`（`INCLUSION_LOCK_{id}` + 逻辑删除墓碑复活防护 + 仅 `SS` 航段计入 + 幂等落 `prc_event_inbox`）；实现三类调整池批量提审与驳回；实现 `quotaFlightAdjustJobHandler` 与 `quotaCheckCalcJobHandler`（到期算达成率与空舱违约金）；实现 EQ 清单导出（按 `fltId` 合并 `BLN_ULD`/`BLN_PIVOT`/`BLN_WEIGHT_DIFF` 且同班开口/优选政策共显） | `QuotaAssessmentAndPenaltyTest`、`QuotaReliefBatchTest`、`EqExportMergeTest`；证据 `EV-P06-S02` |
| `WP-P06-S03` | 前端：考核量全景工作台（完成情况、3 调整池、违约金规则与账单、EQ 导出） | 严格分模块 typed API（彻底杜绝原仓延期/减免/错账导出 URL 互换与双搜索框绑同字段 bug）；支持计划 vs 三口径完成进度条、运单明细下钻、三调整池批量提审/驳回、空舱违约金规则与 <=31 天批次生成、EQ 清单导出 | `npm run build` + `npm run lint` + `ui:i18n:check`；证据 `EV-P06-S03` |
| `WP-P06-S04` | **WP-P06 集成测试** | 真实 MySQL + MQ + XXL-JOB 验证订舱事件扣减 → 航班调整 → 减免/延期审批 → 违约金生成 → EQ 清单合并导出全链路 | `QuotaAssessmentMysqlIT`；证据 `EV-P06-S04` |

---

## WP-P07：`.xlsx` 两阶段预检导入、`ZipUtil` 安全加固与 `omni-booking` / 门户协同（4 Steps）

- **目标**：落地 EasyExcel `.xlsx` 模板导出与行级预检导入（支持下载错误批注文件）、安全压缩包处理（TACT `.zip` 导入与批量下载防护），并将新算价引擎的费用明细、杂费、佣金与追踪号向后兼容接入 `omni-booking` 与代理人门户。
- **前置条件**：`WP-P05`、`WP-P06` 退出门通过。
- **退出门**：`.xlsx` 预检精准定位错误行并支持导出错误表、有效行原子入库；`ZipUtil` 通过路径穿越/Zip-Bomb 安全单测；`omni-booking` 建单/批舱看板/代理门户透明呈现运费+杂费+佣金与追踪号。

| Step | 名称与改动范围 | 核心实现要点 | Step 单测与验收证据 |
|---|---|---|---|
| `WP-P07-S01` | EasyExcel `.xlsx` 两阶段预检导入与安全 `ZipUtil`（销售运价含 `IS_ALL_IN`、TACT、指导价、账前/账后调整） | 阶段一 `POST /import/preview` 逐行校验（机场/代理/365 天/分界点/重号）返回预览与错误明细并支持下载带错误列 `.xlsx`；阶段二 `POST /import/commit` 按预检令牌幂等落盘；大协议校验支持流式请求体防超时；内置安全 `ZipUtil`（拦截 `..`/盘符/UNC/Windows 保留名与 50MB/10000 条目/500MB Zip-Bomb） | `PricingExcelImportServiceTest`、`SafeZipUtilSecurityTest`；证据 `EV-P07-S01` |
| `WP-P07-S02` | `InternalPricingController` 与 `omni-booking` 契约向后兼容升级 | `POST /api/internal/pricing/rates/calc` 100% 保留原有字段，扩展返回 `matchedRateType`、`freightCharge`、`extraCharges[]`、`commissionAmount`、`currencyCode`、`exchangeRate`、`calcTraceId`、`faceChargeAdjusted`；更新 `omni-booking` 的 `InternalServiceContracts`、`BookingPostProcessConsumer`、`BookingApproveServiceImpl` 与 `BookingPortalServiceImpl` | `InternalPricingControllerIT` + `omni-booking` 关联单测；证据 `EV-P07-S02` |
| `WP-P07-S03` | 前端：通用 `.xlsx` 两阶段预检导入组件 + 订舱详情/5 面板看板/代理门户明细展示 | 实现 `PricingExcelImportDialog.vue`（拖拽 `.xlsx` → 行级预检表 → 下载错误报告 → 确认入库，直接解析 `Content-Disposition`）；在代理人门户试算、订舱详情与批舱看板中呈现运费+杂费+佣金明细与追踪 ID | `npm run build` + `npm run lint` + `ui:i18n:check`；证据 `EV-P07-S03` |
| `WP-P07-S04` | **WP-P07 跨服务集成测试** | 启动 `omni-pricing` + `omni-booking` + `omni-flight` + `omni-crm` 验证 Feign 契约、`.xlsx` 导入后即时命中算价、代理门户实时试算、建单异步回写与 5 面板收益看板含杂费核算 | 跨服务 API 集成测试套件；证据 `EV-P07-S04` |

---

## WP-P08：本地 Docker 单版本替换、最终整体业务流程通测与安全/可观测验收（3 Steps）

- **目标**：严格执行本地 Docker 单版本就地替换，跑通覆盖全运价与订舱协同的 8 阶段端到端真实业务剧本，完成安全红线、多租户隔离与可观测性验收。
- **前置条件**：`WP-P07` 退出门通过，后端 `./mvnw clean install` 与前端 `build`/`lint` 全绿。
- **退出门**：全部容器运行最新单版本镜像且健康全绿、8 阶段端到端业务通测（API + Playwright）100% 通过、安全与可观测检查零异常。

| Step | 名称与改动范围 | 核心实现要点 | Step 单测与验收证据 |
|---|---|---|---|
| `WP-P08-S01` | 本地 Docker 单版本就地替换（`omni-db-migrator` → `omni-pricing` → `omni-booking` → `omni-frontend`） | 执行 Liquibase 增量迁移与种子 manifest 校验；按顺序构建并 `--no-deps --force-recreate --no-build` 替换容器；核对容器 `Image` ID 与镜像标签 `Id` 一致并清理悬空旧镜像 | 容器健康状态 + 镜像 ID 一致回执；证据 `EV-P08-S01` |
| `WP-P08-S02` | **最终整体业务流程通测（API + Playwright UI 双验收）** | 在真实 `omni-stack` 环境串行跑通 8 阶段黄金剧本：① 分组/精度/汇率/ULD 基重配置 → ② 3 步向导新建 `WEIGHTLEVEL`+`MDBL`+`DBSY` 协议并走 `omni-workflow` 审批发布、核验绿红 Diff 与草稿直删/已发布审批删 → ③ 维护 TACT（含多期 `PERIOD`）/特货 `PER`/杂费 `MY`/`MS`/`AW` 并触发 `guideGenerateJobHandler` 滚动生成指导价 → ④ 增强试算台验证多计价方式、多段 `ADDON`、特货就高、TACT 佣金、国内票面开关切换与 6 页签诊断追踪 → ⑤ `.xlsx` 两阶段预检导入新协议 → ⑥ 代理门户查价建单 + 5 面板批舱 + 120% 分票 + `ZQ` 账前调整重算 → ⑦ 考核量扣减、三调整池减免审批、空舱违约金与 EQ 合并导出 → ⑧ 制造缺汇率异常入队、补汇率一键重算恢复 | 端到端通测日志 + 数据库终态断言；证据 `EV-P08-S02` |
| `WP-P08-S03` | 安全红线、多租户隔离与可观测性验收 | 验证 `CARGO_AGENT` 越权访问后台运价接口 403、Gateway 屏蔽 `/api/internal/pricing/**` 返回 404、双租户隔离零越界、Prometheus 抓取 `omni-pricing` UP、Grafana/Loki 可查算价耗时与 W3C Trace 链路 | 安全回归报告 + 可观测指标快照；证据 `EV-P08-S03` |

---

## WP-P09：四语 Wiki 易读性升级、真实业务数据采图与全站发布验收（3 Steps）

- **目标**：在代码与全流程通测全部落地后，利用 `WP-P08` 产生的真实业务数据采集 4 语高清界面截图，同步升级入门、实操、架构引擎与工程事实四层 Wiki 文档，做到零基础易读、图文真实一致、四语全同步并通过全站门禁。
- **前置条件**：`WP-P08` 退出门通过，真实业务测试数据留在本地运行库中。
- **退出门**：全部新增 4 语真实截图通过 `docs:screenshots:check`，4 语 Wiki 通过全部质量门禁与 VitePress 浏览器巡检，`omni-frontend` 容器刷新后于 `localhost:3000` 可直接访问验收。

| Step | 名称与改动范围 | 核心实现要点 | Step 单测与验收证据 |
|---|---|---|---|
| `WP-P09-S01` | 真实业务数据 4 语 Playwright 采图与证据注册 | 编写 `scripts/fixtures/capture-cargo-pricing-enhanced.mjs`（复用 `erp-wiki-capture-lib.mjs`），在 `mcr.microsoft.com/playwright:v1.61.1-noble` 中以 `1440×900` 浅色主题采集 4 语真实业务截图（分组与汇率精度、3 步协议向导与多计价矩阵、绿红版本 Diff、TACT/杂费/调整/指导价、增强试算台与 6 页签算价追踪树、国内票面开关、考核量/调整池/违约金、代理门户明细试算），断言 `0 pageerror`、`0 failed_api`、`0` 裸 i18n 键；注册至 `screenshot-manifest.yaml` / `screenshot-coverage.yaml` 与 `docs/reference/evidence/` | 截图审计脚本 + `docs:screenshots:check` 通过；证据 `EV-P09-S01` |
| `WP-P09-S02` | 四语 Wiki 易读性同步升级与 5 维审校登记 | 中文权威稿先行，EN/JA/KO 同步更新：① 零基础入门与开篇总览（`cargo-fundamentals-basics`/`mechanics`/`evolution` + `usage-cargo` 开头补齐 TACT 期次、泡重密度矩阵、ULD 基重超重、燃油/安检/制单杂费、国内票面价开关与算价追踪大白话算账示例）；② 图文实操（`usage-cargo-capacity-pricing` 配最新真实业务数据截图与真实单号走查）；③ 引擎专题（`cargo-validation-and-pricing-engine` 拆解 6 步短路链、9 步过滤、动态优先级、双层缓存、`AddUpUtil` 与 6 页签追踪）；④ 工程事实（`docs/cargo-booking.md` 同步表清单、权限码、XXL-JOB、内部接口契约）；生成 5 维审校证据 JSON 并更新 `docs-manifest.yaml` 与 `i18n-review-queue.md` | 4 语审校证据齐全 + `docs:quality` 全绿；证据 `EV-P09-S02` |
| `WP-P09-S03` | 全量文档门禁、VitePress 浏览器巡检与 `omni-frontend` 线上刷新 | 在 `documentation` 容器运行 `docs test`、`docs:screenshots:check`、`docs:preset:check`、`docs:quality`、`test:quality-gates`、`npm run build` + `browser-check.mjs` 四语巡检；单版本重建并重启 `omni-frontend` 容器，验证 `localhost:3000` 在线呈现全部新 Wiki 与真实截图 | 全门禁绿灯 + `omni-frontend` 线上回执；证据 `EV-P09-S03` |
