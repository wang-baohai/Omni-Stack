-- BP-MDM-2026 WP-BP-05：客商信控资金池权限（自然键幂等）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, permissions.permission_code, permissions.permission_name, 'API', '', 3, permissions.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent
  ON parent.tenant_id = tenant.id AND parent.permission_code = 'finance:overview'
JOIN (
    SELECT 'finance:credit:list' AS permission_code, '信控资金池查询' AS permission_name, 80 AS sort
    UNION ALL SELECT 'finance:credit:manage', '信控资金池维护', 81
    UNION ALL SELECT 'finance:credit:recharge', '信控预收充值', 82
    UNION ALL SELECT 'finance:credit:temp-limit', '信控额度审批申请', 83
    UNION ALL SELECT 'finance:credit:freeze-toggle', '信控冻结开关', 84
    UNION ALL SELECT 'finance:credit:reconcile', '信控对账巡检', 85
    UNION ALL SELECT 'finance:credit:reset-migrate', '信控重算与池迁移', 86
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
    'finance:credit:list', 'finance:credit:manage', 'finance:credit:recharge',
    'finance:credit:temp-limit', 'finance:credit:freeze-toggle',
    'finance:credit:reconcile', 'finance:credit:reset-migrate'
);

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1
  AND role.role_code IN ('SUPER_ADMIN', 'ERP_PAYMENT_APPROVER')
  AND permission.permission_code IN (
      'finance:credit:list', 'finance:credit:manage', 'finance:credit:recharge',
      'finance:credit:temp-limit', 'finance:credit:freeze-toggle',
      'finance:credit:reconcile', 'finance:credit:reset-migrate'
  )
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
