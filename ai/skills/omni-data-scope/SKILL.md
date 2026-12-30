---
name: omni-data-scope
description: Configure TenantLine and DataScope table mappings, interceptor order, ThreadLocal cleanup, and cross-tenant/cross-owner negative tests.
---

Read `docs/architecture.md` (Section 11.3), `docs/backend-patterns.md`, and `docs/core-flows.md` (Flow 6).

1. **Interceptor Ordering**: Ensure `TenantLineInnerInterceptor` (for domain tables only, excluding `sys_mq_message`) and `DataPermissionInterceptor` are registered strictly **before** `PaginationInnerInterceptor`.
2. **Exact Table Mapping**: Register owned tables in the service's `TenantTablePolicy` and `DataScopeTablePolicy` / `DataPermissionHandler`. Never append `owner_user_id`/`owner_unit_id` conditions to child tables that do not contain those columns; inherit child visibility via aggregate root joins or subqueries.
3. **ThreadLocal Hygiene**: Always clear `DataScopeContext` in a `finally` block.
4. **Write Path Guard**: Enforce row-level ownership/scope checks on update/delete/state-transition commands (AccessGuard) in addition to read-side MyBatis SQL interception.
5. **Negative Tests**: Verify cross-tenant access (404/403), cross-owner access under `SELF`/`DEPT` scope, missing scope context rejection, and `sys_mq_message` bypass via unit tests and disposable MySQL integration tests.
