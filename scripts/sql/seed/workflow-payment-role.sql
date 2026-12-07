-- 付款审批岗位由试点法人授权人员显式分配。
INSERT IGNORE INTO sys_role (tenant_id, role_code, role_name, data_scope, status, create_by)
SELECT id, 'ERP_PAYMENT_APPROVER', 'ERP付款审批人', 'DEPT', 1, 'system'
FROM sys_tenant tenant WHERE tenant_code = 'default'
  AND EXISTS (SELECT 1 FROM sys_permission permission WHERE permission.tenant_id = tenant.id
              AND permission.permission_code = 'workflow:approval:complete');

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, permission.id
FROM sys_role r
JOIN sys_tenant tenant ON tenant.id = r.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = r.tenant_id AND permission.status = 1
WHERE r.role_code = 'ERP_PAYMENT_APPROVER' AND r.status = 1
  AND permission.permission_code IN (
      'workflow', 'workflow:instance', 'workflow:task:todo', 'workflow:approval:complete'
  );
