-- WP-501-S02 项目费控与盈利权限（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, codes.permission_code, codes.permission_name, 'API', '', 3, codes.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'finance:overview'
JOIN (
    SELECT 'finance:expense:create' AS permission_code, '创建项目费用' AS permission_name, 30 AS sort
    UNION ALL SELECT 'finance:advance:create', '创建项目借支', 31
    UNION ALL SELECT 'finance:advance:pay', '借支支付', 32
    UNION ALL SELECT 'finance:reimbursement:create', '创建项目报销', 33
    UNION ALL SELECT 'finance:project-revenue:create', '登记项目收入', 34
    UNION ALL SELECT 'finance:project-profit:read', '查看项目盈利', 35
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
WHERE permission.permission_code IN ('finance:expense:create', 'finance:advance:create',
    'finance:advance:pay', 'finance:reimbursement:create',
    'finance:project-revenue:create', 'finance:project-profit:read');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
WHERE role.tenant_id = (SELECT id FROM sys_tenant WHERE tenant_code = 'default')
  AND role.role_code = 'SUPER_ADMIN'
  AND permission.permission_code IN ('finance:expense:create', 'finance:advance:create',
      'finance:advance:pay', 'finance:reimbursement:create',
      'finance:project-revenue:create', 'finance:project-profit:read')
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
