-- 直属主管和替补 HR 由组织管理员按实际组织和岗位分别授权。
INSERT IGNORE INTO sys_role (tenant_id, role_code, role_name, data_scope, status, create_by)
SELECT tenant.id, approval_role.role_code, approval_role.role_name, 'DEPT', 1, 'system'
FROM sys_tenant tenant
JOIN (
    SELECT 'ERP_LEAVE_MANAGER' AS role_code, 'ERP休假直属主管' AS role_name
    UNION ALL SELECT 'ERP_LEAVE_HR', 'ERP休假替补审批HR'
) approval_role
WHERE tenant.tenant_code = 'default'
  AND EXISTS (SELECT 1 FROM sys_permission permission WHERE permission.tenant_id = tenant.id
              AND permission.permission_code = 'workflow:approval:complete');

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, permission.id
FROM sys_role r
JOIN sys_tenant tenant ON tenant.id = r.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = r.tenant_id AND permission.status = 1
WHERE r.role_code IN ('ERP_LEAVE_MANAGER', 'ERP_LEAVE_HR') AND r.status = 1
  AND permission.permission_code IN ('workflow', 'workflow:instance', 'workflow:task:todo', 'workflow:approval:complete');
