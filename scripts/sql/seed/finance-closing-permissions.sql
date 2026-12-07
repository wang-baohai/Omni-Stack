-- WP-203 期初/关账/报表权限（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, codes.permission_code, codes.permission_name, 'API', '', 3, codes.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id
    AND parent.permission_code = 'finance:overview'
JOIN (
    SELECT 'finance:opening:import' AS permission_code, '导入期初' AS permission_name, 60 AS sort
    UNION ALL SELECT 'finance:opening:list', '查询期初批次', 61
    UNION ALL SELECT 'finance:closing:execute', '执行期间关账', 62
    UNION ALL SELECT 'finance:report:read', '查询财务报表', 63
) codes
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id
        AND existing.permission_code = codes.permission_code
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code IN (
    'finance:opening:import', 'finance:opening:list',
    'finance:closing:execute', 'finance:report:read'
);

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
    AND permission.permission_code IN (
        'finance:opening:import', 'finance:opening:list',
        'finance:closing:execute', 'finance:report:read'
    )
WHERE role.tenant_id = (SELECT id FROM sys_tenant WHERE tenant_code = 'default')
  AND role.role_code = 'SUPER_ADMIN'
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
