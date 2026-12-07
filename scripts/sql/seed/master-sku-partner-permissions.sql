-- WP-002-S02 SKU、伙伴与来源映射权限（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, codes.permission_code, codes.permission_name, 'API', '', 3, codes.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent
  ON parent.tenant_id = tenant.id AND parent.permission_code = 'master:overview'
JOIN (
    SELECT 'master:sku:list' AS permission_code, '查询 SKU' AS permission_name, 21 AS sort
    UNION ALL SELECT 'master:sku:create', '新建 SKU', 22
    UNION ALL SELECT 'master:sku:update', '修改 SKU', 23
    UNION ALL SELECT 'master:sku:disable', '停用 SKU', 24
    UNION ALL SELECT 'master:sku:conversion', '维护单位换算', 25
    UNION ALL SELECT 'master:partner:list', '查询伙伴', 26
    UNION ALL SELECT 'master:partner:create', '新建伙伴', 27
    UNION ALL SELECT 'master:partner:update', '修改伙伴', 28
    UNION ALL SELECT 'master:partner:role', '维护伙伴角色', 29
    UNION ALL SELECT 'master:mapping:import', '导入旧来源', 30
    UNION ALL SELECT 'master:mapping:review', '处理来源映射复核', 31
    UNION ALL SELECT 'master:mapping:resolve', '解析来源映射', 32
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
WHERE permission.permission_code IN (
    'master:sku:list', 'master:sku:create', 'master:sku:update', 'master:sku:disable', 'master:sku:conversion',
    'master:partner:list', 'master:partner:create', 'master:partner:update', 'master:partner:role',
    'master:mapping:import', 'master:mapping:review', 'master:mapping:resolve'
);

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id
WHERE role.tenant_id = (SELECT id FROM sys_tenant WHERE tenant_code = 'default')
  AND role.role_code = 'SUPER_ADMIN'
  AND permission.permission_code IN (
      'master:sku:list', 'master:sku:create', 'master:sku:update', 'master:sku:disable', 'master:sku:conversion',
      'master:partner:list', 'master:partner:create', 'master:partner:update', 'master:partner:role',
      'master:mapping:import', 'master:mapping:review', 'master:mapping:resolve'
  )
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
