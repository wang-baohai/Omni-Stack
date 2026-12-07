-- WP-203-S01 已批准未结采购清单的接收和查询。
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT t.id, p.id, 'procurement:purchase-order:opening', '核准未结采购导入', 'API',
       CONCAT(p.path, 'opening/'), 3, 30, 1, 'system'
FROM sys_tenant t JOIN sys_permission p ON p.tenant_id = t.id AND p.permission_code = 'procurement:purchase-order'
WHERE t.tenant_code = 'default' AND NOT EXISTS (
  SELECT 1 FROM sys_permission e WHERE e.tenant_id=t.id AND e.permission_code='procurement:purchase-order:opening'
);

UPDATE sys_permission p
JOIN sys_tenant t ON t.id=p.tenant_id AND t.tenant_code='default'
JOIN sys_permission parent ON parent.id=p.parent_id AND parent.tenant_id=p.tenant_id
SET p.path=CONCAT(parent.path,p.id,'/')
WHERE p.permission_code='procurement:purchase-order:opening';

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r JOIN sys_tenant t ON r.tenant_id=t.id AND t.tenant_code='default'
JOIN sys_permission p ON p.tenant_id=t.id AND p.permission_code='procurement:purchase-order:opening' AND p.status=1
WHERE r.role_code='SUPER_ADMIN' AND r.status=1;
