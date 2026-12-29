# 参考仓完整设计抽取报告：`LMP_RATE_FUNCTION (test)` + `LMP_RATE_FRONT (dev)`

本文基于对 `D:\工作区\新承运人项目\LMP_RATE_FUNCTION`（`origin/test` @ `0684470`，2026-12-25）与 `D:\工作区\新承运人项目\LMP_RATE_FRONT`（`origin/dev` @ `dc5686c`，2026-12-25，240+ Vue 文件）的完整源码通读，系统抽取后端核心架构、最新 `test` 分支生产级规则修正、完整前端功能与交互，以及必须规避的已知缺陷。

---

## 一、后端总体架构与 18 个业务子域（`LMP_RATE_FUNCTION test`）

### 1.1 核心架构范式
- **草稿/审批模型与算价读模型严格分离**：所有运价家族均遵循 **`RTM_AGREEMENT_*`（编制与审批）→ 审批通过回调 `WorkFlowListener` → `doPublish(id)` 原子落盘 `RTM_RATES_*`（算价读模型）**。
- **未提审草稿直删 vs 已发布协议审批删除**：
  - 未提交审批的草稿直接删除，不触发审批流；
  - 已发布协议的删除写入 `RTM_AGREEMENT_DELETE` 走独立删除审批流（原协议在审批完成前持续有效）；回调幂等判断以 `publishTime != null` 为准（而非 `approvalStatus`，避免工作流先置 `END` 导致漏发布）。
  - 过期生效流程校验重叠协议时，自动去除流程名 `"过期_"` 前缀归一化比对，确保正确自动截断前序协议 `endDate`。
- **销售运价三表去范式读模型**：`RTM_RATES_*_GROUP`（展开 OD + 有效期 + 代理 + 政策索引）+ `RTM_RATES_*`（属性与 `IS_ALL_IN`）+ `RTM_RATES_*_PRICE`（重量/密度/板型档位）。
- **`IS_ALL_IN` 独立解耦**：`IS_ALL_IN TINYINT DEFAULT 0` 与 `EXTRA_FLAG` 解耦；Excel 导入按 `extraCodeList` 是否为空自动判定 `isAllIn = 1/0`；基准价（BasePrice）强制绑定 `salesPolicyCodeList`（不允许“无政策万能基准价”）。

### 1.2 最新 `test` 分支沉淀的 8 大关键生产规则与硬化机制
1. **TACT 国际优先级评分 + 期次（`PERIOD`）精准过滤（`TactRateSortUtil`）**：
   - 仅针对国际单（`intDom == I`）执行：先按 `cargoCode` 非空 `+10` + `carrierCode` 非空 `+1` 评分 → 手工协议 `agmId DESC` 优先于 IATA 导入 → `startDate DESC` → `period DESC`；取队首的 `topPeriod`，**仅保留同一 `period` 期次候选**，杜绝新旧两期 IATA TACT 混算。
   - 组内排序：非空 `cargoCode`（SCR）在前、空（GCR）在后，同组 `weightBreak ASC`（`M` 最低收费排 GCR 首位）；外航兜底 `TACT_O` 追加 `price ASC` 确保同重量档选中最高价；计算结果显式回写 `actualRateClass`（`S`/`M`/`N`/`Q`/`C`）。
2. **国内运单票面价比较扣减 + 动态实时开关（`FaceChargeSwitchService`）**：
   - 默认关闭，通过 Redis 状态键 + Redisson Pub/Sub 多节点实时同步 + 本地 `AtomicBoolean` 零开销读取，对外提供 `/faceCharge/{status,enable,disable,toggle}` 接口与前端工具栏一键开关。
   - 触发条件：国内单（`D`）、非 `BXL`、非 `{BJ, BC, DXLD, DBLJ}`、非 `*BK` 闭口包量；当 `invoiceWeightCharge > totalCharge` 时，按 `mainCharge = invoiceWeightCharge - addonCharge` 扣减主段并重算单价。
   - **原仓 Bug 避坑**：`AwbCostCalServiceImpl.delFaceCharge` 先 `setCharge(mainCharge)` 后取原 `scale` 导致精度互换且未同步刷新 `exchangeCharge`；Omni-Stack 实现时必须先捕获原 `chargeScale`/`priceScale` 并同步更新 `exchangeCharge`。
3. **累计键单一事实源（`AddUpUtil`）与多段订舱按 `(fltId, bookingAgreementType)` 分组**：
   - 统一收口 5 类累计键（`DBLJ`、`BJ/BC`、`DBSY/SCALE`、`DXLD` [直接取 `agentSixCode`]、`JT`），杜绝累计写入与算价查询键不一致。
   - 多段订舱按 `(fltId, bookingAgreementType)` 分组取首段：同 `fltId` 不同政策类型（如闭口 `BLBK` 与开口 `BLKK`/优选政策共存）各自保留、互不过滤；同一订舱下多票共享 ULD 采用 `BigDecimal::max`（而非 `add`）防重复叠加。
   - 订舱事件持久化用 `PROPAGATION_REQUIRES_NEW` 先落盘，提交后再异步隔离触发算价与考核量计入（且仅 `SS` 航段计入考核）。
4. **闭口 `BLBK`/`BBBK` 临界拆分与 EQ 清单共显合并**：
   - `BLBK` 与 `BBBK` 统一支持全额计入、临界拆分（`M` 闭口 + `O` 溢价）与全额溢出；`DBSYBK` 无临界拆分直接降级；EQ 导出对同 `fltId` 补充拉取的开口/优选运单绕过入参政策过滤以保证整班货载共显，且多票同班合并 `BLN_ULD`/`BLN_PIVOT`/`BLN_WEIGHT_DIFF`（剔除 IATA 运单参与 Pivot 计算）。
5. **TACT 代理手续费（佣金）三条件精确守卫（`calCommissionRate`）**：
   - 必须同时满足：① `pricingMeth == TACT`（国内国际均适用，非 TACT 一律跳过）② `agent.feeType == "Y"` ③ `grossFeeRate > 0`（取消硬编码 5%/4% 兜底），金额按 `HANDLE` 区域精度修约。
6. **大协议流式校验、会签单重量等级子表与 PDF 排序修正**：
   - 超千行协议校验最低指导价与航线重叠提供二进制流接口防网关超时；
   - 会签单重命名 `MIN_AWB_WEIGHT` 并新增航程重量等级价格孙表（`RTM_SALES_COUNTERSIGN_DETAIL_VOYAGE_PRICE`）；
   - PDF 导出表头与行单价统一按 `weightBreak ASC`（`nullsFirst`）+ `code ASC` 排序，修复 `"100+" < "45+"` 字符串错序。
7. **分组三级缓存跨节点失效与按 `groupId` 查成员**：
   - 组维护在 `afterCommit` 按顺序失效 **L1 Caffeine → L2 Redis（含字典哈希）→ Redis Pub/Sub 广播其他节点**；因迁移数据 `groupCode` 可能跨类型重复，成员查询一律按 `groupId` 关联。
8. **并发、墓碑行与安全加固**：
   - MQ 重推已逻辑删除记录前执行 `reviveDeletedById` 避免撞唯一约束；
   - 批量状态更新按 `id ASC` 分 50 条批次提交防区间锁死锁；考核计入统一锁命名空间 `INCLUSION_LOCK_{id}` + 跳过 MyBatis 一级缓存 + 提交后解锁；
   - `ZipUtil` 严格防护路径穿越（禁 `..`、盘符、UNC、Windows 保留设备名）与 Zip-Bomb（50MB / 10,000 条目 / 500MB 解压上限）；
   - 无 Spring 上下文纯 JUnit 5 + Mockito 单测范式（含 `TableInfoHelper.initTableInfo`、并发锁与异步提交顺序 `InOrder` 断言）。

---

## 二、核心算价与匹配引擎全景

### 2.1 6 步短路匹配链（`CommonMatchRatesEngine`）
1. `FOC` 免运单 → 票面；
2. `000` 前缀 `SPA_PRE` → 票面；
3. 运单级调整 `ADJUST`（`ZQ`/`ZH`/`SPAZQ`/`SPAZH`；非全程/非直飞时自动枚举主航段并拼装前后段 `ADDON`）；
4. `S` 级特货 TACT（`TACT N × N 倍数` vs `TACT M × M 倍数 / 代理 M 覆盖 / 最低运费底线`，命中 M 配置时降级为 `M`）；
5. 正常协议（`AGENT`/`SPA` + 多航段 1/2/3 段拆分与 `ADDON` 绑定 + 9 步属性过滤 + 可组合优先级链：`ZDHP` 指定品名 → `ZDTH` 特货就高分叉 → `BJ`/`BC`/`ZDDC` → `OptimalFlag` 优选阻断 → `BottomPriority` 兜底规则 → `AgmRulePriority` 动态规则含 `AA>AC>CA>CC` 与最新生效/发布时间）；
6. `TACT` 公布运价兜底（国际先做 `PERIOD` 期次过滤，再按本航司 `TACT_N` → 外航最高价 `TACT_O`、内部 `SCR → 父品名 → GCR → M` 靠级取优，应用特货倍率，并对 `M` 级按规则存储总运费）。

### 2.2 12 种计价方式 + 杂费/汇率/精度/零漂移分摊
- **12 种计价方式**：`WEIGHTLEVEL`（重量等级+靠级）、`MDBL`（密度议泡二级矩阵）、`DBSY`（ULD 单板基重+超限单价）、`ZBLJ`（整板累计+财务 103% 磅重防虚报）、`DBLJ`（单班累计）、`DXLD`（多线联动 OD 矩阵）、`THLD`（特货联动行级定价）、`BJMS`（包机+拉货非包机价）、`BCMS`（包舱+限载超限价）、`KCBC`（卡车包车）、`ODMS`（OD 模式）、`JTLJ`（阶梯累计）。
- **零漂移分摊（`IncomePreallocationKeeper`）**：包机/包舱/单板多票分摊按运单号确定性排序、倒序四舍五入、首票吸收尾差，保证 `sum(awb.charge) == totalCost`。
- **杂费与服务费**：`IS_ALL_IN = 1` 仅收 `AW`；主航段与 Add-on 各自算杂费但 `AW` 全局仅收一次；支持 `C/J/T/K/D` 五种计费单位、`minWeight/minCharge/maxCharge` 夹紧、TACT 路由排除规则与单票 `ADDITIONAL` 附加费。
- **30 天三跳汇率 + 区域精度 + 双层缓存**：`[date-30d, date]` 最新日按 **直兑 → 逆兑 → CNY 桥接**（6 位 `HALF_UP`），缺汇率写异常；精度按 `(区域, DI, 前缀, 币种, 有效期, 费用类型)` 动态取位；`@TwoLevelCache`（Caffeine L1 + Redis L2 抖动 TTL + `CompletableFuture` 单飞防击穿 + 空值缓存 + Redis 5 错熔断 30 秒降级 DB）。

---

## 三、`LMP_RATE_FRONT (dev)` 全量前端功能盘点与避坑清单

### 3.1 完整前端 16 大功能域（240+ `.vue` 文件）
1. **业务主数据（10 模块）**：重量等级与密度比、ULD 基重与变更历史、组信息与引用检查、销售区杂费默认、费用精度、航线最低重、代理最低运费、签发人、结算月、流水号。
2. **运价模板（2 模块）**：一级协议模板（字段元数据 `compId` 与前序自动终止开关）、二级销售政策模板（10 分区字段与计价/包类/通告/优选/订舱标记）。
3. **销售运价协议（含 3 步向导、11 卡片明细抽屉、12 种计价动态矩阵、版本绿红 Diff、提交前过期流程/365 天/重叠截断校验、代理 PDF 推送预览、已发布协议审批删除查询）** + **包销协议** + **PBS 查询**。
4. **指导价（3 模块）**：指导价协议 + Excel 导入、已发布明细查询、自动分位数生成规则。
5. **公布运价与特货（5 模块）**：国内/国际 TACT 协议、80 字节标准 `.zip` 期次导入、国内公布价、特货最低运费协议与明细。
6. **杂费与服务费（4 模块）**：杂费协议/明细 + Excel 导入、服务费协议/明细 + Excel 导入。
7. **运单调整（4 模块）**：账前（`ZQ/SPAZQ`）、账后（`ZH/SPAZH`）、额外杂费调整（支持 3 段运单号粘贴与自动反查、附件）、航线调整阈值。
8. **算价规则配置（4 模块）**：匹配优先级（1–20）、兜底匹配（含 `exclusionAgmType` 互斥）、TACT 杂费排除、多线联动规则。
9. **算价管理与运单诊断（3 模块 + 8 个统一查询页）**：批量/单票手工触发算价（录运单号自动放宽批次必填）、**国内票面价对比动态开关**、**6 页签运单诊断器**（运单信息 / 舱单磅重 / 算价结果含多态协议下钻与佣金实收 / 原始来源 / 监控 / 等宽字体追踪日志）、财务 vs 结算差异比对、磅重 vs 订舱偏差、邮件 PDF 自动推送配置与重发日志。
10. **考核量与空舱违约金（17 模块）**：3 类考核录入（总量/板箱/航班动态周计划）、完成情况（市场 vs 财务 vs 订舱）、总量调整、航班动态调整与手工执行、**3 类调整池（延期 / 减免 / 错账运单）**与批量审批、空舱违约金规则（固定单价 vs 参考价百分比）与批量生成、EQ 清单生成。
11. **会签单与合同（2 模块）**：销售会签单（多航程重量等级价格 + 跨行重量等级一致性锁 + ULD 基重备注表）、合同条款编辑 + PDF 生成 + **双 PDF 并排法务审核视图**。
12. **异常监控与告警（3 模块）**：异常树级筛选、批量重新接入与手工消除、推送订阅规则、异步统计导出。
13. **结算批量导出（2 模块）**：Spring Batch 作业执行/步骤追踪/作废/ZIP 下载。

### 3.2 必须吸收的 UX 亮点 vs 必须规避的 8 类真实前端缺陷
- **重点吸收**：① Axios **Blob-JSON 错误拦截**（防下载损毁的 JSON 报错文件）；② **6 页签运单诊断器 + 命中协议多态下钻**；③ 3 段运单号粘贴自动清洗与模 7 校验；④ 提交前过期流程/重叠截断/跨行重量等级一致性守卫；⑤ 重查询日期跨度上限校验（15/31/40 天）与乐观开关失败自动回滚；⑥ 策略注册式多计价矩阵组件。
- **彻底规避的 8 类真实缺陷**：
  1. **拷贝粘贴导致的 URL/字段/权限错配**（如原仓 `evalAdjustPoolAccount` 与 `evalAdjustPoolReduct` 导出 URL 互换、硬编码 `{id:40}`、两搜索框绑同一字段、`emailSetting` 误贴考核池权限码）→ Omni-Stack 强制类型化 API 与权限清单交叉测试；
  2. **Diff 硬编码 `×100` 精度错乱与 `MDBL` 字段混用** → 后端按 `prc_area_precision` 返回精确 `BigDecimal` 差值字符串；
  3. **Iframe URL 拼接裸 JWT Token 与 `dangerouslyUseHTMLString` + `querySelector` 绑事件** → 改为原生 Vue 3 详情组件与 `el-dialog`；
  4. **`sessionStorage` 传递下载文件名导致并发竞态** → Axios 直接返回 `{ blob, filename }`；
  5. **3,500+ 行巨无霸单文件 + 死逻辑/遗留 mock/副本文件** → 拆分为按计价方式独立的策略子组件；
  6. **全局全屏 Loading 锁屏闪烁** → 改为按钮/表格局部 `v-loading`；
  7. **`v-action` 用 `removeChild` 破坏响应式** → 严格使用 Omni-Stack `v-permission`（`display: none`）；
  8. **导入仅支持 `.xls` 且无行级报错** → 升级为 `.xlsx` 两阶段预检表格 + 错误报告下载。
