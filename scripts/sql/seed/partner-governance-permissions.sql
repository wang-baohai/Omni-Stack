-- BP-MDM-2026 WP-BP-03：客商治理与 CRM 字段级权限（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, permissions.permission_code, permissions.permission_name, 'API', '', 3, permissions.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent
  ON parent.tenant_id = tenant.id AND parent.permission_code = 'master:overview'
JOIN (
    SELECT 'master:partner:rename' AS permission_code, '客商更名' AS permission_name, 40 AS sort
    UNION ALL SELECT 'master:partner:tax-change', '客商税号/开票信息变更', 41
    UNION ALL SELECT 'master:partner:blacklist', '客商黑名单命令', 42
    UNION ALL SELECT 'master:partner:change:submit', '客商变更提交', 43
    UNION ALL SELECT 'master:partner:finance-approve', '客商财务审补录', 44
    UNION ALL SELECT 'master:policy:list', '客商治理策略查询', 45
    UNION ALL SELECT 'master:policy:manage', '客商治理策略维护', 46
) permissions
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id
        AND existing.permission_code = permissions.permission_code
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code IN (
    'master:partner:rename', 'master:partner:tax-change', 'master:partner:blacklist',
    'master:partner:change:submit', 'master:partner:finance-approve',
    'master:policy:list', 'master:policy:manage'
);

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1
  AND role.role_code = 'SUPER_ADMIN'
  AND permission.permission_code IN (
      'master:partner:rename', 'master:partner:tax-change', 'master:partner:blacklist',
      'master:partner:change:submit', 'master:partner:finance-approve',
      'master:policy:list', 'master:policy:manage'
  )
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );

INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, permissions.permission_code, permissions.permission_name, 'API', '', 3, permissions.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent
  ON parent.tenant_id = tenant.id AND parent.permission_code = 'crm:customer'
JOIN (
    SELECT 'crm:customer:rename' AS permission_code, '客户更名' AS permission_name, 8 AS sort
    UNION ALL SELECT 'crm:customer:tax-change', '客户税号变更', 9
) permissions
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id
        AND existing.permission_code = permissions.permission_code
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code IN ('crm:customer:rename', 'crm:customer:tax-change');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1
  AND role.role_code IN ('SUPER_ADMIN', 'CRM_ADMIN')
  AND permission.permission_code IN ('crm:customer:rename', 'crm:customer:tax-change')
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
