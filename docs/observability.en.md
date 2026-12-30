# Omni-Stack Observability Operations and Maintenance

This document defines current engineering boundaries for metrics, tracing, structured logs, alerts and SLOs. Observability is disabled by default and is not an application startup prerequisite.

For concepts and illustrated walkthroughs of the seven dashboards, collection targets, logs, a real trace and alert pages, read the [observability Wiki chapter](wiki/observability-principles.en.md).

## 1. Data Flow and Boundaries

| Signal | Application output | Local backend | Query entry |
|---|---|---|---|
| Metrics | /actuator/prometheus; migrator exit push | Prometheus / Pushgateway | Grafana / Prometheus |
| Traces | OTLP HTTP, W3C traceparent | OTel Collector → Tempo | Grafana Explore |
| Logs | ECS JSON stdout | Alloy → Loki | Grafana Explore |
| Alerts | Prometheus rules | Alertmanager | Alertmanager / external receiver |

X-Trace-Id is only a compatibility response header for legacy clients and log retrieval. When tracing is enabled it equals the current Micrometer/OTel traceId; cross-service propagation follows the W3C traceparent. The Gateway still overrides client-forged identity headers but does not break the standard Trace context.

Management endpoints do not go through the Gateway. In Compose, the application port is 8080 inside the container, while Actuator uses a separate management port MANAGEMENT_SERVER_PORT (allocated 19900–19917 across 18 services for auth/base/gateway/workflow/crm/srm/procurement/asset/master/inventory/finance/sales/manufacturing/project/hr/flight/pricing/booking); the two are not shared. Management ports are scraped only by Prometheus over the internal Compose network (observability/prometheus/prometheus.yml defines 18 application targets in total) and are not host-mapped. Except for the Gateway business port, service host ports bind to 127.0.0.1. Production should continue to isolate the network and enable Actuator authentication.

## 2. Start and Stop

The observability profile and explicit export configuration jointly control observability; it is disabled by default. Business ports do not move when observability is enabled. Management endpoints must not be public. Metrics use a separate management port: a 404 on the business port does not prove missing metrics. See [Docker Deployment Guide](docker-deployment.en.md) and [Observability Integration and Troubleshooting](wiki/observability-practice.en.md) for startup, ports, health checks and safe shutdown.

## 3. Dashboards and Metric Contract

Grafana auto-loads 7 read-only dashboards: Platform Overview, Service RED (20 panels, including 3 general RED panels + 17 ERP business observability panels), JVM and Pools, Feign Clients, MQ and Outbox (5 panels), Workflow, Database Migrations. The JSON lives in observability/grafana/dashboards/, and the datasource and dashboard providers live in observability/grafana/provisioning/.

The screenshot below shows the live Platform Overview dashboard automatically provisioned in Grafana:

![Grafana Platform Overview observability dashboard](images/en-US/monitor-platform.png)

Alloy filters log targets by the Docker label com.docker.compose.project and collects logs only from the current Compose project. OMNI_COMPOSE_PROJECT supplies the filter value from COMPOSE_PROJECT_NAME; it follows `docker compose -p <name>` or an explicit COMPOSE_PROJECT_NAME. Docker discovery discovers container metadata; log collection runs after filtering and excludes other Compose projects.

The only allowed metric labels are: service.name, environment, instance, HTTP method/route template/status, exception class, MQ destination/result, and the closed operation/status enums in code. Database migration info may additionally use the repository-controlled schema version. Never put tenantId, userId, username, businessKey, raw URL, request body, message body, dynamic SQL, table name or connection address into labels. A new label must first prove its value set is fixed and assess its cardinality upper bound.

Current custom Outbox metrics:

- omni_mq_outbox_messages{status}: pending/sent/failed/dead_letter counts.
- omni_mq_outbox_oldest_age_seconds: age of the oldest pending/failed message.
- omni_mq_outbox_operations_total{destination,result}: enqueued/sent/retry/dead_letter results.

Other custom metrics:

- omni_job_registrations_total{result}, omni_job_executions_total{result}: XXL-JOB registration and user-task execution results.
- omni_workflow_start_operations_total{result}, omni_workflow_approval_operations_total{result}: process start and approval results.
- omni_workflow_approval_backlog, omni_workflow_approval_duration_seconds, omni_workflow_process_duration_seconds: approval backlog, single-approval handling and end-to-end process duration.
- omni_procurement_workflow_start_retries_total{result}: requisition Workflow start retry results.
- omni_procurement_receipt_quality_lines_total{status}: quality status changes after submission. Independent quality receipt confirmation records pending, and quality conclusions record released or rejected. The procurement receipt quality panel in Service RED shows the cumulative line count.
- omni_procurement_receipt_quality_denials_total{result}: separation-of-duty validation denials for independent quality, with reasons actor_unverified or same_actor. Query the corresponding structured logs by request TraceId.
- omni_inventory_issue_rounding_total{result}: counts of submitted rounding absorption absorbed and valuation rejection rejected for zero-out issues. The inventory zero-out rounding panel in Service RED shows both results.
- omni_procurement_purchase_returns_total{result}: counts of purchase return status transitions and replacement-order creation results.
- omni_finance_supplier_payment_transitions_total{result}, omni_finance_project_payment_transitions_total{result}: counts of supplier payment and project payment approval transitions and payment results.
- omni_hr_leave_workflow_total{result}: counts of dedicated HR leave workflow start, callback and retry results.
- Inventory opening reuses the Service RED HTTP metrics. In Grafana use omni-prometheus to filter POST traffic by Finance /api/finance/opening/inventory and Inventory /api/internal/inventory/openings. The opening receipt keeps source lines and vouchers, and Loki queries inventory receipts by "inventory opening imported" and Trace; see [Inventory fact document](inventory.en.md) and [Finance fact document](finance.en.md) for business rules.
- Subledger opening uses Service RED Finance /api/finance/opening/subledger to view actual traffic and latency. Query the same request in Tempo for Master customer and SRM supplier validation. Receivable and payable differences and detail-missing blocks are shown by the finance reconciliation entry, and the specific source documents are queried from batch receipts; see [Finance fact document](finance.en.md) for rules.
- Fixed asset opening uses Service RED to view actual traffic and latency of Asset /api/asset/asset/opening and Finance /api/finance/fixed-assets/opening. Use Tempo to locate physical cards and legal entity verification, and trace differences and original vouchers from the Finance opening receipt; see [Fixed Asset fact document](asset.en.md) and [Finance fact document](finance.en.md) for rules.
- Overall cutover views /api/finance/opening/cutover/{cutoverKey}/verify and /activate in Service RED. Tempo correlates Finance, Inventory, Procurement and Sales with the same cutover request. Ledger blocking reasons, verifiers, source keys and voucher watermarks are read from the Finance cutover result; see [Finance fact document](finance.en.md) and [Auto-Posting and Period Closing](wiki/erp-auto-posting-closing.en.md) for details.
- Open purchase and sales orders use Service RED /api/procurement/purchase-order/opening and /api/sales/order/opening respectively to view import traffic and latency. Use batch receipts to locate the original order, actual new order and remaining quantity, and query supplier, master data and authorization verification with the Tempo Trace of the same request; see [Procurement fact document](procurement.en.md) and [Sales fact document](sales.en.md) for rules.
- omni_finance_stocktake_pending_items{direction} and omni_finance_stocktake_pending_amount{direction,currency} count the current pending items and the balance per currency respectively. The stocktake pending panel in Service RED displays by GAIN and LOSS, and currencies come from the Finance omni.finance.stocktake-observation-currencies configuration, defaulting to CNY. Use the stocktake pending page of the finance workbench to query individual records, and use the source action of the posting exception page to locate late events or events whose account is not enabled.
- omni_finance_stocktake_resolutions_total{result} is recorded after secondary voucher submission or pending-recovery exception registration, and the stocktake resolution panel in Service RED shows posted and posting_failed. Workbench resolution details keep the original request and failure, and Loki queries "stocktake secondary voucher pending" by the omni-finance service and request ID; see [Workflow fact document](workflow.en.md#63-erp-stocktake-variance-resolution-model) and [Finance fact document](finance.en.md) for rules.
- omni_manufacturing_quality_decisions_total{result}: independent quality pilot submitted conclusions recorded, same-work-order operator conflict same_actor and missing trusted operator actor_unverified. The manufacturing work order independent quality panel in Service RED shows the result counts.
- omni_manufacturing_operation_cost_total{result} records pending_cost, posted and posting_failed after the actual state of manufacturing operation cost is submitted. The manufacturing operation cost panel in Service RED shows the results. The work order cost page keeps the rate snapshot and voucher. Loki locates failures by the omni-manufacturing service, source action and "operation posting pending".
- omni_finance_payroll_payment_total{result} records approved, rejected, cancelled and confirmed after payroll payment approval receipt or actual disbursement submission, and additionally records posting rejection execution_failed. The payroll payment result panel in Service RED is queryable. The finance workbench keeps the original batch and voucher, and Loki locates the corresponding batch or Trace by the omni-finance service and "payroll payment".
- omni_finance_bank_reconciliation_total{operation,result} counts bank file import, reuse, conflict and rejection, as well as the submission results of matching, reversal and conflict handling. omni_finance_bank_reconciliation_pending{status} indicates the current outstanding and pending differences. The bank reconciliation and outstanding panel in Service RED is queryable. Loki queries batch numbers or transaction record IDs by omni-finance and "bank reconciliation action".
- omni_hr_payroll_input_batches_total{result} records payroll input sealing frozen, original batch reuse reused, original preview invalidation stale and same-key conflict conflict. The payroll input batch panel in Service RED shows the results. The HR workbench saves the legal entity, period, approval basis and source digest, and Loki queries the original batch ID by omni-hr and "payroll input batch sealed".
- The "external tax configuration and receipt reconciliation" panel in Service RED uses omni_finance_tax_configuration_total{result}, omni_finance_tax_receipt_total{result} and omni_erp_tax_snapshot_total{direction,result}. Finance publishing, source snapshots and receipt status are all displayed by low-cardinality fields. Loki drills down to the original receipt ID, conflict ID and Trace by omni-finance and "external receipt reconciliation recorded". Document batches, external receipt numbers and original document references are not used as metric labels.
- Batch reconciliation in the same panel uses omni_finance_tax_reconciliation_total{result}, showing aligned and review_required. Loki can locate the ERP reconciliation time point, result and Trace by the report inputSha256.
- The "external receipt posting" panel in Service RED reads omni_finance_tax_posting_total{result}. recovery_pending records credit registration for paid amounts awaiting recovery, recovery_refund and recovery_offset record actually posted refunds and offsets, and settlement_reused and settlement_rejected record reuse of the same settlement action and business validation rejection respectively. Receivable balance, original payment and actual settlement are queried from finance reconciliation and receipt details. In Loki, query receipt ID, voucher ID and Trace by the posting confirmation or rejection logs of the omni-finance service.
- The "project profit aggregation" panel in Service RED reads read, review and unavailable of omni_finance_project_profit_accounting_total{result}. Loki locates the project, period and Trace by the attribution-pending or source-unavailable logs of omni-finance.
- omni_inbox_operations_total{destination,result}: Inbox success or triggered Broker retry results covering 6 business services (SRM, Procurement, Asset, Master, Inventory, Finance, etc.) and the omni-common-service shared component InboxMetrics.
- "Inventory receipt processing" of MQ and Outbox uses omni_inbox_operations_total{destination="inventory-warehouse-receipt",result}, showing awaiting receipt waiting_receipt, automatic continuation recovered, failure failed and retry retry. Verify the original event with the Inventory local inbox record and the warehouseReceiptRetryHandler scheduling receipt, and Loki can locate the processing result by omni-inventory and "warehouse quality continuation".
- omni_db_migration_operations_total{result}, omni_db_migration_duration_seconds, omni_db_schema_version_info{version}: results, duration and controlled manifest version pushed by the one-shot migrator on exit.

On Outbox creation the real traceId is saved as producer_trace_id; on send it is passed to consumers via the omniProducerTraceId and omniMessageId message headers; delivery still works when history lacks a producer traceId. The relay creates a new relay span per delivery, and logs only msgId, producerTraceId, relayTraceId and the fixed destination/result; the Asset Consumer extracts the correlation fields from the headers and logs msgId, producerTraceId and its own consumerTraceId. Neither side logs payload, tenant or business key. Via msgId you can jump from producer logs to relay and consumer logs, then query the corresponding Traces separately.

### Alertmanager UI Boundary

alertmanager-ui builds four languages from the official v0.30.1 Elm source and proxies the same alertmanager:9093 backend. The host entry remains 127.0.0.1:9093; the backend does not also publish that port. UI paths are /zh-CN/, /en-US/, /ja-JP/, /ko-KR/; switching language preserves the hash route and filters. API fields, labels, state enums and receiver names retain their original values; weekday preferences still store upstream English protocol values. The build pins the upstream archive SHA-256, preserves the Apache-2.0 LICENSE/NOTICE and fails on a missing message or structural patch mismatch. See [Alerts and Objectives](wiki/observability-alerts.en.md) and [Integration and Troubleshooting](wiki/observability-practice.en.md) for alert procedures and screenshots. This does not add a business service or a public management entry.

## 4. Alerts and Threshold Calibration

observability/prometheus/alerts.yml contains rules for service unavailability, 5xx, P95/P99, connection pools, Outbox backlog/dead-letter, Workflow/XXL-JOB/Inbox failures, disk, container restarts, memory and JVM deadlocks. The 5%, 1s, 2s, 85%, 5min etc. in the file are all local example thresholds, not production promises.

Before a production release you must:

1. Compute baselines and daily/weekly cycles from at least 7 days of representative traffic.
2. Set different latency and error budgets per service, avoiding one global threshold masking differences.
3. Configure a real Alertmanager receiver, on-call and escalation policy; credentials may only come from Secret management, never committed to the repository.
4. Rehearse service down, 5xx, Outbox dead-letter and receiver failure.
5. Record the threshold owner, calibration date and next review date.

The screenshot below verifies the repository alert rules in observability/prometheus/alerts.yml and the log collection filter configuration in alloy/config.alloy:

![Source evidence of Prometheus alert rules and Alloy log collection configuration](images/en-US/evidence-observability-slo-alerts.png)

## 5. SLO Template

Each production service copies the following template and confirms it jointly between business and platform:

| Field | Example | Required notes |
|---|---|---|
| Service / user journey | omni-procurement / submit requisition | Named by user outcome |
| SLI | Successful non-5xx requests / valid requests | Explicitly exclude health checks and client cancellations |
| Target | 99.9% over 30 days | Do not copy the example directly |
| Latency target | P95 < 800ms, P99 < 2s | Measured by route template |
| Error budget | Valid requests over 30 days × 0.1% | This table uses requests. A 99.9% time-based availability target over 30 days allows 43m12s; the two budgets are not interchangeable |
| Fast-burn alert | 1h window, 14.4x | Requires both short and long windows |
| Slow-burn alert | 6h window, 6x | Bound to on-call response levels |
| Owner | Team and on-call schedule | Must be reachable |
| Calibration date | YYYY-MM-DD | Review quarterly or after major releases |

## 6. Security and Production Readiness

- Local Grafana default credentials are only for out-of-the-box verification; shared or production environments must override them in .env/Secret and enable SSO/TLS.
- Alloy read-only mounts the Docker socket to collect container stdout. The Docker socket is equivalent to a high-privilege control plane; production should use a restricted log agent, least privilege and a separate collection node.
- Local retention defaults to Prometheus 7 days, Tempo 24 hours, Loki 7 days. Production capacity, backup, encryption and retention policy must be redesigned.
- Management ports, OTLP, Grafana, Prometheus, Pushgateway, Exporters, Loki, Tempo and Alertmanager must not be exposed directly to the public Internet. Production Pushgateway must enable TLS/auth and restrict push sources.
- ECS logs must not record tokens, passwords, cookies, Authorization, request bodies, message bodies or Secrets in raw exceptions.

## 7. Verification and Troubleshooting

Validate configuration, runtime health, Trace/log correlation, alert delivery and performance separately. Valid syntax proves neither targets UP nor delivered notifications. Interpret absent services against the selected preset; do not ignore every DOWN target. Record current source, images, preset, time, actual failures and scope. Historical acceptance proves only its baseline. Procedures and current recovery limits are in [Observability Integration and Troubleshooting](wiki/observability-practice.en.md) and [Docker Deployment Guide](docker-deployment.en.md).
