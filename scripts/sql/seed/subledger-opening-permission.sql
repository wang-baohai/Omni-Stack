-- WP-203-S01 依据同一原凭证导入应收应付未清。
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, 'finance:opening:subledger', '核准往来期初导入', 'API', '', 3, 65, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'finance:overview'
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
    SELECT 1 FROM sys_permission existing WHERE existing.tenant_id = tenant.id
      AND existing.permission_code = 'finance:opening:subledger'
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code = 'finance:opening:subledger';

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
  AND permission.permission_code = 'finance:opening:subledger'
WHERE role.status = 1 AND role.role_code = 'SUPER_ADMIN';
