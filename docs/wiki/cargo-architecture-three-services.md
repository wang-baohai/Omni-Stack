# 5. 三服务拆分、144 表边界与排班舱位同步

> 刚开始了解航空货运？如果还不熟悉“全货机与客机腹舱、泡重与计费重、112 运单模 7、无单号大舱 120% 分票、CBA FBL/4 与拉货收益滚动”等行业常识，建议先读本专题开头的 3 篇零基础导读：[1. 从零认识航空货运与行业语言](cargo-fundamentals-basics.md) → [2. 订舱批舱为什么复杂：算账与风控](cargo-fundamentals-mechanics.md) → [3. 航空货运数字化演进与未来方向](cargo-fundamentals-evolution.md)，再进入本篇的微服务架构拆解。

从物理和商业现实来看，航空货运同时横跨三类截然不同的工作负载：**上游排班**（每天按全货机/客机腹舱/RFS 模板批量刷新未来 14 天可售运力，属低频批处理、读多写少）、**运价与票证**（阶梯运价、协议包量与 112 运单号段需要极高频实时强一致核验，且政策需独立发版）以及**订舱批舱与装机收口**（高并发短事务、强状态机与完整审计留痕）。如果把三者硬塞进同一个单体服务和同一张大库里，每天凌晨批量刷新 14 天排班时就会与白天高频订舱锁表打架，运价调整也会迫使订舱核心停机发布。

因此，Omni-Stack 采用 `omni-flight`（8115）+ `omni-pricing`（8116）+ `omni-booking`（8117）+ `omni-crm`（8104 增量评级）的三服务协同架构，将全栈 **144 张业务表 + 5 张 MySQL 8 实时可用性视图**（运力重构后的 `flt_*` 41 表 + 运价引擎 v2 增强后的 `prc_*` 52 表 + 舱控全模态增强后的 `bkg_*` 51 表与 5 视图，另含 `crm_customer_rating`）按领域自治拆分，并通过“同步 OpenFeign + 异步 Outbox/Inbox”实现松耦合强一致闭环。

## 一、为什么必须拆成三个独立微服务

| 微服务 | 端口（HTTP / 管理 / Job） | 数据库与表前缀 | 变更频率与读写特征 | 核心职责 |
|---|---|---|---|---|
| omni-flight | 8115 / 19915 / 9915 | omni_flight / `flt_*`（41 表，`0001`~`0006`） | 每日定时批量生成 + 航季甘特编排发布、读多写少 | SSOT 两表动态（$C_n^2$ 逻辑航段 + 8 态融合）、机场/RFS/MCT、机型货舱门、IATA 航季与 SCR-SSIM、80% 执行率、闭环航线与日池、5 模式甘特编排与 3 文件 ZIP |
| omni-pricing | 8116 / 19916 / 9916 | omni_pricing / prc_*（52 表，`0001`~`0007`） | 政策/模板协议低频审批发布、高频双层缓存实时算价与号段核验 | 多态分组/基重/三跳汇率、二级模板与协议审批（3 表读模型）、TACT/特货/杂费/单票调整/指导价、算价引擎 v2 与 6 页签诊断、5 页签考核量与违约金、112 票证号段 |
| omni-booking | 8117 / 19917 / 9917 | omni_booking / `bkg_*`（51 表 + 5 实时视图，`0001`~`0010`） | 高并发短事务、强状态机与审计留痕 | 四层实时可用性视图、15 表营销权限规则、12 步校验（15 项精修）、5 面板批复（4 维泡重比/万元边际贡献）、120% 实时 SQL 分票、四策略改单、全模态 CBA/FBL/4、拉货、超限大件、包车调度与门户 |
| omni-crm（增量） | 8104 / 19904 / 9904 | omni_crm / crm_customer_rating（+1 表） | 客户信用集中治理、只读同步查询 | 代理人信用评级与黑名单实时核查 |

```mermaid
flowchart LR
    GW["omni-gateway (8102)<br/>3 条外部路由 + 3 条内部屏蔽路由"] --> FLT["omni-flight (8115)<br/>41 张 flt_* 表"]
    GW --> PRC["omni-pricing (8116)<br/>52 张 prc_* 表"]
    GW --> BKG["omni-booking (8117)<br/>51 张 bkg_* 表 + 5 实时视图"]
    FLT -- "Outbox: flight.dynamic.changed.v1" --> BKG
    BKG -- "Outbox: booking.quota.usage.v1" --> PRC
    PRC -- "同步 Feign + Outbox 回调" --> WF["omni-workflow (8103)<br/>PRICING_AGREEMENT / DELETE"]
    BKG -- "同步 Feign (X-Internal-Token)" --> FLT
    BKG -- "同步 Feign (X-Internal-Token)" --> PRC
    BKG -- "同步 Feign: customer-rating" --> CRM["omni-crm (8104)<br/>crm_customer_rating"]
```

在云控制台工作台「应用目录」中，三服务被聚合在独立的 cargo-ops（航空货运） 业务域下，业务人员无需感知底层微服务边界即可一站式流转：

![工作台应用目录中的航空货运三服务聚合视图](../images/zh-CN/cargo-workspace-catalog.png)

## 二、租户隔离、网关防线与内部通道边界

1. 按业务表前缀精准启用 TenantLine：三服务分别只对 flt_*、prc_*、bkg_* 注入 tenant_id 条件；sys_mq_message 与 sys_tenant_provision_receipt 明确排除在租户拦截外，保证 Outbox 中继 mqRelayHandler 跨租户扫描与租户初始化回执全局可读。
2. Gateway 外部开放与内部零暴露：omni-gateway 显式配置 /api/flight/、/api/pricing/、/api/booking/ 3 条外部业务路由，同时配置 block-internal-flight、block-internal-pricing、block-internal-booking（no://op + HTTP 404）彻底阻断外网访问 /api/internal/。内部 Feign 调用全部携带 X-Internal-Token 并在服务内校验。
3. 安全与审计基线：全量外部写端点声明 @PreAuthorize（共 **114 项细粒度权限**：原 66 项 + `auth/0054` 运价增强 4 菜单 21 权限 + `auth/0055` 运力舱控增强 9 菜单 14 权限，覆盖 30 个后台管理页面，全量授予 `SUPER_ADMIN` 与 `CARGO_CONTROLLER`，对 `CARGO_AGENT` 零授权）与 @OperLog，并实现 XssConfigProvider SPI 接入平台三层 XSS 防护。

## 三、从 14 天排班到 95 班舱位池的异步初始化链路

航空货运运力准备由 XXL-JOB 与 Transactional Outbox 串联，彻底避免跨库分布式事务（XA）：

```mermaid
sequenceDiagram
    participant JOB as XXL-JOB<br/>flightScheduleGenerateHandler
    participant FLT as omni-flight (omni_flight)
    participant RELAY as Outbox 中继<br/>mqRelayHandler
    participant BKG as omni-booking (omni_booking)

    JOB->>FLT: 每日 00:30 触发（或页面手工触发）
    FLT->>FLT: 按 7 套机型模板幂等生成未来 14 天航段 (126 航段)
    FLT->>FLT: 同本地事务写入 sys_mq_message<br/>(flight.dynamic.changed.v1)
    RELAY-->>BKG: 异步投递 RocketMQ（至少一次）
    BKG->>BKG: 写 bkg_event_inbox 唯一键去重
    BKG->>BKG: 结合 bkg_preset_sp_switch 初始化<br/>bkg_flight_quota (95 班) + bkg_flight_sp_sale (400 开关)
    BKG->>BKG: 记录 bkg_flight_init_log 审计初始化轨迹
```

- 上游动态排班视图：由 flightScheduleGenerateHandler 按机型最大业载（全货机 B77F 102000 kg / 612 m³；客机腹舱 A359 自动扣除 280 旅客及 4200 kg 行李）滚动生成未来 14 天航段，也支持在页面点击一键幂等补齐或临时换机型：

![航班动态与仿真排班实景：14 天 126 个航段与一键排班生成入口](../images/zh-CN/flight-schedule.png)

- 下游舱位池与政策开关视图：omni-booking 消费事件经 bkg_event_inbox 幂等去重后自动落地舱位池与政策可售开关；遇到紧急换机型或预设策略调整时，航控员也可通过「舱位预设与重建」按单班或按机场手工重建：

![舱位预设与重建实景：展示自动初始化后的每日航班舱位配额与开放政策](../images/zh-CN/booking-space-preset.png)

## 四、同步调用与异步 Outbox 的取舍原则

| 交互场景 | 采用通信模式 | 核心原因 |
|---|---|---|
| 排班变动 → 初始化/刷新舱位池 | 异步 Outbox（flight.dynamic.changed.v1） | 排班生成属批量吞吐场景，不能因订舱瞬时抖动阻塞运力发布 |
| 订舱确认 → 回写协议配额已用重量 | 异步 Outbox（booking.quota.usage.v1） | 经 prc_event_inbox 幂等消费，避免协议统计行锁拖慢高并发订舱 |
| 建单校验票证/运价/截单/CRM 信用 | 同步 OpenFeign | 涉及防超卖、禁运、黑名单与精确算价，必须当场强一致判定 |

## 延伸阅读

- 下一章：[6. 12 步串行校验引擎与实时阶梯算价](cargo-validation-and-pricing-engine.md)
- 运力与舱控深潜：[9. 运力 SSOT、航季 SCR-SSIM、5 模式甘特编排与四层实时舱位视图](cargo-capacity-season-scr-and-gantt.md)
- 日常实操：[航空货运教程（一）：航班运力与运价配额准备](usage-cargo-capacity-pricing.md)
- 权威契约：[航空货运订舱域工程事实](../cargo-booking.md)
