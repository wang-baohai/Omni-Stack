-- WP-502 HR 权限与角色（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, 0, 'hr', 'HR', 'DIRECTORY', '', 1, 70, 1, 'system'
FROM sys_tenant tenant
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = 'hr'
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
SET permission.path = CONCAT('/', permission.id, '/')
WHERE permission.permission_code = 'hr';

INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, 'hr:overview', 'HR概览', 'MENU', '', 2, 1, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'hr'
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = 'hr:overview'
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code = 'hr:overview';

INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, codes.permission_code, codes.permission_name, 'API', '', 3, codes.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'hr:overview'
JOIN (
    SELECT 'hr:read' AS permission_code, '查看员工与本人数据' AS permission_name, 1 AS sort
    UNION ALL SELECT 'hr:employee:create', '维护员工档案', 2
    UNION ALL SELECT 'hr:employee:sensitive', '查看员工敏感字段', 3
    UNION ALL SELECT 'hr:attendance:self', '本人考勤', 4
    UNION ALL SELECT 'hr:attendance:manage', '团队考勤维护', 5
    UNION ALL SELECT 'hr:leave:self', '本人休假', 6
    UNION ALL SELECT 'hr:leave:balance:manage', '休假额度与代提交', 7
    UNION ALL SELECT 'hr:payroll:manage', '工资批次导入与交接', 8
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
WHERE permission.permission_code IN ('hr:read', 'hr:employee:create',
    'hr:employee:sensitive', 'hr:attendance:self', 'hr:attendance:manage',
    'hr:leave:self', 'hr:leave:balance:manage', 'hr:payroll:manage');

INSERT INTO sys_role (tenant_id, role_code, role_name, data_scope, sort, status, create_by)
SELECT tenant.id, 'HR_ADMIN', 'HR Administrator', 'ALL', 50, 1, 'system'
FROM sys_tenant tenant
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_role existing
      WHERE existing.tenant_id = tenant.id AND existing.role_code = 'HR_ADMIN'
  );

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
WHERE role.tenant_id = (SELECT id FROM sys_tenant WHERE tenant_code = 'default')
  AND role.role_code IN ('SUPER_ADMIN', 'HR_ADMIN')
  AND permission.permission_code IN ('hr', 'hr:overview', 'hr:read',
      'hr:employee:create', 'hr:employee:sensitive', 'hr:attendance:self',
      'hr:attendance:manage', 'hr:leave:self', 'hr:leave:balance:manage',
      'hr:payroll:manage')
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
WHERE role.tenant_id = (SELECT id FROM sys_tenant WHERE tenant_code = 'default')
  AND role.role_code = 'EMPLOYEE'
  AND permission.permission_code IN ('hr', 'hr:overview', 'hr:read',
      'hr:attendance:self', 'hr:leave:self')
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
WHERE role.tenant_id = (SELECT id FROM sys_tenant WHERE tenant_code = 'default')
  AND role.role_code = 'DEPT_LEADER'
  AND permission.permission_code IN ('hr', 'hr:overview', 'hr:read',
      'hr:attendance:self', 'hr:attendance:manage', 'hr:leave:self')
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
