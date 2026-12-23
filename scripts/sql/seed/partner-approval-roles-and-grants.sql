-- BP-MDM-2026 返修：新增客商/信控专职审批角色、收款取消权限，并补齐 0051 菜单及 CRM/SRM 360 所需的底层 API 权限（自然键幂等）

-- 1. 新增 AR 收款取消 API 权限
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, 'finance:receipt:cancel', '收款取消', 'API', '', 3, 87, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent
  ON parent.tenant_id = tenant.id AND parent.permission_code = 'finance:overview'
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = 'finance:receipt:cancel'
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code = 'finance:receipt:cancel';

-- 2. 新增 3 个专职审批角色（解耦 PROCUREMENT_MANAGER，按需显式分配给具备法人/组织授权的审批人）
INSERT IGNORE INTO sys_role (tenant_id, role_code, role_name, data_scope, status, create_by)
SELECT tenant.id, r.role_code, r.role_name, 'DEPT', 1, 'system'
FROM sys_tenant tenant
CROSS JOIN (
    SELECT 'PARTNER_QUALIFICATION_APPROVER' AS role_code, '客商资质审批人' AS role_name
    UNION ALL SELECT 'PARTNER_FINANCE_APPROVER', '客商财务审批人'
    UNION ALL SELECT 'CREDIT_LIMIT_APPROVER', '信控额度审批人'
) r
WHERE tenant.tenant_code = 'default'
  AND EXISTS (
      SELECT 1 FROM sys_permission p
      WHERE p.tenant_id = tenant.id AND p.permission_code = 'workflow:approval:complete'
  );

-- 3. 授予专职审批角色与既有角色的最小必要权限
INSERT INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1
  AND (
      (role.role_code = 'SUPER_ADMIN'
       AND permission.permission_code IN ('finance:receipt:cancel'))
      OR
      (role.role_code = 'PARTNER_QUALIFICATION_APPROVER'
       AND permission.permission_code IN (
           'workflow', 'workflow:instance', 'workflow:task:todo', 'workflow:approval:complete',
           'master', 'master:overview', 'master:partner', 'master:partner:list',
           'master:partner-review', 'master:partner:legal-entity:list',
           'master:partner:profile:list', 'master:partner:group:list', 'master:policy:list'
       ))
      OR
      (role.role_code = 'PARTNER_FINANCE_APPROVER'
       AND permission.permission_code IN (
           'workflow', 'workflow:instance', 'workflow:task:todo', 'workflow:approval:complete',
           'master', 'master:overview', 'master:partner', 'master:partner:list',
           'master:partner-review', 'master:partner:finance-approve',
           'master:partner:legal-entity:list', 'master:partner:profile:list',
           'master:partner:group:list', 'master:policy:list',
           'finance', 'finance:overview', 'finance:ap-ar', 'finance:partner-finance',
           'finance:payment-term:list', 'finance:partner-fx:list'
       ))
      OR
      (role.role_code = 'CREDIT_LIMIT_APPROVER'
       AND permission.permission_code IN (
           'workflow', 'workflow:instance', 'workflow:task:todo', 'workflow:approval:complete',
           'finance', 'finance:overview', 'finance:ap-ar', 'finance:credit-pool',
           'finance:credit:list', 'finance:payment-term:list',
           'master', 'master:overview', 'master:partner', 'master:partner:list',
           'master:partner:legal-entity:list', 'master:partner:group:list'
       ))
      OR
      (role.role_code = 'CRM_ADMIN'
       AND permission.permission_code IN (
           'master', 'master:overview', 'master:partner', 'master:partner:list',
           'master:partner:legal-entity:list', 'master:partner:profile:list',
           'master:partner:group:list', 'master:policy:list',
           'master:partner:preflight', 'master:partner:change:submit',
           'master:legal-entity:summary', 'finance:credit:list'
       ))
      OR
      (role.role_code = 'SALES_MANAGER'
       AND permission.permission_code IN (
           'master', 'master:overview', 'master:partner', 'master:partner:list',
           'master:partner:legal-entity:list', 'master:partner:profile:list',
           'master:partner:group:list', 'master:policy:list',
           'master:partner:preflight', 'master:legal-entity:summary',
           'finance:credit:list'
       ))
      OR
      (role.role_code IN ('SALES_REP', 'CRM_VIEWER', 'SRM_ADMIN', 'SRM_MANAGER', 'SRM_COMPLIANCE', 'SRM_DIRECTOR', 'PROCUREMENT_MANAGER', 'PROCUREMENT_STAFF')
       AND permission.permission_code IN (
           'master', 'master:overview', 'master:partner', 'master:partner:list',
           'master:partner:legal-entity:list', 'master:partner:profile:list',
           'master:partner:group:list', 'master:partner:preflight'
       ))
      OR
      (role.role_code = 'ERP_PAYMENT_APPROVER'
       AND permission.permission_code IN (
           'finance:payment-term:list', 'finance:partner-fx:list',
           'finance:receipt:cancel', 'finance:ar', 'finance:ar:list',
           'master', 'master:overview', 'master:partner', 'master:partner:list',
           'master:partner:legal-entity:list', 'master:partner:profile:list',
           'master:partner:group:list', 'master:legal-entity:summary'
       ))
  )
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission existing
      WHERE existing.role_id = role.id AND existing.permission_id = permission.id
  );
