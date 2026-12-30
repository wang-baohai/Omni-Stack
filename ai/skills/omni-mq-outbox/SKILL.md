---
name: omni-mq-outbox
description: Implement reliable Transactional Outbox publishing and idempotent Inbox message consumption with explicit tenantId and W3C trace propagation.
---

Read `docs/mq-reliability.md` and `docs/observability.md`.

1. **Outbox Dependency & Schema**: Depend on `omni-common-mqlog` and ensure `database/changelog/<module>/db.changelog-<module>.yaml` includes `database/changelog/common/db.changelog-common-mq.yaml`. Never include `sys_mq_message` in `TenantTablePolicy` so the relay job can scan across tenants.
2. **Explicit Tenant Publishing**: Inside the same local `@Transactional` boundary as business state writes, call `reliableMessageRelay.send(bindingName, payload, tenantId)` passing `Long tenantId` explicitly. Never rely on ThreadLocal or implicit tenant lookup. Do not put raw PII or secrets in MQ payloads.
3. **Idempotent Consumer & Inbox**: Read top-level `eventId` and `tenantId` from the event envelope, validate tenant boundary, and perform atomic deduplication in the consumer's local Inbox table inside the same local transaction. Never assume broker `msgKey` guarantees business exactly-once execution.
4. **Trace & Metrics**: Preserve `producer_trace_id` / `omniMessageId` correlation headers and record low-cardinality `omni_inbox_operations_total{destination,result}` metrics. Never put `tenantId`, `userId`, or `businessKey` into Prometheus metric labels.
5. **Verification**: Add unit tests for duplicate delivery, conflicting intent, transaction rollback, and tenant mismatch; run `omni verify --changed`.
