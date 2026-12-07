-- 业务负责人分配付款岗位。种子只定义权限与角色。
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT parent.tenant_id, parent.id, 'finance:payment:submit', '提交供应商付款审批', 'API', '', 3, 33, 1, 'system'
FROM sys_permission parent
JOIN sys_tenant tenant ON tenant.id = parent.tenant_id AND tenant.tenant_code = 'default'
WHERE parent.permission_code = 'finance:overview'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = parent.tenant_id AND existing.permission_code = 'finance:payment:submit'
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code = 'finance:payment:submit';

INSERT IGNORE INTO sys_role (tenant_id, role_code, role_name, data_scope, status, create_by)
SELECT tenant.id, roles.role_code, roles.role_name, 'DEPT', 1, 'system'
FROM sys_tenant tenant
JOIN (
    SELECT 'ERP_PAYMENT_APPLICANT' AS role_code, 'ERP付款申请人' AS role_name
    UNION ALL SELECT 'ERP_PAYMENT_CASHIER', 'ERP付款出纳'
) roles
WHERE tenant.tenant_code = 'default'
  AND EXISTS (SELECT 1 FROM sys_permission permission WHERE permission.tenant_id = tenant.id
              AND permission.permission_code = 'finance:payment:submit');

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1 AND (
    (role.role_code = 'SUPER_ADMIN' AND permission.permission_code = 'finance:payment:submit')
    OR (role.role_code IN ('ERP_PAYMENT_APPLICANT', 'ERP_PAYMENT_CASHIER')
        AND permission.permission_code IN ('finance', 'finance:overview', 'finance:read', 'finance:payment:list'))
    OR (role.role_code = 'ERP_PAYMENT_APPLICANT'
        AND permission.permission_code IN ('finance:payment:create', 'finance:payment:submit'))
    OR (role.role_code = 'ERP_PAYMENT_CASHIER' AND permission.permission_code = 'finance:payment:confirm')
);
