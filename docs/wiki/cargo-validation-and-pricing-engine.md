# 2. 12 步串行校验引擎与实时阶梯算价

航空货运建单最容易踩坑的地方在于“校验规则零散堆在 Controller 里，改一条漏三条”：比如放行了爆炸品特货、忘了检查 RFS 卡车确认书、接受了不属于该代理人的 112 运单号，或者计费重没按体积重比较导致少收运费。Omni-Stack 在 omni-booking 内核封装了确定性的 BookingValidationEngine 12 步串行校验引擎，联动 omni-flight、omni-pricing、omni-crm 在单次建单请求内一次性完成防线拦截、实时阶梯算价与自动确认路由。

## 一、12 步串行校验流水线全景

```mermaid
flowchart TD
    S1["1. 基础字段与件重体合法性校验"] --> S2["2. 运单类型分支<br/>有单号(B): IATA 模 7 + 112 号段归属与去重<br/>无单号(A): 跳过号段占用校验"]
    S2 --> S3["3. 禁运规则拦截<br/>如全航线禁运特货码 REX"]
    S3 --> S4["4. 机场开放与共享截单时长校验<br/>读取 flt_airport / flt_airport_share_config"]
    S4 --> S5["5. 多航段联程最短衔接时间 (MCT)<br/>读取 flt_transit_connect_rule"]
    S5 --> S6["6. 代理人 CRM 信用等级与黑名单<br/>同步调 omni-crm customer-rating"]
    S6 --> S7["7. 产品—特货—品名兼容性校验<br/>同步调 omni-pricing"]
    S7 --> S8["8. 包舱保护拦截<br/>如 CK221 PVG→FRA 仅限 CEAIR_CHARTER_CO"]
    S8 --> S9["9. 审批策略与航班政策可售开关<br/>校验 bkg_flight_sp_sale / bkg_approve_rule"]
    S9 --> S10["10. RFS 卡车自动补段与附件强校验<br/>PVG→HGH/NKG 缺附件直接回滚"]
    S10 --> S11["11. 协议配额校验<br/>CONTRACT 核查月/日协议余量"]
    S11 --> S12["12. 实时阶梯算价 + 自动确认判定<br/>命中 bkg_auto_confirm_rule 且有余量→SS, 否则→NN"]
```

### 关键防线设计拆解

1. IATA 模 7 算法与 active_awb_key 唯一防重（第 2 步）：
   - 有单号订舱（awb_type = B）先由前后端共同执行 IATA 模 7 校验（前 7 位数字除以 7 的余数必须等于第 8 位），再调用 omni-pricing 核验运单号落在当前代理人的有效国内/国际号段内（如 AGT001 国际段 112-1000000~1099999）；
   - 数据库层通过 bkg_reservation.active_awb_key（如 112-10254462）建立活跃单号唯一约束，彻底杜绝并发提交同一运单号。

![建单模 7 校验拦截实景：错误校验位运单号在前端与服务端双重拦截](../images/zh-CN/booking-validation-blocked.png)

2. 联程 MCT 与 RFS 卡车附件强一致（第 5、10 步）：
   - 多段联程订单按 flt_transit_connect_rule 强制校验前序到达与后续起飞间隔（如 PVG 枢纽 D→I >= 180 min、I→D >= 180 min、D→D >= 120 min、I→I >= 150 min）；
   - 当起终点命中 PVG → HGH（3h）或 PVG → NKG（4h）且 require_attachment = 1 时，引擎自动补全 RFS 卡车航段并校验 attachmentUploadIds 非空，缺失附件时抛出业务异常并回滚整个建单事务。

3. CRM 跨服务信用防线（第 6 步）：
   - 同步调用 omni-crm /api/internal/crm/customer-rating/query，代理人处于黑名单或信用评级不满足航线政策要求时立即阻断，无需在订舱库冗余维护客户信用表。

## 二、实时阶梯运价匹配与协议配额扣减

### 2.1 阶梯运价匹配优先级

omni-pricing 的 /api/internal/pricing/calculate-rate 严格按“计费重量（max(毛重, 体积重)）→ 生效日期窗口 → 代理人专属协议价优先于通用阶梯价 → 最低收费（Min Charge）托底”四步算价：

- 实测样例 1（有单号 RES-873AA5FA-1）：PVG → LAX、STD_112、150.000 kg，命中 TF-PVG-LAX-Q45（45 ~ 299.999 kg 档，36.0000 CNY/kg），实时算得总运费 5400.0000 CNY；
- 实测样例 2（无单号母单 RES-2451E988-2）：PVG → LAX、STD_112、500.000 kg，命中 TF-PVG-LAX-Q300（300 ~ 999.999 kg 档，28.5000 CNY/kg），实时算得总运费 14250.0000 CNY；
- 协议包量价：代理人 AGT001 选择 CONTRACT 政策且 >= 100 kg 时命中 TF-PVG-LAX-BSA（22.5000 CNY/kg，最低收费 500.0000 CNY），并联动检查 AGM-PVG-LAX-2026 月度 50000 kg / 日计划 5000 kg 配额。

![阶梯运价、销售政策与航空产品治理页实景](../images/zh-CN/pricing-tariff.png)

### 2.2 算价引擎 v2：6 步短路、9 步过滤、12 套计费公式与 6 页签可观测诊断

为了承接真实航司的复杂商业运价，omni-pricing 进一步演进了 **RateCalculationEngine v2**，并在 `/api/internal/pricing/rates/calc` 保持完全向后兼容（保留旧版 10 项核心字段，增量返回命中来源、主运费、杂费明细、TACT 佣金、汇率折算与追踪号）：

```mermaid
flowchart TD
    S1["1. 账后/账前单票调整短路<br/>ZH → ZQ（命中即跳过普通协议）"] --> S2["2. 联运拆段与累加池<br/>FlightSegmentSplitter + AddUpUtil"]
    S2 --> S3["3. 9 步精准过滤流水线<br/>分组含/排除 N[...] → 有效期 → 航线 → 代理 → 品名/特货 ZDTH 就高 → OptimalFlag 优选阻断"]
    S3 --> S4["4. 12 套计费公式求值<br/>WEIGHTLEVEL / MDBL / DBSY / ZBLJ / TACT 靠级取优"]
    S4 --> S5["5. 杂费 + 佣金 + 国内票面开关 + 三跳汇率<br/>ALL-IN 仅收 AW · TACT 三条件佣金 · 30 天直/逆/CNY 桥接"]
    S5 --> S6["6. 零漂移航段分摊 + 6 页签追踪落盘<br/>IncomePreallocationKeeper + prc_freight_calc_log / prc_rate_abnormal"]
```

- **高可用双层缓存（PricingTwoLevelCache）**：协议读模型采用 Caffeine L1 + Redis L2（带抖动 TTL）架构，配合 `CompletableFuture` 单飞防击穿、空值哨兵与 **5 次 Redis 连续故障熔断 30 秒**保护，Redis 抖动时自动降级本地计算而不阻塞订舱链路；主数据与分组变更在数据库 `afterCommit` 后通过 Redis Pub/Sub（`prc:cache:evict`）全节点同步失效。
- **国内票面价动态开关（FaceChargeSwitchService）**：由 Redis + Pub/Sub（`prc:switch:face_charge:sync`）与节点本地 `AtomicBoolean` 协同维护，后台一键切换即时生效；扣减前先锁定原始金额精度 `scale`，更新主运费后同步重算折算额，杜绝汇率金额漂移。
- **零漂移分摊与异常自愈闭环**：多段联运运费经 `IncomePreallocationKeeper` 按比例分摊并将尾差精准收敛至末段，保证各段合计与总运费分毫不差；任一环节因缺汇率（`NO_FX_RATE`）或无价失败时自动写入 `prc_rate_abnormal`，运价员补齐主数据后可一键重算恢复并置为 `RESOLVED`。

![算价引擎 v2 监控与国内票面开关页实景：集中展示 AGREEMENT / TACT_N / ADJUST_ZQ 实算追踪日志](../images/zh-CN/pricing-calc-monitor.png)

![6 页签运单诊断器抽屉实景：分运单参数、费用汇率、杂费明细、零漂移分摊、协议下钻与过滤追踪树六大视角还原算价全过程](../images/zh-CN/pricing-calc-diag-drawer.png)

### 2.3 建单落库与状态路由（SS vs NN）

完成全部 12 步校验后，引擎检查 bkg_auto_confirm_rule（例如预置规则 PEK → PVG MU5101 + STD_112 + GEN）以及目标航班 bkg_flight_quota 剩余可用量：
- 命中自动确认且余量充足：航段直接置为 SS 并原子扣减航班余量；
- 未命中自动确认（或余量需人工裁决）：航段进入 NN 待批复池，由航控员在 5 面板批舱作业台统一处置，同时写入 bkg_history 留痕并向代理人门户推送 CREATE 站内通知。

![订舱申请与管理台账实景：展示建单后的实时运费与航段 SS/NN 状态标签](../images/zh-CN/booking-reservation-list.png)

## 延伸阅读

- 上一章：[1. 三服务拆分、42 表边界与排班舱位同步](cargo-architecture-three-services.md)
- 下一章：[3. 5 面板批复、120% 弹性分票与四策略改单引擎](cargo-approval-allocation-and-change.md)
- 日常实操：[航空货运教程（二）：订舱建单、5 面板批复与 120% 配舱分票](usage-cargo-booking-approve.md)
