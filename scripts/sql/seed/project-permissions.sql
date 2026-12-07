-- WP-501-S01 项目域权限（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, 0, 'project', 'Project', 'DIRECTORY', '', 1, 60, 1, 'system'
FROM sys_tenant tenant
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = 'project'
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
SET permission.path = CONCAT('/', permission.id, '/')
WHERE permission.permission_code = 'project';

INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, 'project:overview', 'Project概览', 'MENU', '', 2, 1, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'project'
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = 'project:overview'
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code = 'project:overview';

INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, codes.permission_code, codes.permission_name, 'API', '', 3, codes.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'project:overview'
JOIN (
    SELECT 'project:read' AS permission_code, '查看项目与工时' AS permission_name, 1 AS sort
    UNION ALL SELECT 'project:create', '创建项目', 2
    UNION ALL SELECT 'project:member:manage', '管理项目成员', 3
    UNION ALL SELECT 'project:task:create', '维护项目任务', 4
    UNION ALL SELECT 'project:budget:create', '维护预算基线', 5
    UNION ALL SELECT 'project:timesheet:create', '录入与提交工时', 6
    UNION ALL SELECT 'project:timesheet:confirm', '确认或退回工时', 7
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
WHERE permission.permission_code IN ('project:read', 'project:create',
    'project:member:manage', 'project:task:create', 'project:budget:create',
    'project:timesheet:create', 'project:timesheet:confirm');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
WHERE role.tenant_id = (SELECT id FROM sys_tenant WHERE tenant_code = 'default')
  AND role.role_code = 'SUPER_ADMIN'
  AND permission.permission_code IN ('project', 'project:overview', 'project:read',
      'project:create', 'project:member:manage', 'project:task:create',
      'project:budget:create', 'project:timesheet:create', 'project:timesheet:confirm')
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
