# 1. 统一MQ管理：先理解“稍后处理”

保存业务时，有些后续工作不适合让用户一直等，例如把操作记录送到统一查询端。消息队列（MQ）让发起者先留下“需要处理的事情”，由另一端稍后接手。它解开双方必须同时在线的限制，也带来了等待、失败、重复与追踪问题。

## 用寄件来理解几个角色

| 名词 | 可以怎样理解 | 本工程中的例子 |
|---|---|---|
| 生产者 | 寄件人，产生待处理事件 | 业务服务或操作日志生产者 |
| Broker | 接收并转交消息的中间站 | RocketMQ |
| 消费者 | 收件并完成处理的一端 | Base中的操作日志消费者 |
| Outbox | 寄件人自己的待寄清单 | 各服务本地的sys_mq_message |
| 中继 | 从清单领取并寄出的人 | XXL-JOB触发的消息中继 |

Outbox不是Broker里的队列，管理页面也不是消息真正流动的通道。它帮助查看发送记录、重试和死信，而业务是否完成还要看消费结果。

![统一消息记录管理页面：按租户与状态查看 Outbox 发送记录、失败重试与死信入口](../images/zh-CN/platform-mq-messages.png)

## 为什么需要先记清单

如果业务保存后直接发MQ，可能出现业务已经提交、发送却失败；反过来先发消息再存业务，也可能出现消息已发、业务回滚。Outbox让业务与“待发记录”在同一个有效本地事务中一起提交，然后后台发送。

这个前提很关键：必须是同一数据源、同一有效事务和正确的代理调用。仅仅调用一个名叫send的方法，不能证明业务和消息原子提交。操作日志生产者还会捕获发送异常，不能用它为所有业务路径作保证。

```mermaid
flowchart LR
    subgraph TX["同一本地数据库事务"]
        BIZ["1. 业务表写入<br/>主数据 / 收货单等"] --> OUTBOX["2. sys_mq_message<br/>状态 = PENDING"]
    end
    OUTBOX --> RELAY["3. mqRelayHandler<br/>XXL-JOB 扫描与退避重试"]
    RELAY --> BROKER["4. RocketMQ Broker"]
    BROKER --> CONSUMER["5. 下游消费者<br/>Inbox 幂等去重"]
    RELAY -. "超过 max_retry" .-> DLQ["DEAD_LETTER<br/>管理界面手工重发/跳过"]
```

![事务性发件箱（Outbox）组件结构：业务写入与 sys_mq_message 落库在同事务提交](../images/zh-CN/evidence-common-mqlog-outbox.png)

::: tip 全栈 ERP 实战案例
除了操作日志外，Omni-Stack 的 [主数据跨服务异步同步](mdm-event-sync-inbox.md) 与 [采购收货→固定资产自动建卡](erp-architecture-panorama.md) 也全部建立在这套 omni-common-mqlog Outbox 底座之上。
:::

## 本章怎样读

接着读[工具选择与职责](mq-design.md)、[Outbox落库](mq-outbox.md)、[中继与幂等消费](mq-relay.md)、[管理页面与恢复](mq-practice.md)，最后看[扩展与验证](mq-extension.md)。必要原文直接放在本章，不要求先懂消息框架。

先记住：已入队不等于已发送，已发送不等于已完成消费；可靠投递也不代表永远不会重复。
