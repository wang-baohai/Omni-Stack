-- ERP 采购收货独立质检权限。其他角色由业务管理员按岗位授权。
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT parent.tenant_id, parent.id, 'procurement:goods-receipt:quality', '登记采购收货质检',
       'API', '', parent.depth + 1, 4, 1, 'system'
FROM sys_permission parent
WHERE parent.permission_code = 'procurement:goods-receipt'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = parent.tenant_id
        AND existing.permission_code = 'procurement:goods-receipt:quality'
  );

UPDATE sys_permission permission
JOIN sys_permission parent ON parent.tenant_id = permission.tenant_id AND parent.id = permission.parent_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code = 'procurement:goods-receipt:quality'
  AND permission.path = '';

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
    AND permission.permission_code = 'procurement:goods-receipt:quality'
WHERE role.role_code = 'SUPER_ADMIN';
