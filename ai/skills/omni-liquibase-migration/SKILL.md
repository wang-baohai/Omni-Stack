---
name: omni-liquibase-migration
description: Create forward-only Liquibase YAML schema migrations and verify fresh/upgrade execution via omni-db-migrator in local Docker.
---

Read `database/AGENTS.md`, `docs/architecture.md` (Section 9.2), and `docs/repository-governance.md`.

1. **Forward-Only Rule**: Never edit, reorder, or delete any previously executed Liquibase changeSet. Always append a new numbered YAML file under `database/changelog/<module>/` and include it from `db.changelog-<module>.yaml`.
2. **Tenant & Audit Columns**: Multi-tenant business tables must include `tenant_id` (and `owner_user_id`/`owner_unit_id` if DataScope-protected), `version` (when using optimistic lock), `deleted`, `create_by`, `create_time`, `update_by`, `update_time`. Unique indexes on tenant tables must include `tenant_id`.
3. **Monetary & Timestamp Types**: Use `DECIMAL(p,s)` for monetary/rate amounts (transported as decimal strings in JSON) and `DATETIME` (`yyyy-MM-dd HH:mm:ss`) for timestamps.
4. **Outbox DDL Ownership**: Never duplicate `sys_mq_message` DDL. Include `database/changelog/common/db.changelog-common-mq.yaml` when onboarding a service to Transactional Outbox.
5. **Seed Synchronization**: Keep `.sql` files strictly under `scripts/sql/seed/` with idempotent seed data only, and refresh `database/seed/manifest.yaml` LF SHA-256.
6. **Docker Verification**: Build `omni-db-migrator` and verify fresh + upgrade replay in an isolated disposable MySQL container before replacing the local `omni-stack` migrator.
