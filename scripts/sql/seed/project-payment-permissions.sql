-- 项目付款岗位由授权责任人分配，项目成员关系继续由 Project 维护。
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, codes.permission_code, codes.permission_name, 'API', '', 3, codes.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'finance:overview'
JOIN (
    SELECT 'finance:project-payment:list' AS permission_code, '查询项目付款' AS permission_name, 37 AS sort
    UNION ALL SELECT 'finance:project-payment:submit', '提交项目付款审批', 38
    UNION ALL SELECT 'finance:reimbursement:pay', '确认报销出款', 39
) codes
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (SELECT 1 FROM sys_permission existing WHERE existing.tenant_id = tenant.id
                   AND existing.permission_code = codes.permission_code);

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code IN ('finance:project-payment:list', 'finance:project-payment:submit', 'finance:reimbursement:pay');

INSERT IGNORE INTO sys_role (tenant_id, role_code, role_name, data_scope, status, create_by)
SELECT tenant.id, roles.role_code, roles.role_name, 'DEPT', 1, 'system'
FROM sys_tenant tenant
JOIN (
    SELECT 'ERP_PROJECT_PAYMENT_APPLICANT' AS role_code, 'ERP项目付款申请人' AS role_name
    UNION ALL SELECT 'ERP_PROJECT_PAYMENT_CASHIER', 'ERP项目付款出纳'
) roles
WHERE tenant.tenant_code = 'default'
  AND EXISTS (SELECT 1 FROM sys_permission permission WHERE permission.tenant_id = tenant.id
              AND permission.permission_code = 'finance:project-payment:submit');

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1 AND (
    (role.role_code = 'SUPER_ADMIN' AND permission.permission_code IN (
        'finance:project-payment:list', 'finance:project-payment:submit', 'finance:reimbursement:pay'))
    OR (role.role_code IN ('ERP_PROJECT_PAYMENT_APPLICANT', 'ERP_PROJECT_PAYMENT_CASHIER')
        AND permission.permission_code IN ('finance', 'finance:overview', 'finance:read', 'finance:project-payment:list', 'project:read'))
    OR (role.role_code = 'ERP_PROJECT_PAYMENT_APPLICANT'
        AND permission.permission_code IN ('finance:advance:create', 'finance:reimbursement:create', 'finance:project-payment:submit'))
    OR (role.role_code = 'ERP_PROJECT_PAYMENT_CASHIER'
        AND permission.permission_code IN ('finance:advance:pay', 'finance:reimbursement:pay'))
);
