---
name: omni-add-permission
description: Add a new RBAC permission end-to-end across backend @PreAuthorize, auth SQL seed, database/seed/manifest.yaml SHA-256, and frontend v-permission. Use when adding write endpoints or menu actions.
---

Read root `AGENTS.md`, `docs/architecture.md` (Section 11), and `docs/core-flows.md` (Flow 5).

1. **Backend Endpoint**: Declare `@PreAuthorize("hasAuthority('resource:action')")` on every external write endpoint (`POST`/`PUT`/`DELETE`/`PATCH`) and add `@OperLog` on business write operations (never in `omni-auth`). Confirm ArchUnit passes via `omni verify --changed`.
2. **Formal Seed SQL**: Add idempotent `INSERT` for the permission and role grants in `scripts/sql/seed/auth.sql` (or the domain's formal permission seed file). Follow `resource:action` naming; never grant wildcard role names.
3. **Liquibase Forward-Only Reference**: If adding a new permission seed file, add a forward-only YAML changeSet under `database/changelog/auth/` and register it in `db.changelog-auth.yaml`. Never modify already-executed changeSets.
4. **Refresh Manifest Digest**: Update the LF-normalized SHA-256 and expected row assertions in `database/seed/manifest.yaml`. Verify with `node tools/omni-cli/scripts/fact-drift-check.mjs` (or MCP `omni_seed_manifest`).
5. **Frontend Guard**: Add `v-permission="'resource:action'"` on every corresponding action button (`display: none`, never DOM removal) and sync 4-language i18n keys (`zh-CN`, `en-US`, `ja-JP`, `ko-KR`).
6. **Negative Verification**: Test unauthorized role returns `403` and unauthenticated request returns `401` inside local Docker.
