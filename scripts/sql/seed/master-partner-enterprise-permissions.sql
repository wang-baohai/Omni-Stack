-- @generated-by: BP-MDM-2026；企业级客商主数据细粒度 API 权限（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, permissions.permission_code, permissions.permission_name, 'API', '', 3, permissions.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent
  ON parent.tenant_id = tenant.id AND parent.permission_code = 'master:overview'
JOIN (
    SELECT 'master:partner:legal-entity:list' AS permission_code, '客商法人绑定查询' AS permission_name, 33 AS sort
    UNION ALL SELECT 'master:partner:legal-entity:manage', '客商法人绑定维护', 34
    UNION ALL SELECT 'master:partner:profile:list', '客商资料查询', 35
    UNION ALL SELECT 'master:partner:profile:manage', '客商资料维护', 36
    UNION ALL SELECT 'master:partner:group:list', '客商群组查询', 37
    UNION ALL SELECT 'master:partner:group:manage', '客商群组维护', 38
    UNION ALL SELECT 'master:pii:view', '客商敏感信息查看', 39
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
    'master:partner:legal-entity:list', 'master:partner:legal-entity:manage',
    'master:partner:profile:list', 'master:partner:profile:manage',
    'master:partner:group:list', 'master:partner:group:manage',
    'master:pii:view'
);

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1
  AND role.role_code = 'SUPER_ADMIN'
  AND permission.permission_code IN (
      'master:partner:legal-entity:list', 'master:partner:legal-entity:manage',
      'master:partner:profile:list', 'master:partner:profile:manage',
      'master:partner:group:list', 'master:partner:group:manage',
      'master:pii:view'
  )
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
