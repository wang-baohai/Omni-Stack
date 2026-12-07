-- Q-14：盘点确认、盘点查询与财务待处理子账权限。
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, codes.permission_code, codes.permission_name, 'API',
       '', 3, codes.sort_value, 1, 'system'
FROM sys_tenant tenant
JOIN (
    SELECT 'inventory:overview' AS parent_code, 'inventory:stocktake:list' AS permission_code,
           '查看库存盘点' AS permission_name, 13 AS sort_value
    UNION ALL SELECT 'inventory:overview', 'inventory:stocktake:confirm', '确认库存盘点', 14
    UNION ALL SELECT 'finance:overview', 'finance:stocktake:list', '查看盘点待处理子账', 46
) codes
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = codes.parent_code
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = codes.permission_code
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code IN
    ('inventory:stocktake:list', 'inventory:stocktake:confirm', 'finance:stocktake:list');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
WHERE role.role_code = 'SUPER_ADMIN'
  AND permission.permission_code IN
      ('inventory:stocktake:list', 'inventory:stocktake:confirm', 'finance:stocktake:list')
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
