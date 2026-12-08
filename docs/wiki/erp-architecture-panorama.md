# 一张订单如何撬动七个微服务：ERP 跨模块业财全景地图

本文拆解 Omni-Stack 微服务 ERP 在**无跨库 XA 分布式事务**约束下，如何通过「同步守防线 + 异步事件收敛」的架构协同 7 个独立数据库服务，解决企业从销售下单到财务月结全链路中“易超卖、易丢单、难对账、难追责”的经典难题。

## 一、核心背景与跨模块全链路视图

当销售在屏幕上点下「确认下单」的那一秒，系统远不只是往 `sal_order` 表里插了一行数据。在真实的企业 ERP 里，这一声点击像多米诺骨牌的第一块，会依次牵动 **主数据校验、库存预留与扣减、制造 MRP 缺料算力、采购补货与收货、财务应收/收入/成本自动过账、银行回单对账，一直到月底关账出三大财务报表**。

如果在单体数据库里，可以把这些步骤硬塞进一个巨大的 `@Transactional`；但在微服务架构中，7 个 ERP 服务各自拥有独立数据库（`omni_master`、`omni_inventory`、`omni_finance`、`omni_sales`、`omni_manufacturing`、`omni_project`、`omni_hr`），**不存在跨库 XA 分布式锁**。Omni-Stack 把调用明确切分为“同步强校验”与“异步可靠事件”两条轨道，全链路流转如下：

```mermaid
sequenceDiagram
    participant CRM as CRM/销售 (sales)
    participant MDM as 主数据 (master)
    participant INV as 库存 (inventory)
    participant MFG as 制造 (mfg)
    participant FIN as 财务 (finance)

    CRM->>MDM: 同步解析客户/SKU 映射 (缺映射 409 拦截)
    CRM->>INV: 订单出库 (携带唯一 sourceActionId)
    INV-->>INV: 行级锁校验可用量 (禁负库存 + 重算均价)
    INV->>FIN: Outbox 事件 → 生成主营业务成本凭证
    CRM->>FIN: Outbox 事件 → 生成应收与收入凭证
    CRM->>MFG: MRP 读取净需求与在途 → 下达工单归集 WIP
```

## 二、直觉陷阱 vs 工程解法：微服务 ERP 的四条铁律

| 直觉做法（踩坑温床） | 线上真实事故 | Omni-Stack 的工程解法 |
|---|---|---|
| 用 `double` 存金额、用 JS `number` 传雪花 ID | `0.1 + 0.2 = 0.30000000000000004`，月底试算总差 1 分钱；19 位雪花 ID 在前端精度丢失变成错单号 | 数据库全用 `DECIMAL`，**全部金额/数量/雪花 ID 在 JSON 接口以十进制字符串传输**，后端全链路 `BigDecimal` |
| 跨服务直接同步 RPC 串行调 5 个库 | 下游财务抖动 2 秒导致销售下单超时，重试又扣了两次库存 | 同步调用只用于**强前置校验**（如主数据映射解析、库存可用量扣减）；跨服务记账与收敛一律走 **Transactional Outbox + RocketMQ + 唯一 `sourceActionId` 幂等消费** |
| 业务单据改错了直接 `UPDATE` 覆盖原库存和原凭证 | 审计追查不到谁改了账，历史报表数字天天漂移 | 库存与财务坚持 **Append-Only 不可变流水/凭证**：纠错只能发一笔新的反向退货流水或红字冲销凭证 |
| 每个服务自己建一套客商和物料表互不管 | 销售和采购各写各的名称，月底合并报表全靠人工 Excel VLOOKUP | **Hub-and-Spoke 主数据中心（`omni-master`）** 维护唯一权威映射，各域保留自己的行级权限表 |

::: tip 一句话抓住 ERP 架构的灵魂
**同步只守“防线”（映射存在吗？库存够吗？），异步负责“回响”（记凭证、归成本、同步主档），每一步都靠唯一 `sourceActionId` 保证重放一百次结果完全一样。**
:::

## 三、实景验证入口

想亲眼看到这套全景架构在界面上跑起来的每一步？可以从 [主数据与参照数据治理教程](usage-master.md) 出发，顺着 [销售](usage-sales.md) → [库存](usage-inventory.md) → [制造](usage-manufacturing.md) → [财务月结](usage-finance.md) 逐篇实操。
