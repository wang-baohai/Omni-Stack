# 航空货运订舱域（omni-flight / omni-pricing / omni-booking）工程事实

## 1. 模块边界与运行属性

航空货运订舱域采用三服务协同 + CRM 增量评级的微服务架构，将航班运力、运价配额与订舱核心生命周期彻底解耦，并复用 Omni-Stack 的租户隔离、Transactional Outbox、XXL-JOB 分布式调度与 RBAC 安全基线。

| 服务标识 | HTTP / 管理 / XXL-JOB 端口 | Java 包 / API 前缀 | 数据库 / 租户表前缀 | 核心职责 |
|---|---|---|---|---|
| omni-flight | 8115 / 19915 / 9915 | com.omni.flight / /api/flight | omni_flight / flt_（41 张业务表） | SSOT 两表动态模型（$C_n^2$ 逻辑航段 + 8 态融合）、机场与共享截单、RFS/联程 MCT、机型货舱门约束、IATA 航季与 SCR-SSIM 双轨、80% 时刻执行率、闭环航线与日运力池、5 模式周/月甘特编排与 3 文件 ZIP 发布 |
| omni-pricing | 8116 / 19916 / 9916 | com.omni.pricing / /api/pricing | omni_pricing / prc_（52 张业务表） | 运价基础主数据（多态分组/ULD 基重/区域精度/30 天三跳汇率）、二级模板与协议审批发布（3 表读模型）、TACT/特货/杂费/单票调整/指导价、算价引擎 v2（6 步短路/9 步过滤/6 页签诊断/票面开关/异常自愈）、5 页签考核量全景与空舱违约金、.xlsx 两阶段预检导入、112 号段与航班变动成本 |
| omni-booking | 8117 / 19917 / 9917 | com.omni.booking / /api/booking | omni_booking / bkg_（51 张业务表 + 5 张实时可用性视图） | 四层实时可用性视图（`GREATEST` 防双计 + `NULLIF` 防除零）、15 张营销域权限与规则表、12 步校验引擎（15 项精修）、5 面板批复（4 维泡重比/万元边际贡献/板箱差异 CSV）、120% 实时 SQL 配舱分票、四策略改单、全模态 CBA 与 FBL/4（PDF/CSV）、跨板一致性拉货与 `BULK` 置底、超限大件舱门校核（PDF）、卡车包车调度、代理门户与 OpenAPI |
| omni-crm（增量） | 8104 / 19904 / 9904 | com.omni.crm / /api/internal/crm/customer-rating | omni_crm / crm_customer_rating（+1 表） | 航空货运代理人信用等级与黑名单查询（供 omni-booking 同步校验） |

### 关键架构约束

- 租户隔离边界：三服务均启用 TenantLine，仅拦截各自业务表前缀（flt_*、prc_*、bkg_*）；sys_mq_message 与 sys_tenant_provision_receipt 明确排除在租户拦截外，确保 Outbox 中继与租户初始化幂等回执全局可读。
- 网关路由与内部接口隔离：omni-gateway（8102）配置 /api/flight/、/api/pricing/、/api/booking/ 3 条外部业务路由及对应的 block-internal-flight、block-internal-pricing、block-internal-booking（no://op + 404）内部拦截路由；所有 /api/internal/ 仅允许服务间通过 X-Internal-Token 调用。
- 独立运行与零 Flowable 侵入：omni-booking 保持审批与状态机内核自治，支持通过租户开关 SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL / SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW 按需联动，不在 omni-booking 中直接引入 Flowable 引擎依赖。
- 安全与审计：全部外部写接口声明 @PreAuthorize（共 114 项细粒度权限，含 `auth/0054` 运价增强与 `auth/0055` 运力舱控增强）与 @OperLog，并实现 XssConfigProvider SPI 接入三层 XSS 防护。

---

## 2. 数据模型与实际种子基线

以下数据均直接取自 Liquibase 迁移与本机 Docker omni-stack 实际运行的 omni_flight、omni_pricing、omni_booking、omni_crm 数据库基线。

### 2.1 omni-flight（41 张 flt_* 业务表）

通过 Liquibase 迁移 `flight/0001` ~ `flight/0006` 演进为全链路航空运力平台（全部 41 张 `flt_*` 业务表纳入 `FlightTenantTablePolicy` 租户拦截，`sys_mq_message` 与 `sys_tenant_provision_receipt` 排除在外）：

- **基础网点、联运与 SSOT 动态模型（`0001` ~ `0003`）**：`flt_airport`、`flt_airport_share_config`、`flt_rfs_route`、`flt_transit_connect_rule`、`flt_aircraft_payload_template`、`flt_dynamic_flight`（主航班）、`flt_dynamic_leg`（$C_n^2$ 逻辑航段 + BJ/UTC/LC 时区与 DST）、`flt_payload`、`flt_schedule`、`flt_code_share`、`flt_single_route` 等，支持 8 态优先级融合与人工锁；
- **机型货舱门、IATA 航季与 SCR-SSIM 双轨（`0004`）**：`flt_actype`、`flt_actype_cabin`、`flt_actype_cabin_door`（跨服务暴露给超限大件校核）、`flt_airport_work_config`、`flt_season`、`flt_season_airport_scr`（`is_version = N/Y` 双轨隔离 + `SAL/SRD/HDB/SHL/KPL`）、`flt_season_scr_diff`、`flt_season_hbd_plan`、`flt_execution_rate_stat`（国内/国际/航权三口径 80% 时刻执行率）；
- **闭环航线、航季运力池与 5 模式甘特编排（`0005` ~ `0006`）**：`flt_loop_route`、`flt_loop_route_leg`、`flt_season_pool_plan`、`flt_season_pool`、`flt_season_pool_statis`、`flt_capacity_aircraft`、`flt_capacity_plan`、`flt_capacity_plan_flight`、`flt_capacity_plan_maintenance`、`flt_capacity_publish_flight_id`（`AUTO_INCREMENT >= 200000000`）、`flt_capacity_publish_flight`、`flt_capacity_income_version` 等，支持 5 模式甘特编排与 3 文件 ZIP 排班包导出。

- 9 个种子机场（flt_airport）：
  - 国内枢纽与航点：PVG（上海浦东国际机场，国内/直营 D/CM，始发截单 120h / 中转 168h / 国际 336h）、SHA（上海虹桥国际机场）、PEK（北京首都国际机场）、CAN（广州白云国际机场）、HGH（杭州萧山国际机场）、NKG（南京禄口国际机场）。
  - 国际航点：LAX（洛杉矶国际机场，I/IN）、FRA（法兰克福国际机场，I/CM）、NRT（东京成田国际机场，I/CM）。
- 2 条 RFS 卡车联运路线（flt_rfs_route）：PVG → HGH（运输耗时 3h，require_attachment = 1 强制托书附件）、PVG → NKG（运输耗时 4h，require_attachment = 1）。
- 4 条 PVG 联程衔接规则（flt_transit_connect_rule）：D → I 最短衔接 180 min、I → D 180 min、D → D 120 min、I → I 150 min。
- 7 条机型业载模板（flt_aircraft_payload_template）：

| 机型 | 航段 | 客货标识 | 最大业载重量（kg） | 最大业载体积（m³） | 旅客 / 行李扣减基准 |
|---|---|---|---|---|---|
| B77F | PVG → LAX | C（全货机） | 102000.000 | 612.000 | 无旅客扣减 |
| B77F | PVG → FRA | C（全货机） | 100000.000 | 600.000 | 无旅客扣减 |
| A359 | PVG → LAX | P（客机腹舱） | 18500.000 | 111.000 | 280 旅客，行李 4200.000 kg / 25.200 m³ |
| B789 | PVG → NRT | P（客机腹舱） | 15000.000 | 90.000 | 240 旅客 |
| A333 | PEK → PVG | P（客机腹舱） | 16000.000 | 96.000 | 260 旅客 |
| RFS | PVG → HGH | C（卡车航班） | 15000.000 | 75.000 | 无旅客扣减 |
| RFS | PVG → NKG | C（卡车航班） | 15000.000 | 75.000 | 无旅客扣减 |

- 14 天模拟航班动态（flt_dynamic_leg）：由 XXL-JOB flightScheduleGenerateHandler（默认 0 30 0 * * ?）滚动生成，实测基线 126 个动态航段，覆盖 9 条每日班期：CK221（PVG→LAX）、CK223（PVG→FRA）、MU583（PVG→LAX）、MU523（PVG→NRT）、MU5101（PEK→PVG）、MU5102（SHA→PEK）、FM9301（CAN→PVG）、CK9001（PVG→HGH RFS）、CK9002（PVG→NKG RFS）。

### 2.2 omni-pricing（52 张 prc_* 业务表）

通过 Liquibase 迁移 `pricing/0001` ~ `pricing/0007` 演进为完整的企业级航空货运运价域（全部 52 张 `prc_*` 业务表均纳入 `PricingTenantTablePolicy` 租户拦截，`sys_mq_message` 与 `sys_tenant_provision_receipt` 排除在外）：

- **基础产品、政策、阶梯与票证（7 表）**：`prc_product`、`prc_sales_policy`、`prc_rate_tariff`、`prc_agreement_quota`、`prc_awb_stock_range`、`prc_flight_cost`、`prc_event_inbox`
- **多态分组与全球基础配置（12 表，`0003`）**：`prc_group`、`prc_group_member`、`prc_weight_level`、`prc_weight_level_item`、`prc_density_level`、`prc_density_level_item`、`prc_uld_base_weight`、`prc_uld_base_weight_log`、`prc_line_min_weight`、`prc_agent_min_charge`、`prc_area_precision`、`prc_fx_rate`、`prc_serial_config`（含 30 天三跳汇率与 CAS 流水号）
- **二级模板、协议全生命周期与 3 表发布读模型（11 表，`0004`）**：`prc_rate_template_l1`、`prc_rate_template_l2`、`prc_agreement`、`prc_agreement_item`、`prc_agreement_price`、`prc_agreement_date_range`、`prc_agreement_base_price`、`prc_agreement_delete`、`prc_rate_published_group`、`prc_rate_published`、`prc_rate_published_price`
- **TACT、特货、杂费、单票调整、指导价与 4 类规则（13 表，`0005`）**：`prc_tact_rate`、`prc_special_cargo_rate`、`prc_extra_charge_rate`、`prc_awb_adjust_rate`、`prc_awb_additional_fee`、`prc_adjust_threshold`、`prc_guide_rate`、`prc_guide_gen_config`、`prc_rule_match_priority`、`prc_rule_bottom_match`、`prc_rule_tact_extra`、`prc_rule_linkage`、`prc_tact_period_lock`
- **算价引擎 v2 追踪、异常队列与累加池（3 表，`0006`）**：`prc_freight_calc_log`、`prc_rate_abnormal`、`prc_addup_pool`
- **考核量增强、三调整池与空舱违约金（6 表，`0007`）**：`prc_quota_period_item`、`prc_quota_awb_detail`、`prc_quota_adjust`、`prc_quota_relief`、`prc_penalty_rule`、`prc_penalty_record`

- 3 个航空货运产品（prc_product）：
  - GEN（标准普货）：允许特货 GEN,HEA,BIG
  - EXPRESS（东航快运）：允许特货 GEN,XPS,VAL
  - FRESH（东航冷链）：允许特货 PER,COL,ICE,AVI,GEN，限定品名 0008,0010
- 5 种销售政策（prc_sales_policy）：STD_112（112 普单，require_limit_flag = 0）、CONTRACT（112 协议包量，require_limit_flag = 1）、PM（112 邮件）、SPA_STD（SPA 联运）、ULD_XFER（112 集装器中转）。
- 8 条有效阶梯运价（prc_rate_tariff，币种 CNY，有效期 2026-01-01 ~ 2030-12-31）：

| 运价编码 | 政策 | 航段 | 适用代理人 | 计费重区间（kg） | 单价（CNY/kg） | 最低收费（CNY） |
|---|---|---|---|---|---|---|
| TF-PVG-LAX-N | STD_112 | PVG → LAX | 通用 | 0 ~ 44.999 | 45.0000 | 380.0000 |
| TF-PVG-LAX-Q45 | STD_112 | PVG → LAX | 通用 | 45 ~ 299.999 | 36.0000 | — |
| TF-PVG-LAX-Q300 | STD_112 | PVG → LAX | 通用 | 300 ~ 999.999 | 28.5000 | — |
| TF-PVG-LAX-Q1000 | STD_112 | PVG → LAX | 通用 | >= 1000 | 24.0000 | — |
| TF-PVG-LAX-BSA | CONTRACT | PVG → LAX | AGT001 | >= 100 | 22.5000 | 500.0000 |
| TF-PVG-LAX-PM | PM | PVG → LAX | 通用 | 全重量段 | 26.0000 | 300.0000 |
| TF-PEK-PVG-DOM | STD_112 | PEK → PVG（D） | 通用 | 全重量段 | 6.5000 | 80.0000 |
| TF-PVG-HGH-RFS | STD_112 | PVG → HGH（D） | 通用 | 全重量段 | 2.0000 | 50.0000 |

- 协议配额（prc_agreement_quota）：AGM-PVG-LAX-2026（代理人 AGT001，政策 CONTRACT，航段 PVG → LAX，WHOLEMON 月度包量，check_type = 03，月协议量 50000.000 kg，日计划量 5000.000 kg）。
- 3 段 112 运单号段（prc_awb_stock_range）：
  - 112-1000000 ~ 1099999：AGT001（IATA 0831234，国际 I）
  - 112-2000000 ~ 2099999：AGT001（国内 D）
  - 112-3000000 ~ 3099999：AGT002（IATA 0835678，国际 I）

### 2.3 omni-booking（51 张 bkg_* 业务表 + 5 张 MySQL 8 实时可用性视图）

通过 Liquibase 迁移 `booking/0001` ~ `booking/0010` 演进为全模态舱控执行内核（全部 51 张 `bkg_*` 业务表与 5 张实时视图均按租户隔离，`sys_mq_message` 与 `sys_tenant_provision_receipt` 排除在外），按子域划分：
- 规则与特征开关（7 表）：bkg_config_flag、bkg_embargo_rule、bkg_charter_cabin、bkg_approve_rule、bkg_auto_confirm_rule、bkg_preset_sp_switch、bkg_preset_sp_switch_detail
- 营销域权限、特货分组与业务授权规则（15 表，`0008`）：`bkg_marketing_dept`、`bkg_marketing_office`、`bkg_data_permission`、`bkg_user_setting`、`bkg_air_route_control`、`bkg_charter_company`、`bkg_spl_group`、`bkg_embargo_airport`、`bkg_license_agreement`、`bkg_participant_vip` 等
- 航班舱位控制与四层实时可用性视图（3 表 + 5 视图，`0007` & `0010`）：bkg_flight_quota、bkg_flight_sp_sale、bkg_flight_init_log + `v_child_ss_booked`、`v_flight_booked`、`v_sp_booked`、`v_sp_quota`、`v_routing_availability`（顶层父单双空守卫 + `GREATEST(父CFM, SUM(子SS))` 防双计 + `NULLIF` 防除零）
- 订舱主单与改单（6 表）：bkg_reservation、bkg_segment、bkg_attachment、bkg_history、bkg_change_request、bkg_change_detail
- 预配 CBA、操作台账与双粒度备注日志（7 表，含 `0009`）：bkg_cba_publish、bkg_cba_publish_leg、bkg_cba_publish_content、bkg_cba_flight_remark、bkg_cba_msg_log、`bkg_cba_flight_operation`、`bkg_cba_flight_remark_log`
- ULD/AWB 库容、货站拉货、超限大件与卡车包车（10 表，含 `0009`）：bkg_cargo_stock_uld、bkg_cargo_stock_awb、bkg_pull_goods_uld、bkg_pull_goods_item、`bkg_exceed_goods`、`bkg_exceed_goods_item`、`bkg_truck_order`、`bkg_truck_order_vehicle`、`bkg_truck_order_awb` 等
- 代理门户与收件箱（3 表）：bkg_agent_portal_user、bkg_portal_notification、bkg_event_inbox

- 6 项租户级特征开关（bkg_config_flag，默认均为 0/false）：
  - SPC_BOOKING_FLIGHT_DEP_SS：是否允许已起飞航班继续确认 SS
  - SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION：是否启用销售政策外部扩展校验
  - SPC_AGENT_TICKET_SKIP_VALIDATION：是否跳过代理运单号段校验
  - SPC_AGENT_TICKET_USE_INTERNAL：是否改用内部号段表替代外部校验
  - SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW：改单是否触发外部审批流
  - SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL：订舱是否触发外部审批流

下图对应 scripts/sql/seed/booking.sql 中 6 项 bkg_config_flag 租户级特征开关的正式种子声明：

![booking.sql 中 6 项 bkg_config_flag 特征开关种子证据](images/zh-CN/evidence-cargo-booking-flags-sql.png)
- 种子业务规则与实测初始化规模：
  - 禁运规则：全航线禁运爆炸品示例（特货码 REX）
  - 包舱规则：CK221 PVG → FRA 归属 CEAIR_CHARTER_CO
  - 机场自动确认规则：PEK → PVG MU5101 STD_112 GEN（优先级 1）
  - 实测空间初始化：95 条 bkg_flight_quota 航班舱位池记录与 400 条 bkg_flight_sp_sale 政策可售开关记录。

---

## 3. 七阶段端到端业务流程与实测数据链路

```mermaid
flowchart LR
    S1["1. 运力与舱位初始化\nflightScheduleGenerateHandler\n126 航段 → 95 舱位池"] --> S2["2. 订舱建单与 12 步校验\nRES-873AA5FA-1 / 112-10254462\n150kg × 36 = 5400 CNY"]
    S2 --> S3["3. 5 面板批复与双向改配\nRES-2451E988-2 无单号大舱\n校验 blnUld=2(PMC) 批复 SS"]
    S3 --> S4["4. 120% 无单号配舱分票\nSUB-4CFA4851-C 550kg → SS\nSUB-A3EC2492-D 200kg → NN"]
    S4 --> S5["5. 四策略改单与拆单\nCHG-8CB882C6-5 件数直通 AGREED\nCHG-7C1D393D-0 备注拆单 APPLYING"]
    S5 --> S6["6. CBA 预配发布与 FBL/4\nCK221 / 2026-12-27 v1\n112 件 / 1350kg / 载运率 1.32%"]
    S6 --> S7["7. 货站拉货与次日收益滚动\nPULL-D153572F 补班 12-28\n5400 CNY 滚入次日 pullGoodsFee"]
```

### 阶段 1：运力排班与舱位池自动初始化

1. omni-flight 定时任务 flightScheduleGenerateHandler 根据 7 条机型业载模板生成未来 14 天航班动态（实测 126 个航段）与初始业载，并通过 Transactional Outbox 发出 flight.dynamic.changed.v1。
2. omni-booking 消费 flight.dynamic.changed.v1（经 bkg_event_inbox 去重），结合 bkg_preset_sp_switch 预设政策开关模板，自动为可售航班初始化 bkg_flight_quota（实测 95 条）与 bkg_flight_sp_sale（实测 400 条），同时写入 bkg_flight_init_log。
3. 航控员也可在「舱位预设与初始化」页手动调整单班可售重量、体积、ULD 与各政策开关。

### 阶段 2：订舱建单与 12 步串行校验引擎

POST /api/booking/reservations 执行 BookingValidationEngine 的 12 步强校验链：
1. 基础字段与件重体合法性校验；
2. 运单类型分支校验：有单号（awb_type = B）执行 IATA 模 7 校验并远程调用 omni-pricing 核验 112 号段归属与未重复占用（如 112-10254462 命中 AGT001 的 112-1000000~1099999 国际段）；
3. 禁运规则拦截（如特货码含 REX 时立即阻断）；
4. 机场开放与共享截单时长校验（读取 flt_airport 与 flt_airport_share_config）；
5. 多航段联程最短衔接时间校验（读取 flt_transit_connect_rule，如 PVG D→I 要求 >= 180 min）；
6. 代理人信用等级与黑名单实时校验（同步调用 omni-crm /api/internal/crm/customer-rating/query）；
7. 产品—特货—品名组合校验（同步调用 omni-pricing）；
8. 包舱保护校验（如 CK221 PVG→FRA 非 CEAIR_CHARTER_CO 不可抢占包舱）；
9. 审批策略与可售政策开关校验（读取 bkg_flight_sp_sale 与 bkg_approve_rule）；
10. RFS 卡车联运自动补段与附件强制（命中 PVG→HGH/PVG→NKG 且 require_attachment = 1 时强制要求托书附件，否则事务回滚）；
11. 协议配额校验（CONTRACT 政策核验 AGM-PVG-LAX-2026 月度/日计划余量）；
12. 实时计费（调用 omni-pricing /api/internal/pricing/calculate-rate）与自动确认判定（命中 bkg_auto_confirm_rule 如 PEK→PVG MU5101 STD_112 GEN 且余量充足则直接置 SS，否则入池 NN 待批复）。

- 全栈实测样例：订舱单 RES-873AA5FA-1（运单 112-10254462，awb_type = B，航线 PVG → LAX，航班 CK221，150.000 kg，政策 STD_112）自动命中 TF-PVG-LAX-Q45（36.0000 CNY/kg），计算运费 5400.0000 CNY。

### 阶段 3：5 面板批复工作台与双向改配

- 5 面板聚合视图（GET /api/booking/approve/board）：围绕目标航班/日期一次性返回（1）舱位与业载概览、（2）待批复与已批复订舱列表、（3）收益汇总（含次日滚动拉货收益 pullGoodsFee）、（4）政策可售开关、（5）航班备注与 CBA 发布状态。
- 无单号大舱 blnUld 硬阻断：无单号母单（awb_type = A）在批复 SS 时，若未填写板箱结构（blnUld）会被后端硬拦截；补填后方可转 SS。
  - 全栈实测样例：母单 RES-2451E988-2（awb_type = A，PVG → LAX，50 件 / 500.000 kg，命中 TF-PVG-LAX-Q300 28.5000 CNY/kg，运费 14250.0000 CNY）先在空 blnUld 下被拒，填写 2(PMC) 后成功批复 SS。
- 双向改配（POST /api/booking/approve/transfer-flight）：支持将主单从原航班改配至目标航班，同步扣减新航班舱位、回补原航班舱位，并在 bkg_history 保留完整原航班/目标航班对比留痕。

下图展示了航控员在 5 面板订舱批复工作台中同步审阅舱位业载、待批复清单、收益汇总与政策开关的实际界面：

![航空货运 5 面板订舱批复工作台界面](images/zh-CN/booking-approve-board.png)

### 阶段 4：无单号 120% 配舱分票

已批复 SS 的无单号母单（awb_type = A）可通过 POST /api/booking/allocate 拆分为多张带真实 112 运单号的子单：
- 120% 弹性自动确认规则：累计分票重量不超过母单批复重量 120% 时，子单自动继承 SS 确认状态；超出 120% 阈值的子单不丢弃，而是自动降级为 NN 进入航控二次批复。
- 全栈实测样例：基于 RES-2451E988-2（批复 500.000 kg，120% 上限 600.000 kg）：
  1. 子单 SUB-4CFA4851-C（112-10254484，40 件 / 550.000 kg，累计 550.000 <= 600.000 kg）自动置 SS，按 28.5000 CNY/kg 计费 15675.0000 CNY；
  2. 子单 SUB-A3EC2492-D（112-10254495，20 件 / 200.000 kg，累计 750.000 > 600.000 kg）自动置 NN，按 36.0000 CNY/kg 计费 7200.0000 CNY。

### 阶段 5：四策略改单引擎与独立事务失败留痕

POST /api/booking/changes 支持 4 种改单策略：FLIGHT_EDIT（原航班修改）、CANCEL_ALL（整单取消）、SPLIT_EDIT（拆单修改）、REBOOK（重订）。
- 混合变更自动拆单：当 FLIGHT_EDIT 同时包含“仅件数/密度微调”与“需人工审核字段（如备注/品名/航段）”时，引擎自动拆分为两条改单记录——件数/密度直接生效（AGREED），需审核字段落为 APPLYING 待航控审批。
  - 全栈实测样例：对同一订舱提交件数 10 → 12 与备注修改，引擎拆出 CHG-8CB882C6-5（AGREED，系统留痕「数量/密度修改已直接生效并留痕」）与 CHG-7C1D393D-0（APPLYING，由航控审批通过）。
- 失败留痕事务边界：改单审批或执行抛出业务异常时，通过 Propagation.REQUIRES_NEW 独立事务将失败原因持久化至 bkg_history，确保主事务回滚后仍可审计追溯。

### 阶段 6：预配（CBA）发布与 FBL/4 报文

- 航控员在「预配管理（CBA）」页针对指定航班日期汇总全部已确认 SS 货源，填写航班备注并点击发布（POST /api/booking/cba/publish），系统生成递增版本号的 bkg_cba_publish / bkg_cba_publish_leg / bkg_cba_publish_content 快照，同步计算载运率并生成标准 IATA FBL/4 报文持久化到 bkg_cba_msg_log。
- 全栈实测样例：CK221 / 2026-12-27 发布 v1 版本，汇总 112 件 / 1350.000 kg，按 B77F 102000.000 kg 最大业载计算载运率 1.32%，生成完整 FBL/4 报文记录。

### 阶段 7：货站拉货、补班与次日收益滚动

- 当航班因超载、减载或货站交运异常无法拉运已确认运单时，执行拉货登记（POST /api/booking/pull-goods）并指定补班航班与日期：系统写入 bkg_pull_goods_item，回退原航班装载统计，并在补班日期的批复看板中自动将该票运费累计至 pullGoodsFee，确保次日航控收益决策不漏算。
- 全栈实测样例：PULL-D153572F 将 112-10254462（12 件 / 150.000 kg）从 CK221 / 2026-12-27 拉货并补至 CK221 / 2026-12-28，运费 5400.0000 CNY 精准滚入 2026-12-28 批复看板 pullGoodsFee。

### 外围协同通道

- 代理人门户（/agent-portal + /api/booking/portal/）：独立工作台路由，通过 bkg_agent_portal_user 将当前账号绑定至代理人（如 AGT001 / SH0001），提供代理侧自助建单、我的订舱、改单申请与 bkg_portal_notification 状态回执通知。
- 开放接口（/api/booking/open/）：面向外部 ERP/货代系统提供标准订舱创建与状态查询通道，共用 BookingValidationEngine 校验内核。

---

## 4. 跨服务通信、Outbox 事件与定时任务

| 交互方向 | 通信方式 | 主题 / 接口路径 | 幂等与可靠性保障 |
|---|---|---|---|
| omni-flight → omni-booking | 异步 Outbox（RocketMQ） | `flight.dynamic.changed.v1` / `flight.capacity.published.v1` | 发送端 sys_mq_message 事务发件箱（含精确 `changeCodes`）；消费端 bkg_event_inbox 唯一事件 ID 去重 |
| omni-booking → omni-pricing | 异步 Outbox（RocketMQ） | booking.quota.usage.v1（消费者 bookingQuotaUsageFunction） | 消费端 prc_event_inbox 去重更新协议配额已用重量 |
| omni-booking → omni-flight | 同步 OpenFeign | /api/internal/flight/**（机场、RFS、联程、动态、业载、机型货舱门上限） | X-Internal-Token 鉴权，读多写少 |
| omni-booking → omni-pricing | 同步 OpenFeign | /api/internal/pricing/**（产品、政策、算价、协议、号段） | 订舱校验与改单重算实时强一致 |
| omni-booking → omni-crm | 同步 OpenFeign | /api/internal/crm/customer-rating/query | 实时校验代理人信用等级与黑名单 |
| omni-flight XXL-JOB | 定时任务 | `flightScheduleGenerateHandler`（0 30 0 * * ?）、`flightSingleRouteRefreshHandler`、`flightSeasonGenerateHandler`、`flightSeasonHbdAutoGenerateHandler` + `mqRelayHandler` | @XxlJob + @SystemJobMeta 双注解自动注册 |
| omni-workflow → omni-pricing | 异步 Outbox（RocketMQ） | workflow-domain-event（消费者 pricingWorkflowCompletionFunction） | `prc_event_inbox` + `publishTime != null` 双重幂等，审批通过后原子发布 3 表读模型或生效已发布协议删除 |
| omni-pricing → omni-workflow | 同步 OpenFeign | /api/internal/workflow/model-version/current & /process-instance/start | 零 Flowable 依赖，驱动 `PRICING_AGREEMENT` 与 `PRICING_AGREEMENT_DELETE` 审批流 |
| omni-pricing XXL-JOB | 定时任务 | `guideGenerateJobHandler`、`quotaFlightAdjustJobHandler`、`quotaCheckCalcJobHandler` + `mqRelayHandler` | 全部声明 `@XxlJob` + `@SystemJobMeta` 双注解自动注册 |
| omni-booking XXL-JOB | 定时任务 | mqRelayHandler | 自动中继 `omni_booking.sys_mq_message` 待投递消息 |

---

## 5. 权限模型与前端入口

- 权限编码总数：114 项（原有 66 项 + `auth/0054` 运价增强 4 菜单 21 操作权限 + `auth/0055` 运力舱控增强 9 菜单 14 操作权限，涵盖 `flight:actype:*`、`flight:season:*`、`flight:pool:*`、`flight:plan:*`、`flight:execution:*`、`booking:availability:*`、`booking:exceed:*`、`booking:truck:*`、`booking:marketing:*`），全量授予 `SUPER_ADMIN` 与 `CARGO_CONTROLLER`，对 `CARGO_AGENT` 零授权。
- 内置角色：CARGO_CONTROLLER（航空货运航控员，涵盖航班/运力编排/运价/舱位/批复/改单/CBA/拉货/超限/包车全管理权）与 CARGO_AGENT（货运代理人，仅授权代理门户与自助订舱操作，访问后台管理接口均返回 403）。
- 前端工作台归属域：cargo-ops（航空货运），归集 ['booking', 'flight', 'pricing'] 三个模块，含 30 个后台管理页面 + 独立 /agent-portal 门户页：
  - 航班运力（8 页）：航班运力概览、机场与联运规则、航班动态与业载、机型与货舱门（`/flight/actype`）、航季与 SCR-SSIM（`/flight/season-scr`）、闭环航线与运力池（`/flight/pool-plan`）、甘特运力编排（`/flight/capacity-plan`）、80% 时刻执行率（`/flight/execution-rate`）
  - 运价与配额（8 页）：运价配额概览、运价与政策管理、协议配额管理（5 页签全景台）、运单号段管理、运价基础配置（6 页签）、模板与协议运价、TACT 特货与杂费（6 页签）、算价工作台与追踪（含 6 页签诊断与票面开关）
  - 订舱核心（14 页）：订舱工作台概览、舱位预设与初始化、订舱单管理、订舱批复工作台（5 面板 4 维泡重比与万元边际贡献）、无单号配舱分票、订舱改单审核、审批与特征规则、预配管理（CBA，含 PDF/CSV 导出）、货站拉货补班（含 `BULK` 置底 ULD 分组）、ULD 中转与库容、实时航线可用舱位（`/booking/availability`）、超限大件货物（`/booking/exceed-goods`）、卡车包车调度（`/booking/truck`）、营销域航线授权（`/booking/marketing-auth`）

---

## 6. 关联文档

- 日常界面操作与分章实操见 [航空货运订舱总览与七阶段全景](wiki/usage-cargo.md)、[航班运力与运价配额准备](wiki/usage-cargo-capacity-pricing.md)、[订舱建单、5 面板批复与分票](wiki/usage-cargo-booking-approve.md)、[改单审核、CBA 预配与拉货补班](wiki/usage-cargo-change-cba-pull.md)、[代理人门户与审批特征规则](wiki/usage-cargo-portal-rules.md)。
- 架构原理与核心引擎拆解见 [三服务拆分与舱位同步](wiki/cargo-architecture-three-services.md)、[12 步校验引擎与实时算价](wiki/cargo-validation-and-pricing-engine.md)、[5 面板批复、120% 分票与改单](wiki/cargo-approval-allocation-and-change.md)、[CBA 预配、FBL/4 与拉货收益](wiki/cargo-cba-fbl-and-pull-goods.md)、[代理门户、OpenAPI 与开关](wiki/cargo-portal-openapi-and-flags.md)、[运力 SSOT、航季 SCR-SSIM、5 模式甘特编排与四层实时舱位视图](wiki/cargo-capacity-season-scr-and-gantt.md)。
- 平台微服务架构、数据库目录与 Outbox 清单见 [系统架构](architecture.md)。
- Gateway 32 条路由与内部拦截规范见 [API 契约](api-contract.md)。
- Transactional Outbox 投递与死信重试机制见 [消息可靠性规范](mq-reliability.md)。
- 上游客户评级归属服务见 [CRM 领域文档](crm.md)。
