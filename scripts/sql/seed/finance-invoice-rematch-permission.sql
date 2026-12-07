-- 供应商账单差异的更正和重匹配权限。财务岗位按实际授权分配。
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT parent.tenant_id, parent.id, 'finance:invoice:rematch', '更正并重匹配供应商账单',
       'API', '', parent.depth + 1, 22, 1, 'system'
FROM sys_permission parent
WHERE parent.permission_code = 'finance:overview'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = parent.tenant_id
        AND existing.permission_code = 'finance:invoice:rematch'
  );

UPDATE sys_permission permission
JOIN sys_permission parent ON parent.tenant_id = permission.tenant_id AND parent.id = permission.parent_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code = 'finance:invoice:rematch'
  AND permission.path = '';

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
    AND permission.permission_code = 'finance:invoice:rematch'
WHERE role.role_code = 'SUPER_ADMIN';
