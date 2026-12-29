# 4. 航空货运四层架构全景、87 表边界与 91 项权限治理

前面 3 篇零基础导读把航司的“全货机与客机腹舱、泡重与计费重、112 运单模 7、无单号 120% 配舱分票、CBA FBL/4 与拉货收益滚动”全部讲透。本文作为 **航空货运专题（WIKI-17）** 的全局总纲架构篇，按 **L4 业务架构 → L5 应用架构 → L6 数据架构 → L7 技术架构** 完整收口 `omni-flight`（8115）+ `omni-pricing`（8116）+ `omni-booking`（8117）+ `omni-crm`（8104 评级）+ `omni-workflow`（8103 运价审批）的 **87 张业务表、21 个后台管理页 + 独立代理门户与 91 项细粒度权限** 的完整蓝图。

---

## 一、L4 业务架构：五大核心能力域与 7 阶段闭环地图

航空货运是一场围绕 **“稀缺腹舱/货机时空运力最大化变现”** 的精密协同战。Omni-Stack 将全部航司货运能力划分为五大自治业务域：

| 业务能力域 | 负责服务 | 前端入口（21 管理页 + 门户） | 核心业务价值 |
|---|---|---|---|
| **1. 运力与排班域** | `omni-flight`（8115） | 3 页：运力概览、机场与联运规则、航班动态与业载 | 按全货机/客机腹舱/RFS 卡车 7 类机型模板每日滚动生成 14 天动态航段，自动扣除客机旅客与行李重量 |
| **2. 运价引擎 v2 与配额域** | `omni-pricing`（8116） | 8 页：运价概览、运价政策、5 页签协议配额、112 号段、6 页签基础配置、模板与协议运价、6 页签 TACT/特货/杂费、算价工作台与追踪 | 承接二级模板、协议审批发布（3 表读模型）、6 步短路/9 步过滤/12 套计费公式、三跳汇率、6 页签诊断、票面开关、考核量与空舱违约金、`.xlsx` 两阶段导入 |
| **3. 订舱批复与改单域** | `omni-booking`（8117） | 7 页：订舱概览、舱位预设、订舱管理、5 面板批复台、120% 无单号分票、改单审核、审批特征规则 | 12 步串行强校验、无单号大舱 `blnUld` 硬阻断、120% 弹性自动确认与超额降级 `NN`、四策略混合改单自动拆单 |
| **4. 预配 CBA 与拉货补班域** | `omni-booking`（8117） | 3 页：预配管理（CBA）、货站拉货补班、ULD 中转与库容 | 汇总 `SS` 货源发布递增版本 CBA 快照、生成标准 IATA `FBL/4` 报文、拉货补班并将运费精确滚入次日 `pullGoodsFee` |
| **5. 代理生态与信用风控域** | `omni-booking` + `omni-crm` | 独立 `/agent-portal` + OpenAPI `/api/booking/open/**` | 代理人自助订舱/改单/站内回执；同步核验 `omni-crm` 代理人信用等级与黑名单；`CARGO_AGENT` 严禁越权访问后台运价与航控接口 |

### 91 项细粒度权限与角色边界

航空货运全栈共治理 **91 项 RBAC 权限**（初始 66 项 + 运价增强 `auth/0054` 新增 4 菜单与 21 操作权限，覆盖 `pricing:master:*`、`pricing:agreement:*`、`pricing:tact:*`、`pricing:extra:*`、`pricing:adjust:*`、`pricing:guide:*`、`pricing:rule:*`、`pricing:calc:*`、`pricing:quota:relief/penalty`、`pricing:import:execute`）：
- **`SUPER_ADMIN` / `CARGO_CONTROLLER`（航控与运价管理员）**：全量授权 91 项权限；
- **`CARGO_AGENT`（外部货运代理人）**：仅授权 `/agent-portal` 自助订舱、我的订单与改单申请，访问任意后台运价或批舱管理端点一律返回 `403`。

---

## 二、L5 应用架构：3+2 微服务协同、同步校验 × 异步 Outbox 拓扑

```mermaid
flowchart TB
    subgraph Entry["前端与外部接入"]
        AdminUI["工作台 cargo-ops (21 管理页)"]
        PortalUI["独立代理人门户 /agent-portal"]
        OpenAPI["外部货代 ERP /api/booking/open/**"]
    end

    GW["omni-gateway :8102<br/>3 外部路由 + 3 内部拦截 (no://op 404)"]

    subgraph Cargo["航空货运三核心服务"]
        FLT["omni-flight :8115<br/>7 张 flt_* 表<br/>flightScheduleGenerateHandler"]
        PRC["omni-pricing :8116<br/>52 张 prc_* 表<br/>3 运价定时任务 + 双层缓存"]
        BKG["omni-booking :8117<br/>28 张 bkg_* 表<br/>12 步校验 + 5 面板 + CBA + 拉货"]
    end

    subgraph Platform["平台协同服务"]
        CRM["omni-crm :8104<br/>crm_customer_rating 信用评级"]
        WF["omni-workflow :8103<br/>PRICING_AGREEMENT / DELETE 审批"]
        MQ["RocketMQ + XXL-JOB"]
    end

    AdminUI --> GW
    PortalUI --> GW
    OpenAPI --> GW
    GW --> FLT
    GW --> PRC
    GW --> BKG

    BKG -->|"同步 Feign: 机场/RFS/MCT/动态"| FLT
    BKG -->|"同步 Feign: 产品/号段/算价 v2"| PRC
    BKG -->|"同步 Feign: 黑名单/信用评级"| CRM
    PRC -->|"同步 Feign: 幂等启动协议审批"| WF

    FLT -->|"Outbox: flight.dynamic.changed.v1"| MQ --> BKG
    BKG -->|"Outbox: booking.quota.usage.v1"| MQ --> PRC
    WF -->|"Outbox: workflow-domain-event"| MQ --> PRC
```

### 四项 XXL-JOB 业务定时任务 + 三服务 Outbox 中继
- **`omni-flight`**：`flightScheduleGenerateHandler`（默认每日 `00:30` 滚动生成 14 天 126 个航段）+ `mqRelayHandler`；
- **`omni-pricing`**：`guideGenerateJobHandler`（批量生成指导价）、`quotaFlightAdjustJobHandler`（航班变动自动重算协议配额）、`quotaCheckCalcJobHandler`（周期核算考核量与空舱违约金）+ `mqRelayHandler`；
- **`omni-booking`**：`mqRelayHandler`（投递协议配额占用与业务事件）。

---

## 三、L6 数据架构：87 张业务表分层聚合与核心 ER 模型

航空货运三库共包含 **87 张业务表**（`omni_flight` 7 表 + `omni_pricing` 52 表 + `omni_booking` 28 表），全部按前缀纳入各自 `TenantLine` 租户拦截，且明确排除 `sys_mq_message` 与 `sys_tenant_provision_receipt`：

| 独立库与规模 | 迁移演进与子域分组 |
|---|---|
| **`omni_flight`（7 表）** | 机场与共享截单（2）、RFS 路线与联程 MCT（2）、机型模板与 14 天动态业载（3） |
| **`omni_pricing`（52 表，`0001`~`0007`）** | 基础产品/政策/阶梯/号段/成本（7）、多态分组/ULD 基重/区域精度/30 天三跳汇率（12）、二级模板/协议全生命周期/3 表发布读模型（11）、TACT/特货/杂费/单票调整/指导价/4 规则（13）、算价 v2 追踪/异常队列/累加池（3）、5 页签考核量/调整减免/违约金（6） |
| **`omni_booking`（28 表）** | 规则与 6 特征开关（7）、航班舱位池与初始化日志（3）、订舱主单/航段/附件/历史/改单（6）、CBA 预配发布与 `FBL/4` 报文（5）、ULD/AWB 库容与拉货补班（4）、代理门户与收件箱（3） |

### 核心聚合与跨服务关联（ER）

```mermaid
erDiagram
    flt_dynamic_leg ||--o{ bkg_flight_quota : "initializes_via_outbox"
    bkg_flight_quota ||--o{ bkg_flight_sp_sale : "controls_policy_sale"
    prc_agreement ||--o{ prc_rate_published : "publishes_read_model_on_approval"
    prc_rate_published ||--o{ prc_freight_calc_log : "evaluated_by_engine_v2"
    bkg_reservation ||--o{ bkg_segment : "has_legs"
    bkg_reservation ||--o{ bkg_reservation : "120pct_master_to_sub"
    bkg_reservation ||--o{ bkg_change_request : "mutated_by_4_strategies"
    bkg_reservation ||--o{ bkg_cba_publish_content : "snapshotted_in_cba"
    bkg_cba_publish ||--o{ bkg_cba_msg_log : "emits_iata_fbl4"
    bkg_reservation ||--o{ bkg_pull_goods_item : "rolls_pullGoodsFee_next_day"

    bkg_reservation {
        bigint id PK
        bigint tenant_id
        varchar booking_no UK
        char awb_type "A=无单号大舱, B=有单号"
        varchar active_awb_key UK "活跃 112 单号防并发冲突"
        varchar bln_uld "无单号批 SS 必填板箱结构"
        decimal chargeable_weight
        decimal total_freight
        varchar status "NN/SS/CANCELLED"
    }
    prc_rate_published {
        bigint id PK
        bigint tenant_id
        bigint agreement_id FK
        varchar origin_code
        varchar dest_code
        datetime publish_time "幂等发布门闩"
    }
    prc_freight_calc_log {
        bigint id PK
        bigint tenant_id
        varchar trace_no UK "6 页签诊断追踪号"
        varchar hit_source "AGREEMENT/TACT_N/ADJUST_ZQ"
        decimal final_freight
    }
```

---

## 四、L7 技术架构：高并发算价缓存、事务边界与六大租户开关

### 4.1 算价引擎 v2 高可用三板斧（`omni-pricing`）
1. **双层缓存 + 单飞 + 熔断（`PricingTwoLevelCache`）**：3 表发布读模型走 Caffeine L1 + Redis L2（带随机抖动 TTL 防雪崩），并发穿透由 `CompletableFuture` 单飞合并；连续 **5 次 Redis 故障自动熔断 30 秒**降级本地计算，绝不让 Redis 抖动拖垮航司订舱主干；变更在数据库事务 `afterCommit` 后借 Redis Pub/Sub（`prc:cache:evict`）全节点即时失效。
2. **国内票面开关实时同步（`FaceChargeSwitchService`）**：Redis Pub/Sub（`prc:switch:face_charge:sync`）+ 本地 `AtomicBoolean` 双写协同，扣减前锁定金额精度 `scale` 并联动重算汇率折算额。
3. **零漂移联运分摊与异常自愈**：多段联运运费由 `IncomePreallocationKeeper` 按比例分摊并将全部尾差精确归拢至末段；因缺汇率（`NO_FX_RATE`）或无价失败时落盘 `prc_rate_abnormal`，补齐配置后一键重算恢复为 `RESOLVED`。

### 4.2 订舱核心强一致与审计边界（`omni-booking`）
1. **活跃运单号唯一防重**：`bkg_reservation.active_awb_key` 在数据库层拦截同一 112 运单号并发重复建单，前置叠加 IATA 模 7 算法与 `omni-pricing` 号段归属实时校验。
2. **`Propagation.REQUIRES_NEW` 独立事务失败留痕**：改单审批或执行抛出业务异常回滚主事务时，通过独立新事务将失败原因与上下文持久化到 `bkg_history`，保证事后 100% 可审计追溯。
3. **6 项租户级特征开关（`bkg_config_flag`，默认全 `0`）**：支持按航司租户动态开关已起飞航班继续确认（`SPC_BOOKING_FLIGHT_DEP_SS`）、销售政策外部校验、代理票证跳过/内部号段替换、以及是否将订舱/改单接入外部 `omni-workflow` 审批流，保持零 Flowable 侵入内核的灵活演进。

---

## 延伸阅读

- [5. 三服务拆分、87 表边界与排班舱位同步](./cargo-architecture-three-services.md)
- [6. 12 步串行校验引擎与实时阶梯算价](./cargo-validation-and-pricing-engine.md)
- [7. 5 面板批复、120% 无转有分票与四策略改单](./cargo-approval-allocation-and-change.md)
- [8. CBA 预配发布、FBL/4 报文与拉货次日收益](./cargo-cba-fbl-and-pull-goods.md)
- [9. 代理人门户、OpenAPI 与六项租户特征开关](./cargo-portal-openapi-and-flags.md)
- [航空货运订舱域工程事实](../cargo-booking.md)
