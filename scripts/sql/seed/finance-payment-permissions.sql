-- WP-104-S02 供应商付款权限（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, codes.permission_code, codes.permission_name, 'API', '', 3, codes.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id
    AND parent.permission_code = 'finance:overview'
JOIN (
    SELECT 'finance:payment:create' AS permission_code, '创建供应商付款' AS permission_name, 30 AS sort
    UNION ALL SELECT 'finance:payment:confirm', '确认供应商付款', 31
    UNION ALL SELECT 'finance:payment:list', '查询供应商付款', 32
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
    'finance:payment:create',
    'finance:payment:confirm',
    'finance:payment:list'
);

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
    AND permission.permission_code IN (
        'finance:payment:create',
        'finance:payment:confirm',
        'finance:payment:list'
    )
WHERE role.tenant_id = (SELECT id FROM sys_tenant WHERE tenant_code = 'default')
  AND EXISTS (
      SELECT 1 FROM sys_role_permission existing_grant
      JOIN sys_permission granted_permission ON granted_permission.id = existing_grant.permission_id
      WHERE existing_grant.role_id = role.id
        AND granted_permission.permission_code = 'finance:invoice:create'
  )
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
