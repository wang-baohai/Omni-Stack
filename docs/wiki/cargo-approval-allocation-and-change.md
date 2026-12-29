# 3. 5 面板批复、120% 弹性分票与四策略改单引擎

订舱单进入待批复池后，航控日常最核心的三大高频作业是：在批舱作业台做舱位与收益决策、把无单号大舱母单按 120% 弹性拆出正式 112 子单、以及处理错综复杂的改单申请。本章剖析这三套状态机与事务边界设计。

## 一、5 面板批舱聚合模型与 blnUld 硬阻断

传统航控系统常需要航控员在航班业载、舱位余量、收益测算、订舱清单和拉货记录 5 个菜单间反复切屏。omni-booking 提供聚合接口 GET /api/booking/approve/board（及配套配额/航段接口），围绕 (carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode) 一次性聚合返回五块核心数据：

1. 剩余可批重 / 可批体积：从 bkg_flight_quota 实时读取扣减全部 SS 航段后的余量（如 CK221 / 2026-12-27 剩余 100650.000 kg / 604.000 m³）；
2. SLM 航班变动成本：同步获取该班变动成本基准；
3. 补运收入（pullGoodsFee）：动态汇总前序航班拉货并补运至本班的已收运费；
4. 边际贡献：本班已确认运费 + pullGoodsFee - SLM 变动成本（如 40725.0000）；
5. 航段明细与批量操作区：支持容忍批量批复 SS / 拒绝 UU、预检 RFS 附件与双向转订。

![5 面板批舱作业台实景：集中展示剩余舱位、成本、补运收入、边际贡献与航段明细](../images/zh-CN/booking-approve-board.png)

### 两个关键状态机守卫

- 无单号大舱 blnUld 硬阻断：当被批复航段归属无单号母单（awb_type = A，如 RES-2451E988-2）且目标状态为 SS 时，批复引擎强制校验结算板箱 blnUld 非空；若未填则拒绝转 SS 并在批量结果项中返回明确跳过原因，补填 2(PMC) 后方可放行。
- 双向转订原子性与父子级联：执行 POST /api/booking/approve/transfer-flight 时，在同一本地事务内先锁定并释放原航班舱位、再校验并扣减目标航班舱位；涉及无单号母单及其分票子单时支持级联转订（CASCADE_TRANSFER）与子单解绑回迁，前后航段差异全量写入 bkg_history 与航段备注。

![双向航班转订弹窗实景：支持原子扣减目标航班余量并释放原航班舱位](../images/zh-CN/booking-approve-transfer.png)

## 二、无单号 120% 弹性分票算法

大宗包板代理通常先订一张无单号母单锁定舱位（如 RES-2451E988-2 批复 500.000 kg），交货前再拆分成多张正式 112 运单号子单。实际收货重量常有小幅上浮，若超 1 kg 就全盘拒收会严重影响效率，若无上限放行又会导致航班超卖。

系统采用 120% 弹性自动确认阈值 平衡效率与风控：

```mermaid
flowchart LR
    P["已批复 SS 无单号母单<br/>批复重量 W_parent (如 500kg)"] --> LIMIT["计算自动确认上限<br/>Limit = W_parent × 1.20 (600kg)"]
    LIMIT --> CHECK{"累计已分票重量 + 本票重量<br/><= Limit ?"}
    CHECK -- "是 (如第一票 550kg <= 600kg)" --> SS["子单自动继承 SS 确认<br/>扣减对应运单号并独立算价"]
    CHECK -- "否 (如第二票累计 750kg > 600kg)" --> NN["子单不丢弃，自动降级 NN<br/>回流批舱作业台由吨控二次审批"]
```

- 预校验隔离（POST /api/booking/allocate/pre-check）：执行正式批量分票前可先走只读预校验，逐行核对 Mod7、号段归属和重量阈值并返回每票状态，确认无误后再提交落库。

![无转有分配与 120% 预校验实景：展示两票子单批量预校验 READY 结果](../images/zh-CN/booking-allocate-120.png)

## 三、四策略改单引擎、混合自动拆单与 REQUIRES_NEW 留痕

订舱变更引擎统一承接 4 种策略：FLIGHT_EDIT（原航班修改）、FLIGHT_UU（整单/航段取消）、FLIGHT_TRANSFER（改配转订）、SALES_POLICY（变更政策并重算运费），具备两项关键工程设计：

### 1. 混合变更自动拆单

当一次 FLIGHT_EDIT 请求同时提交“仅件数/密度微调”和“需人工复核的备注/品名/航段字段”时，引擎不会粗暴地整单卡在审批，也不会违规全部免审放行，而是自动拆分为两条独立 bkg_change_request：
- 免审快车道（如 CHG-8CB882C6-5）：仅包含件数/密度变更，在提交事务内立即执行生效并置为 AGREED；
- 审批慢车道（如 CHG-7C1D393D-0）：包含备注等需审字段，落为 APPLYING 等待航控审批（并可按租户开关对接 Flowable 审批流）。

![订舱变更审批台账实景：同一混合请求拆出 AGREED 直通与 APPLYING 待审两条记录](../images/zh-CN/booking-change-list.png)

### 2. 独立事务失败留痕（Propagation.REQUIRES_NEW）

改单执行阶段若遇到目标航班余量不足、航班已截载或运价校验失败而触发主事务回滚时，如果审计日志写在同一个事务里，回滚后将“查无此败”。因此引擎在异常捕获块中通过独立 Spring 事务（Propagation.REQUIRES_NEW）将失败原因与快照摘要写入 bkg_history 和变更单执行备注，确保业务回滚干净、失败证据永不丢失。

## 延伸阅读

- 上一章：[2. 12 步串行校验引擎与实时阶梯算价](cargo-validation-and-pricing-engine.md)
- 下一章：[4. CBA 预配快照、FBL/4 报文与拉货收益滚动](cargo-cba-fbl-and-pull-goods.md)
- 日常实操：[航空货运教程（二）](usage-cargo-booking-approve.md) · [航空货运教程（三）](usage-cargo-change-cba-pull.md)
