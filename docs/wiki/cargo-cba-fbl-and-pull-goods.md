# 4. CBA 预配快照、FBL/4 报文与拉货收益滚动

起飞前最后两道关口直接决定“飞机能不能安全正点起飞”和“航司财务收益算不算得准”：第一关是 CBA 装机计划（预配发布与 IATA FBL/4 报文），第二关是 货站拉货补班与次日收益滚动。本章解析这两大收口引擎的数据模型与计算口径。

## 一、CBA 预配的不可变版本快照模型

航班临近截载时，货源可能因临时加货、改单或拉货多次变动。如果每次发布预配都直接覆盖同一条记录，货站与航控之间就会因为“我看的是一小时前的版本”而扯皮。omni-booking 用 5 张表 将 CBA 预配做成严格递增的不可变快照体系：

| 表名 | 职责 | 关键不变量 |
|---|---|---|
| bkg_cba_publish | 单次发布主快照（publish_count 递增 v1/v2/...） | 锁定当刻 total_pcs、total_weight、total_vol、load_rate_pct、volume_rate_pct 与 overload_warning |
| bkg_cba_publish_leg | 本次发布覆盖的航段快照 | 固化机型 actype、计划起飞时间与经停结构 |
| bkg_cba_publish_content | 逐票装载货源明细快照 | 区分普通订舱（BOOKING）与补运货源（PULL_GOODS），保留运单号、品名与确认件重体 |
| bkg_cba_flight_remark | 航班级预配备注（对应 FBL 的 OSI 行） | 支持按航班日期持续维护并随版本固化 |
| bkg_cba_msg_log | 标准 IATA FBL/4 报文发送与重发日志 | 留存完整报文全文、发送时间戳与重发追踪 |

### 载运率核算与超载预警

预览（GET /api/booking/cba/preview）与发布（POST /api/booking/cba/publish）均实时向 omni-flight 查询目标航班机型最大业载（如 B77F 最大业载 102000.000 kg / 612.000 m³）：
- loadRatePct = plannedWeight / maxPayloadWeight × 100%（实测 1350.000 / 102000.000 = 1.32%）；
- volumeRatePct = plannedVolume / maxPayloadVolume × 100%（实测 8.000 / 612.000 = 1.31%）；
- 任一指标超过 100% 时立即置 overloadWarning = true 并给出板箱配载平衡提示。

![CBA 装机计划预配与历史版本实景](../images/zh-CN/booking-cba-publish.png)

## 二、标准 IATA FBL/4 报文拼装与重发机制

发布 CBA 时，报文构建器同步按 IATA Cargo-IMP FBL/4（Freight Booked List Version 4）规范拼装完整文本并写入 bkg_cba_msg_log：

```text
FBL/4
1/CK221/27DEC/PVG/B77F
LAX
112-10253843PVGLAX/T10K150.0MC0.90/WP10 E2E ELECTR
112-10254462PVGLAX/T12K150.0MC0.90/WP10 E2E ELECTR
112-NOAWB000PVGLAX/T50K500.0MC3.00/WP10 PARENT BLO
112-10254484PVGLAX/T40K550.0MC3.20/CHILD 1 WITHIN
OSI/WP10 E2E CBA
LAST
```

- 无单号大舱自动编码为标准占位前缀 112-NOAWB000；
- 历史任意版本均支持通过 POST /api/booking/cba/{pubId}/resend-fbl 幂等重发与全文预览，确保下游离港配载系统断网恢复后可随时补收。

![IATA FBL/4 报文预览弹窗实景](../images/zh-CN/booking-cba-fbl4.png)

## 三、货站拉货库存池与次日 pullGoodsFee 收益滚动

航班因天气减载、板箱超重或交运延迟发生拉货时，系统通过“拉货入池 → 指定补班 → 次日看板收益滚动”三步闭环：

```mermaid
flowchart LR
    ORIG["原航班已确认货源<br/>CK221 / 2026-12-27<br/>112-10254462 (150kg / 5400 CNY)"] --> STOCK["1. 货站拉货库存池<br/>bkg_cargo_stock_uld + bkg_cargo_stock_awb<br/>板号 PULL-D153572F (PMC / IN_STOCK)"]
    STOCK --> ITEM["2. 登记补运明细<br/>bkg_pull_goods_item<br/>目标班次 CK221 / 2026-12-28"]
    ITEM --> NEXT["3. 次日批舱看板实时聚合<br/>pullGoodsFee = +5400.0000 CNY<br/>同步计入 marginContribution"]
```

- 两层库存模型：bkg_cargo_stock_uld 管板号/集装器级在库状态，bkg_cargo_stock_awb 管板内逐票运单库存，支持“整板补运（wholeBoardMode = true）”与“拆板按运单部分补运”两种模式；
- 收益精准滚动不重复记账：拉货明细 bkg_pull_goods_item 冗余保留原运单已核算的 fee（5400.0000 CNY），当航控打开次日 CK221 / 2026-12-28 批舱作业台时，看板聚合查询自动将该日全部补运明细的运费汇总至 pullGoodsFee 并叠加到 marginContribution，同时空板箱调拨（booking:uld-transfer）走独立无运单通道计入舱位载量但不虚增商业运费。

![次日批舱看板拉货收益滚动实景：pullGoodsFee 与边际贡献同步计入 5400.0000](../images/zh-CN/booking-pull-goods-revenue.png)

## 延伸阅读

- 上一章：[3. 5 面板批复、120% 弹性分票与四策略改单引擎](cargo-approval-allocation-and-change.md)
- 下一章：[5. 代理人门户、OpenAPI 与 6 项租户级特征开关](cargo-portal-openapi-and-flags.md)
- 日常实操：[航空货运教程（三）：改单审核、CBA 预配与拉货补班](usage-cargo-change-cba-pull.md)
