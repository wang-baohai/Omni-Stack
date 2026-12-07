-- 功能授权与实际组织、法人的对应关系由岗位管理员按批准的章程维护。
INSERT IGNORE INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, 'finance:stocktake:resolve', '提交和重试盘点处置', 'API',
       '', 3, 47, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'finance:overview'
WHERE tenant.tenant_code = 'default';

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code = 'finance:stocktake:resolve';

INSERT IGNORE INTO sys_role (tenant_id, role_code, role_name, data_scope, status, create_by)
SELECT tenant.id, approval_role.role_code, approval_role.role_name, 'DEPT', 1, 'system'
FROM sys_tenant tenant
CROSS JOIN (
    SELECT 'ERP_STOCKTAKE_APPLICANT' AS role_code, 'ERP盘点处置申请人' AS role_name
    UNION ALL SELECT 'ERP_STOCKTAKE_APPROVER', 'ERP盘点处置审批人'
) approval_role
WHERE tenant.tenant_code = 'default';

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1 AND (
    (role.role_code = 'SUPER_ADMIN' AND permission.permission_code = 'finance:stocktake:resolve')
    OR (role.role_code = 'ERP_STOCKTAKE_APPLICANT'
        AND permission.permission_code IN ('finance', 'finance:overview', 'finance:stocktake:list', 'finance:stocktake:resolve',
                                           'workflow', 'workflow:instance', 'workflow:instance:terminate'))
    OR (role.role_code = 'ERP_STOCKTAKE_APPROVER'
        AND permission.permission_code IN ('workflow', 'workflow:instance', 'workflow:task:todo', 'workflow:approval:complete'))
);
