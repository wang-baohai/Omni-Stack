-- 暂只为已启用项目盈利的租户补明细权限，保留既有角色授权范围。
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT parent.tenant_id, parent.id, 'finance:project-profit:detail', '查看项目盈利成本与来源',
       'API', '', 3, 36, 1, 'system'
FROM sys_permission parent
JOIN sys_permission read_permission
  ON read_permission.tenant_id = parent.tenant_id
 AND read_permission.permission_code = 'finance:project-profit:read'
WHERE parent.permission_code = 'finance:overview'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = parent.tenant_id
        AND existing.permission_code = 'finance:project-profit:detail'
  );

UPDATE sys_permission permission
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code = 'finance:project-profit:detail'
  AND parent.permission_code = 'finance:overview'
  AND permission.path = '';

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, detail.id
FROM sys_role role
JOIN sys_permission detail
  ON detail.tenant_id = role.tenant_id AND detail.permission_code = 'finance:project-profit:detail'
JOIN sys_permission read_permission
  ON read_permission.tenant_id = role.tenant_id
 AND read_permission.permission_code = 'finance:project-profit:read'
JOIN sys_role_permission existing_read
  ON existing_read.role_id = role.id AND existing_read.permission_id = read_permission.id
WHERE role.role_code = 'SUPER_ADMIN'
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = detail.id
  );
