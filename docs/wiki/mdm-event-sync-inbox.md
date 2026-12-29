# Hub-and-Spoke 事件收敛：Outbox + RocketMQ + md_sync_inbox

本文详解 Omni-Stack 主数据异步收敛链路中的发送侧 Transactional Outbox、接收侧 md_sync_inbox 唯一键幂等与冲突复核队列机制，解决业务域分库自治后“免人工双录、防重复建档、防同名冲突静默覆盖”三大工程难题。

## 一、事件如何从业务域安全收敛到主数据中心

既然 CRM、SRM、采购各自保留自己的业务表，那么业务员新建一个客户或物料后，怎么才能不用人工再录入一遍，让主数据中心自动生成标准档案和 ACTIVE 来源映射？又怎么保证消息重发十次不会建出十个重复客户、同名同税号冲突时不会静默覆盖老数据？

Omni-Stack 采用发送侧 Transactional Outbox 与接收侧 4 组独立消费组配合 md_sync_inbox 唯一键幂等的收敛机制：上游（CRM、SRM、采购及工作流回执）在本地同事务写入业务表与 sys_mq_message，由 XXL-JOB 中继投递至 RocketMQ；主数据侧 4 个独立消费组先显式建立租户上下文并写入收件箱去重，首次事件按统一社会信用代码优先归并建档或转入 md_match_review(PENDING) 人工复核，客商准入与变更审批回执经 PartnerWorkflowConsumer 幂等落账，随后由 MasterDomainEventPublisher 向 master-domain-event 发布 v2 信封出站广播事件通知下游：

```mermaid
sequenceDiagram
    participant SRC as CRM/SRM/采购/Workflow
    participant OUT as sys_mq_message
    participant MQ as RocketMQ
    participant CON as 4 独立消费组
    participant INB as md_sync_inbox
    participant MDM as 归并/审批落账 & v2 广播

    SRC->>OUT: 同事务写业务表与 Outbox PENDING
    OUT->>MQ: XXL-JOB mqRelayHandler 异步投递
    MQ->>CON: 按源域独立消费组拉取事件
    CON->>INB: 设置租户上下文并插入收件箱唯一键
    alt 重复 eventId (DuplicateKeyException)
        INB-->>CON: 幂等跳过，直接返回
    else 首次事件
        CON->>MDM: 信用代码优先归并 / 回执落账，冲突转 PENDING 复核
        MDM->>MQ: MasterDomainEventPublisher 广播 master-domain-event (v2)
    end
```

## 二、源码直击：收件箱去重与显式租户上下文

后台 MQ 消费线程没有 HTTP 请求头，也没有 JWT 过滤器。因此 MasterSourceSyncServiceImpl 必须先把消息里的显式 tenantId 写入 ServiceIdentityContext（并在 finally 中无条件 clear() 防线程复用串租户），再用 md_sync_inbox 的 (tenant_id, event_id) 唯一索引兜底幂等：

<!-- omni:source path="omni-backend/omni-master/src/main/java/com/omni/master/service/impl/MasterSourceSyncServiceImpl.java" -->
```java
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "mdm-sync"));
        try {
            MdSyncInbox inbox = new MdSyncInbox();
            inbox.setTenantId(tenantId);
            inbox.setEventId(eventId.trim());
            inbox.setSourceDomain(record.getSourceDomain());
            inbox.setSourceType(record.getSourceType());
            inbox.setSourceId(record.getSourceId());
            inbox.setStatus("PROCESSED");
            inbox.setCreateTime(LocalDateTime.now());
            try {
                inboxMapper.insert(inbox);
            } catch (DuplicateKeyException duplicate) {
                log.info("主数据同步事件已消费，幂等跳过: tenantId={}, eventId={}", tenantId, eventId);
                return false;
            }
            MasterRequests.SourceImportRequest request = new MasterRequests.SourceImportRequest();
            request.setRecords(List.of(record));
            MasterViews.ImportResultVO result = masterDataService.importSources(request);
```

::: tip 为什么冲突时选择“转入复核队列”而不是“覆盖更新”？
当 CRM 客户和 SRM 供应商名字高度相似但编码冲突时，机器擅自合并会把两家毫不相干公司的应收和应付搅在一起，酿成灾难。复用 importSources 的冲突判定逻辑将其落入 md_match_review(PENDING)，由主数据管理员人工一键裁决，才是企业级主数据治理的正确姿态。
:::

![来源映射与冲突复核队列实景：自动收敛无冲突记录，歧义冲突落入人工复核队列绝不静默覆盖](../images/zh-CN/master-source-mapping.png)

![客商审核台实景：集中受理两阶段准入与敏感字段变更审批回执](../images/zh-CN/master-partner-review.png)

## 三、实景验证入口

想看来源映射复核队列和手动导入弹窗的实际操作？阅读 [主数据与参照数据治理教程](usage-master.md)。
