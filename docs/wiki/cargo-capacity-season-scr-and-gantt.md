# 9. 运力 SSOT、航季 SCR-SSIM、5 模式甘特编排与四层实时舱位视图

> 本章承接 [5. 三服务拆分、表边界与排班舱位同步](cargo-architecture-three-services.md)，完整拆解 `omni-flight`（41 张 `flt_*` 业务表）与 `omni-booking`（51 张 `bkg_*` 业务表 + 5 张 MySQL 8 实时可用性视图）在全量运力编排、国际时刻协调与精细化舱控上的工程实现。

## 一、omni-flight 运力底座重构（SSOT 两表模型与 8 态融合）

传统航班表将主航班与逻辑航段揉在同一张表，遇到经停航班（例如 `PVG → ANC → LAX`）时，既无法独立管理 $C_n^2$ 条可售航段（`PVG→ANC`、`ANC→LAX`、`PVG→LAX`），又难以在多源报文（SSIM、MVT、手工调班、甘特发布）并发写入时防止状态回退。

Omni-Stack 在 `flight/0003` 中采用 **SSOT（单一事实源）两表模型**：

- **`flt_dynamic_flight`**（主航班实体）：保存航司、航班号、航班日期、机型、机号、物理经停航站链与主状态；
- **`flt_dynamic_leg`**（逻辑可售航段）：按物理经停点自动展开 $C_n^2$ 条逻辑航段，统一维护北京时间（BJ）、世界协调时（UTC）与航站当地时（LC，支持夏令时 DST 换算，由 `FlightTimeZoneService` 统一计算）；
- **8 态优先级融合与人工锁**：多源接入服务 `FlightIngestService` 按 `ACTUAL > CANCEL > DELAYED > ... > SCHEDULED` 的状态优先级融合更新，人工锁定（`manual_lock = 1`）字段受保护不被上游低优先级报文覆盖；所有结构变更经 `sys_mq_message` 发件箱携带精确 `changeCodes` 推送 `flight.dynamic.changed.v1`。
- **数据驱动班期生成**：`FlightScheduleService` 彻底取代早期的硬编码模板，从 `flt_schedule` 班期定义表按周班期与生效区间幂等生成动态航段与初始业载，并支持代码共享（`flt_code_share`）与 O&D 单航线图谱（`flt_single_route`，由 `flightSingleRouteRefreshHandler` 每日刷新）。

## 二、机型货舱门约束、航季 SCR-SSIM 双轨与 80% 执行率

### 2.1 机型货舱门物理约束与跨服务联防

在 `flight/0004` 中新增 `flt_actype`、`flt_actype_cabin`、`flt_actype_cabin_door` 与 `flt_airport_work_config`：

- 每个货舱强制校验至少配置 1 个舱门（宽/高 cm、地板承重 kg/m²）；
- 对外暴露内部契约 `GET /api/internal/flight/actypes/{actypeCode}/constraints`，供 `omni-booking` 的超限大件货物模块（`ExceedGoodsService`）在建单时自动拉取目标机型最大舱门宽高，超限时自动标记 `doorCheckPassed = false` 并给出具体越界告警。

### 2.2 IATA 航季与 SCR-SSIM 双轨管理

- **航季自动生成**：`flightSeasonGenerateHandler` 每年自动推算夏秋（S，3 月末周日至 10 月末周六）与冬春（W）航季日历；
- **SCR-SSIM 解析与双轨隔离**：`SsimScrParser` / `SsimScrGenerator` 完整支持 IATA 7 位周班期、跨天标记 `overDay` 与 `C+R` 变更对；同一张 `flt_season_airport_scr` 通过 `is_version = 'N'`（工作表）与 `is_version = 'Y'`（固化版本快照）实现双轨隔离，并支持 `SAL vs SHL` 差异红标比对与 `SAL → SRD → HDB(>=80%) → SHL / KPL` 四阶段流转；
- **三口径 80% 时刻执行率**：`FlightExecutionRateService` 按国内（`DOMESTIC`）、国际（`INTERNATIONAL`）与航权（`TRAFFIC_RIGHT`）三口径逐周几核算时刻执行率，低于 80% 阈值即触发 `WARN/FAIL` 合规预警，并由 `flightSeasonHbdAutoGenerateHandler` 自动生成 HDB 清单。

## 三、闭环航线、航季运力池与 5 模式周/月甘特图编排发布

```mermaid
flowchart LR
    LOOP["闭环航线库<br/>flt_loop_route (2~6段闭环)"] --> POOL["航季运力池<br/>flt_season_pool_plan"]
    POOL --> DAILY["日运力池展开<br/>flt_season_pool"]
    AC["机队与定检维修窗<br/>flt_capacity_aircraft / maintenance"] --> ENGINE["5 模式甘特编排引擎<br/>CapacityPlanningEngine"]
    DAILY --> ENGINE
    ENGINE --> DRAFT["编排草稿校验<br/>禁虚拟飞机直存 + 3h过站 + 站序连续"]
    DRAFT --> PUB["发布动态与三文件 ZIP 导出<br/>AUTO_INCREMENT>=200000000 + Outbox"]
```

在 `flight/0005` 与 `flight/0006` 中建立完整的网络运力编排流水线：

1. **闭环航线与日池展开**：`FlightPoolPlanService` 强校验 2~6 段首尾闭环，支持航季运力池按日期/周班期拆分，并一键展开每日航段池；
2. **5 模式自动编排引擎**：`CapacityPlanningEngine` 结合 `AircraftSlotConstraintChecker`（强校验 3 小时最小过站、站序连续、定检维修黑窗与机场宵禁时间窗），支持五种编排策略：
   - `BASIC_GREEDY`（基础贪心分配）
   - `YEAR_TARGET`（年度收益目标驱动）
   - `ROUTE_PRIORITY`（航线优先级驱动）
   - `WEEKLY_PREDICT`（周滚动预测，支持 5 分钟滑窗微调与虚拟飞机自动补位，且在 `savePlanDraft` 时强规则禁止未替换虚拟飞机的计划直接保存为正式草稿）
   - `MONTHLY_ROLLING`（月度滚动编排）
3. **发布与排班包导出**：`publishPlan` 为已发布航班分配起始值 `200000000` 的持久外部发布号，自动计算相对上一版本的 `TIME/RECOVER/CANCEL` 差异，经 Outbox 广播 `flight.capacity.published.v1`，同时支持一键导出包含 BJ 时刻表、UTC 时刻表与飞机衔接明细的 **3 文件 ZIP 排班包**。

## 四、omni-booking 四层实时可用性视图与精细化舱控升级

### 4.1 MySQL 8 四层实时可用性视图族（防双计 + 防除零）

在 `booking/0007` 与 `booking/0010` 中构建了五张逐层聚合的 MySQL 8 实时视图（全部显式暴露 `tenant_id`，由 `RoutingAvailabilityViewMapper` 带租户条件查询）：

| 视图名称 | 聚合层级与核心公式 |
|---|---|
| `v_child_ss_booked` | 按 `(tenant_id, parent_segment_id)` 汇总已确认子票 `SS` 的 `SUM(cfm_weight)` 与 `SUM(cfm_volume)` |
| `v_flight_booked` | 仅取顶层有效航段（`parent_res_id IS NULL AND parent_segment_id IS NULL`），左联 `v_child_ss_booked` 并采用 `GREATEST(父CFM, SUM(子SS))` 防止 120% 拆票既不漏算也不双计 |
| `v_sp_booked` | 按单航班 + `sales_policy_code` 维度执行同样的 `GREATEST(父CFM, SUM(子SS))` 聚合 |
| `v_sp_quota` | 联结 `bkg_flight_quota` 与 `bkg_flight_sp_sale`，以 `GREATEST(booking_effective, sale_start_time)` 计算真实开售时刻 |
| `v_routing_availability` | 统一输出单航段最大业载、已订量、实时余量与 `ROUND(req_weight / NULLIF(flight_total_weight, 0), 4)` 装载率（`NULLIF` 彻底杜绝零业载除零异常） |

### 4.2 15 张规则与营销域权限表、7 大校验 15 项精修与执行闭环

- **营销域航线权限与主数据（15 表）**：落地 `bkg_marketing_dept`、`bkg_marketing_office`、`bkg_data_permission`、`bkg_user_setting`、`bkg_air_route_control`、`bkg_charter_company`、`bkg_spl_group`、`bkg_embargo_airport`、`bkg_license_agreement`、`bkg_participant_vip` 等 15 张规则与组织表，支持特货分组展开、双层禁运（航站禁运 → 细则禁运）、BUP 协议授权与代理人 VIP 授权核验；
- **校验引擎 15 项精修与独立算价/评级**：`CapacitySumHandler` 升级为按 `(dep, arr)` 分组校验 `SUM <= 主表`；`FlightDepartureGuard` 实行起飞时间 fail-closed 与自然日窗口校验；`BookingMarketRatingService` 按起飞站请求内缓存并在修改未命中时显式置空旧评级；
- **5 面板批舱与 120% 实时 SQL 分票**：`GET /api/booking/approve/five-panel` 一次性返回 4 维度泡重比（业载/SS/NN/剩余）与 4 口径万元级收益/变动成本/拉货费/边际贡献，并支持板箱差异 CSV 导出；`BookingAllocateTxService` 改用实时 SQL 汇总核算 120% 弹性阈值并继承拉货预估重与费用；
- **四策略改单强约束**：`FlightEditChangeStrategy` 严禁在直通改量时覆写已确认量 `cfm*`（仅更新 `req*` 并将 `autoConfirm` 置 `M`），同时在同一事务内同步更新主单备注与特货代码，保证失败时整体回滚；
- **CBA 全模态、拉货跨板一致性、超限大件与包车调度**：CBA 支持无单号仅含 `PER/XPS/MLS` 入池但 FBL/4 报文自动跳过无单号占位单，完整留存 `bkg_cba_flight_operation`（`PUB/PRT/SAV/SOR`）与双粒度备注日志 `bkg_cba_flight_remark_log` 及 PDF/CSV 打印导出；拉货补运强校验跨非 `BULK` 板同运单补运航班一致性并提供 `BULK` 置底的按 ULD 分组视图；新增超限大件货物（联动 `omni-flight` 舱门尺寸上限与 PDF 确认单）与多车型卡车包车调度管理。

## 延伸阅读

- 上一章：[8. 代理门户、OpenAPI 与开关](cargo-portal-openapi-and-flags.md)
- 三服务总览：[5. 三服务拆分、表边界与排班舱位同步](cargo-architecture-three-services.md)
- 权威契约：[航空货运订舱域工程事实](../cargo-booking.md)
