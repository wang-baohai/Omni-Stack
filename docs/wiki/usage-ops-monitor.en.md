# Daily Operations, Scheduled Jobs, and Monitoring & Alerting Tutorial: Dashboard, Job Scheduler, Dead-Letter Messages, and Observability

Once a system goes live, administrators and operations engineers care about four things every day: **is the overall platform healthy, did scheduled jobs finish on time, did any cross-module messages get lost or stuck, and when something fails can we pinpoint the root cause within 3 minutes and receive timely alerts?**

Using real screen captures, this tutorial walks you through Omni-Stack's **Admin Operations Dashboard, Personal and System Scheduled Jobs, Async Dead-Letter Message Recovery, and Full-Stack Metrics / Logs / Traces / Alerting Dashboards**—so you can handle routine inspections and incident recovery without diving into backend source code.

## 1. Four Operations Concepts Explained Simply

| Common Term | Plain-English Explanation | Problem It Solves |
|---|---|---|
| System Jobs vs. Personal Scheduled Jobs | System jobs are built-in platform batch routines (such as overnight 14-day flight schedule generation or automatic message relay); personal jobs are recurring reminders or report exports created by business colleagues | Keeps platform-wide scheduled batch processing reliable while letting business staff manage their own schedules safely without crossing permission boundaries |
| Async Messages & Dead Letters | Modules exchange notifications via messages (such as notifying Inventory to book stock after a receipt); if a downstream service is briefly unavailable and retries are exhausted, the message enters the "Dead-Letter" state | Prevents lost transactions during transient downstream hiccups; once the service recovers, clicking "Resend" in the UI restores consistency |
| Metrics / Traces / Logs Trio | Metrics show "is it slow or failing right now?"; Traces show "which service in the call chain stalled?"; Logs show "the exact error detail" | Eliminates SSHing into servers to grep terminal files—diagnose end-to-end issues from one browser |
| Alert Center | Automatically lights up and notifies on-call staff whenever error rates spike, services drop offline, or queues back up past thresholds | Shifts operations from "finding out via user complaints" to "proactive early warning" |

```mermaid
flowchart LR
    DASH["1. Admin Overview Dashboard<br/>Daily health check at a glance"] --> JOB["2. Scheduled Job Orchestration<br/>Workspace personal jobs + Scheduler Console"]
    JOB --> MQ["3. Async Message Ops<br/>Inspect failure cause → Resend / Skip"]
    MQ --> MON["4. Full-Stack Monitoring & Alerts<br/>Metrics → Traces → Logs → Alerts"]
```

## 2. Admin Operations Overview Dashboard

- Target Roles: System Administrator, Platform Operator, Super Administrator (ordinary business users are automatically redirected back to their personal workspace).
- Where to Enter: Administrators visit the Admin Dashboard directly after signing in to review platform health indicators and governance status at a glance.

![Admin operations overview dashboard: centrally displays platform health indicators and system governance shortcuts](../images/en-US/platform-admin-dashboard.png)

## 3. Personal Scheduled Jobs and the Distributed Job Scheduler

### 3.1 Self-Service "Personal Jobs" in My Workspace

- Target Roles: All authorized employees (each user can only view and manage jobs they created; colleagues cannot see each other's jobs).
- Where to Enter: My Workspace → top secondary navigation "Personal Jobs".
- How to Operate: Click "New Job", choose an administrator-configured job type, and set the schedule using the visual frequency picker (no need to memorize complex expressions). After saving, you can **run once immediately, pause, resume, or delete** at any time; if an execution fails, the row highlights in red with the failure reason for immediate troubleshooting.

![Job types maintenance page: administrators centrally configure scheduled job types available to business users](../images/en-US/scheduling-ui-job-types.png)

![Create and edit personal job form: visually pick job type and schedule frequency with on-demand start/stop controls](../images/en-US/scheduling-ui-edit-form.png)

![Manual trigger success feedback: run any job immediately to verify behavior without waiting for the next cycle](../images/en-US/scheduling-ui-manual-success.png)

![Paused job and failure alert view: failed runs highlight automatically with instant pause and resume controls](../images/en-US/scheduling-ui-paused.png)

### 3.2 Inspecting Platform-Wide System Jobs in the Distributed Job Scheduler

- Target Roles: Platform Operator, Super Administrator.
- What You See: In the companion Distributed Job Scheduler console, operators centrally monitor online executor counts across all microservices, daily scheduling success-rate curves, next trigger times for every system job, and detailed execution logs for each run.

![Distributed job scheduler overview dashboard: displays total jobs, trigger counts, and executor health curves](../images/shared/xxl-admin-dashboard.png)

![Task list and online executors: inspect all system job statuses and auto-registered executor nodes by microservice](../images/shared/xxl-admin-tasks.png)

![Scheduling log troubleshooting page: trace trigger time, duration, execution outcome, and failure details run by run](../images/shared/xxl-admin-logs.png)

## 4. Async Message Monitoring and One-Click Dead-Letter Recovery

- Target Roles: Operations Administrator, Super Administrator.
- Where to Enter: My Workspace → Application Catalog → Platform & Governance → Monitoring → Async Messages.
- How to Handle Abnormal Messages:
  1. Normally, messages deliver automatically and show "Sent" in the list. If a downstream service undergoes brief maintenance and delivery fails, the system automatically retries with progressively longer intervals;
  2. Messages that still fail after reaching the maximum retry count transition to **Dead Letter** status—open the detail drawer to inspect the full failure cause and business payload;
  3. Once the downstream service is healthy again, click row-level "Resend" and submit in the confirmation dialog to redeliver until successful. If the business action has already been handled offline and redelivery is no longer needed, click "Skip" with a reason to clear the alert while keeping an audit trail.

![Dead-letter message ledger: filter abnormal messages that exceeded max retries and inspect owning module and status](../images/en-US/mq-teaching-dead-letter.png)

![Dead-letter message detail drawer: displays business payload, error stack trace, and retry history](../images/en-US/mq-teaching-dead-detail.png)

![Dead-letter resend confirmation dialog: trigger one-click redelivery once the downstream service recovers so no data is lost](../images/en-US/mq-teaching-resend-confirm.png)

![Manual dead-letter skip with audit trail: mark unnecessary messages as skipped with final status clearly shown](../images/en-US/mq-teaching-skipped.png)

## 5. Full-Stack Monitoring, Log Search, Distributed Tracing, and Alerting

- Target Roles: Platform Operator, Architect, On-Call Engineer.
- Three-Step Troubleshooting Workflow:
  1. **Scan Dashboards for Anomalies**: Open the monitoring overview and review platform health, request rate/errors/duration (RED), JVM memory and threads, and messaging/workflow health;
  2. **Follow Traces to the Bottleneck**: When an endpoint slows down or errors out, open Distributed Tracing and read the timeline waterfall to spot immediately whether time was spent in the gateway, database, or a specific cross-service call;
  3. **Inspect Logs & Verify Alerts**: Jump directly to centralized logs using the same request trace ID to inspect exact error context, then check the Alert Center for active alerts and silence/recovery statuses.

![Platform comprehensive monitoring dashboard: one-screen overview of core microservice availability, throughput, latency, and error rates](../images/en-US/monitor-platform.png)

![Service RED golden signals dashboard: real-time monitoring of request volume, error rate, and P95/P99 latency](../images/en-US/monitor-red.png)

![Cross-service distributed tracing view: waterfall timeline reveals exact latency breakdown across every service hop](../images/en-US/monitor-trace.png)

![Centralized log search dashboard: filter structured cluster logs in seconds by service, log level, and trace ID](../images/en-US/monitor-logs.png)

![Multi-language native Alert Center: centrally displays firing alert severity, duration, and resolution status](../images/en-US/monitor-alertmanager.png)

## Under-the-Hood Portal

- Want to understand how async messaging guarantees zero lost orders within local transactions and idempotent deduplication? Read [Reliable Async Messaging Principles](mq-principles.en.md).
- Want to see how system jobs and personal jobs share the scheduler without interfering with one another? Read [Distributed Scheduled Jobs Principles](distributed-jobs-principles.en.md).
- Want to master the three log collection pipelines and how the three observability pillars drive alerting? Read [Unified Logging Principles](logging-principles.en.md) and [Observability Principles](observability-principles.en.md).
- Previous tutorial: [Approval Workflow Tutorial](usage-workflow.en.md) · Continue to business tutorials: [CRM Sales Pipeline Tutorial](usage-crm.en.md).
