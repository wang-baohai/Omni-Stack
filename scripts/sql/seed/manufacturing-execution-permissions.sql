-- WP-402-S01 工单执行权限（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, codes.permission_code, codes.permission_name, 'API', '', 3, codes.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'manufacturing:overview'
JOIN (
    SELECT 'manufacturing:work-order:release' AS permission_code, '下达工单' AS permission_name, 10 AS sort
    UNION ALL SELECT 'manufacturing:work-order:issue', '工单领料', 11
    UNION ALL SELECT 'manufacturing:work-order:return', '工单退料', 12
    UNION ALL SELECT 'manufacturing:work-order:confirm-operation', '确认工序', 13
    UNION ALL SELECT 'manufacturing:work-order:complete', '完工入库', 14
    UNION ALL SELECT 'manufacturing:qc:judge', '完工质检判定', 15
) codes
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = codes.permission_code
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code IN ('manufacturing:work-order:release', 'manufacturing:work-order:issue',
    'manufacturing:work-order:return', 'manufacturing:work-order:confirm-operation',
    'manufacturing:work-order:complete', 'manufacturing:qc:judge');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
WHERE role.tenant_id = (SELECT id FROM sys_tenant WHERE tenant_code = 'default')
  AND role.role_code = 'SUPER_ADMIN'
  AND permission.permission_code IN ('manufacturing:work-order:release', 'manufacturing:work-order:issue',
      'manufacturing:work-order:return', 'manufacturing:work-order:confirm-operation',
      'manufacturing:work-order:complete', 'manufacturing:qc:judge')
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
