# omni-procurement/AGENTS.md

- 权威事实：`docs/procurement.md` 与 `docs/design/procurement-design.md`。
- TenantLine 仅拦 `proc_*` 业务表，绝不拦截 `sys_mq_message`。
- DataScope 按聚合根区分：请购用 requester 列，RFQ/PO/GR 用 owner 列，子表经聚合根继承；物料/品类/路由/配置为租户共享。
- 审批运行时留在 `omni-workflow`，禁止引入 Flowable 或 `omni-common-workflow`（由 ArchUnit 强制）。
