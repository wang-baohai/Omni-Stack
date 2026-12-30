---
name: omni-crud-scaffold
description: Generate deterministic single-table full-stack CRUD slices across omni-common-service business modules using omni generate crud.
---

Read `docs/guides/scaffold-development.md` (Section 4) and `scaffold/schemas/crud.schema.json`.

1. **Validate Scope First**: Use `generate crud` only for standard single-table CRUD aggregates without complex state machines or cross-service Sagas. Check `scaffold/catalog/modules.yaml` to verify the target business module declares `crudTarget`.
2. **Prepare Spec YAML**: Author a spec under `scaffold/specs/<name>.yaml` obeying type contracts (`BigDecimal` with `decimalAsString: true`, `LocalDateTime` with `yyyy-MM-dd HH:mm:ss`, explicit `maskStrategy` for PII fields, `tenantId` in all unique constraints on tenant tables, `SUPER_ADMIN` included in `roleCodes`).
3. **Check → Dry-Run → Apply**:
   - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- generate crud --spec <spec> --check`
   - `docker compose -p omni-stack-tools -f compose.tools.yaml run --rm cli npm run dev -- generate crud --spec <spec> --dry-run`
   - Inspect every planned file change, then re-run with `--apply`.
4. **Verify Guardrails & Translations**: Run `omni verify --changed` (ArchUnit + Checkstyle + SpotBugs + unit tests + frontend lint/build + `fact:drift:check`). Translate placeholder UI labels across `zh-CN`, `en-US`, `ja-JP`, `ko-KR` and verify `ui:i18n:check`.
