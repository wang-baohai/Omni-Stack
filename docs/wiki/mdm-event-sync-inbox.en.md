# Hub-and-Spoke Event Convergence: Outbox + RocketMQ + md_sync_inbox

This article details Omni-Stack's asynchronous master data convergence pipeline—producer-side Transactional Outbox, consumer-side md_sync_inbox unique-key idempotency, and the conflict review queue—solving three engineering challenges after domain database autonomy: eliminating manual double entry, preventing duplicate master records, and preventing silent overwrites on name or code collisions.

## 1. How Domain Events Safely Converge Into the Master Data Hub

Since CRM, SRM, and Procurement each maintain their own domain tables, how does Omni-Stack automatically generate standard master records and ACTIVE source mappings without asking users to enter the same customer or material twice? And how does it guarantee that redelivering a message ten times never creates ten duplicate customers, and that name/tax-ID conflicts never silently overwrite existing records?

Omni-Stack's answer is "producer-side Transactional Outbox + 4 independent consumer groups on the receiving side + md_sync_inbox unique-key idempotency + credit-code-first merging + master-domain-event outbound broadcast": upstream systems (CRM/SRM/Procurement and workflow callbacks) write their domain tables and sys_mq_message in the same local transaction, and XXL-JOB relays events to RocketMQ; the 4 independent consumer groups on the master side first explicitly establish the tenant context and deduplicate via the inbox, merging first-time events by Unified Social Credit Code priority or routing conflicts to md_match_review(PENDING) for review, landing partner onboarding/change approval callbacks idempotently through PartnerWorkflowConsumer, and notifying downstream services via MasterDomainEventPublisher publishing v2-envelope outbound broadcast events to master-domain-event:

```mermaid
sequenceDiagram
    participant SRC as CRM/SRM/Proc/Workflow
    participant OUT as sys_mq_message
    participant MQ as RocketMQ
    participant CON as 4 Independent Consumer Groups
    participant INB as md_sync_inbox
    participant MDM as Merge / Approval Landing & v2 Broadcast

    SRC->>OUT: Write domain table + Outbox PENDING in same Tx
    OUT->>MQ: XXL-JOB mqRelayHandler async relay
    MQ->>CON: Pull events by per-source consumer group
    CON->>INB: Set tenant context & insert inbox unique key
    alt Duplicate eventId (DuplicateKeyException)
        INB-->>CON: Idempotent skip, return early
    else First-time event
        CON->>MDM: Credit-code-first merge / callback landing, conflicts to PENDING
        MDM->>MQ: MasterDomainEventPublisher broadcasts master-domain-event (v2)
    end
```

## 2. Inside the Code: Inbox Deduplication & Explicit Tenant Context

Background MQ consumer threads have no HTTP request headers and no JWT filter. Therefore MasterSourceSyncServiceImpl must first write the explicit tenantId from the message into ServiceIdentityContext (and unconditionally clear() it in finally to prevent cross-tenant leakage across pooled threads), then rely on the (tenant_id, event_id) unique index on md_sync_inbox to guarantee idempotency:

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

::: tip Why Route Conflicts to a Review Queue Instead of Overwriting?
When a CRM customer and an SRM supplier have very similar names but conflicting codes, an automated blind merge would tangle receivables and payables of two completely unrelated companies into a disaster. Reusing importSources conflict detection to park ambiguous cases in md_match_review(PENDING) for a master data steward to adjudicate with one click is the right enterprise governance model.
:::

![Source mapping and conflict review queue: automatically converges conflict-free records while routing ambiguous collisions to manual review instead of silently overwriting](../images/en-US/master-source-mapping.png)

![Partner review desk: centrally processes two-stage onboarding and sensitive-field change approval callbacks](../images/en-US/master-partner-review.png)

## 3. Hands-On Walkthrough

Want to see the source mapping review queue and manual import dialog in action? Read the [Master Data & Reference Data Governance Tutorial](usage-master.en.md).
