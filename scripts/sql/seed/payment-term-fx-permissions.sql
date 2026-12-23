-- BP-MDM-2026 WP-BP-04：客商工商预判重、付款条件与客商汇率权限（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, 'master:partner:preflight', '客商建档预判重', 'API', '', 3, 47, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent
  ON parent.tenant_id = tenant.id AND parent.permission_code = 'master:overview'
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = 'master:partner:preflight'
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code = 'master:partner:preflight';

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1
  AND role.role_code = 'SUPER_ADMIN'
  AND permission.permission_code = 'master:partner:preflight'
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );

INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, permissions.permission_code, permissions.permission_name, 'API', '', 3, permissions.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent
  ON parent.tenant_id = tenant.id AND parent.permission_code = 'finance:overview'
JOIN (
    SELECT 'finance:payment-term:list' AS permission_code, '付款条件查询' AS permission_name, 70 AS sort
    UNION ALL SELECT 'finance:payment-term:manage', '付款条件维护', 71
    UNION ALL SELECT 'finance:partner-fx:list', '客商汇率查询', 72
    UNION ALL SELECT 'finance:partner-fx:manage', '客商汇率维护', 73
    UNION ALL SELECT 'finance:partner-fx:import', '客商汇率导入', 74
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
    'finance:payment-term:list', 'finance:payment-term:manage',
    'finance:partner-fx:list', 'finance:partner-fx:manage', 'finance:partner-fx:import'
);

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1
  AND role.role_code = 'SUPER_ADMIN'
  AND permission.permission_code IN (
      'finance:payment-term:list', 'finance:payment-term:manage',
      'finance:partner-fx:list', 'finance:partner-fx:manage', 'finance:partner-fx:import'
  )
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
