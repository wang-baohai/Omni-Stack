# Hub-and-Spoke Event Convergence: Outbox + RocketMQ + `md_sync_inbox`

This article details Omni-Stack's asynchronous master data convergence pipeline—**producer-side Transactional Outbox, consumer-side `md_sync_inbox` unique-key idempotency, and the conflict review queue**—solving three engineering challenges after domain database autonomy: eliminating manual double entry, preventing duplicate master records, and preventing silent overwrites on name or code collisions.

## 1. How Domain Events Safely Converge Into the Master Data Hub

Since CRM, SRM, and Procurement each maintain their own domain tables, how does Omni-Stack automatically generate standard master records and `ACTIVE` source mappings **without asking users to enter the same customer or material twice**? And how does it guarantee that redelivering a message ten times never creates ten duplicate customers, and that name/tax-ID conflicts never silently overwrite existing records?

Omni-Stack's answer is **"producer-side Transactional Outbox + consumer-side `md_sync_inbox` unique-key idempotency + reusing the conflict review queue"**: upstream writes its domain table and `sys_mq_message` in the same local transaction, and XXL-JOB relays the event to RocketMQ; the master data consumer explicitly establishes the tenant context and deduplicates via the inbox, routing first-time events to `importSources` for auto-creation or manual review:

```mermaid
sequenceDiagram
    participant SRC as CRM/SRM/Proc
    participant OUT as sys_mq_message
    participant MQ as RocketMQ
    participant CON as SyncConsumer
    participant INB as md_sync_inbox
    participant MDM as importSources

    SRC->>OUT: Write domain table + Outbox PENDING
    OUT->>MQ: XXL-JOB mqRelayHandler async relay
    MQ->>CON: omni-master-sync-group consumes
    CON->>INB: Set tenant context & insert inbox key
    alt Duplicate eventId (DuplicateKeyException)
        INB-->>CON: Idempotent skip, return early
    else First-time event
        CON->>MDM: Auto-create or route conflict to PENDING
    end
```

## 2. Inside the Code: Inbox Deduplication & Explicit Tenant Context

Background MQ consumer threads have no HTTP request headers and no JWT filter. Therefore `MasterSourceSyncServiceImpl` must first write the explicit `tenantId` from the message into `ServiceIdentityContext` (and unconditionally `clear()` it in `finally` to prevent cross-tenant leakage across pooled threads), then rely on the `(tenant_id, event_id)` unique index on `md_sync_inbox` to guarantee idempotency:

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
When a CRM customer and an SRM supplier have very similar names but conflicting codes, an automated blind merge would tangle receivables and payables of two completely unrelated companies into a disaster. Reusing `importSources` conflict detection to park ambiguous cases in `md_match_review(PENDING)` for a master data steward to adjudicate with one click is the right enterprise governance model.
:::

## 3. Hands-On Walkthrough

Want to see the source mapping review queue and manual import dialog in action? Read the [Master Data & Reference Data Governance Tutorial](usage-master.en.md).
