-- generated-by: @omni-stack/cli 0.6.1；模板 1.5.1
-- 主数据服务模块权限模板（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, 0, 'master', '主数据服务', 'DIRECTORY', '', 1, 50, 1, 'system'
FROM sys_tenant tenant
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = 'master'
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
SET permission.path = CONCAT('/', permission.id, '/')
WHERE permission.permission_code = 'master';

INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, 'master:overview', '主数据服务概览', 'MENU', '', 2, 1, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'master'
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = 'master:overview'
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code = 'master:overview';

INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, 'master:read', '查看主数据服务', 'API', '', 3, 1, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'master:overview'
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = 'master:read'
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code = 'master:read';

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
WHERE role.tenant_id = (SELECT id FROM sys_tenant WHERE tenant_code = 'default')
  AND role.role_code = 'SUPER_ADMIN'
  AND permission.permission_code IN ('master', 'master:overview', 'master:read')
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );

-- 法人域接口权限（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, codes.permission_code, codes.permission_name, 'API', '', 3, codes.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent
  ON parent.tenant_id = tenant.id AND parent.permission_code = 'master:overview'
JOIN (
    SELECT 'master:legal-entity:list' AS permission_code, '查询法人' AS permission_name, 11 AS sort
    UNION ALL SELECT 'master:legal-entity:create', '新建法人', 12
    UNION ALL SELECT 'master:legal-entity:update', '修改法人', 13
    UNION ALL SELECT 'master:legal-entity:mapping', '维护组织法人映射', 14
    UNION ALL SELECT 'master:legal-entity:summary', '查询授权法人', 15
) codes
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = codes.permission_code
  );

-- 法人管理菜单（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, 'master:legal-entity', '法人管理', 'MENU', '', 2, 2, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent
  ON parent.tenant_id = tenant.id AND parent.permission_code = 'master'
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = 'master:legal-entity'
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code IN (
    'master:legal-entity',
    'master:legal-entity:list', 'master:legal-entity:create', 'master:legal-entity:update',
    'master:legal-entity:mapping', 'master:legal-entity:summary'
);

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
WHERE role.tenant_id = (SELECT id FROM sys_tenant WHERE tenant_code = 'default')
  AND role.role_code = 'SUPER_ADMIN'
  AND permission.permission_code IN (
      'master:legal-entity',
      'master:legal-entity:list', 'master:legal-entity:create', 'master:legal-entity:update',
      'master:legal-entity:mapping', 'master:legal-entity:summary'
  )
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );

