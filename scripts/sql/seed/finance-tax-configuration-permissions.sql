-- WP-B02-S02 财务税务配置和受控票据权限。
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, item.code, item.name, 'API', '', 3, item.order_no, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'finance:overview'
CROSS JOIN (
    SELECT 'finance:tax:read' AS code, '查询批准的税务配置' AS name, 57 AS order_no
    UNION ALL SELECT 'finance:tax:configure', '发布批准的税务配置', 58
    UNION ALL SELECT 'finance:tax:import', '接收外部税务票据', 59
) item
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
    SELECT 1 FROM sys_permission existing WHERE existing.tenant_id = tenant.id
      AND existing.permission_code = item.code
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code IN ('finance:tax:read', 'finance:tax:configure', 'finance:tax:import');

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
  AND permission.permission_code IN ('finance:tax:read', 'finance:tax:configure', 'finance:tax:import')
WHERE role.status = 1 AND role.role_code = 'SUPER_ADMIN';
