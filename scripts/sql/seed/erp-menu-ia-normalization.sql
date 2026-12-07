-- WP-UI-03-S01：ERP 七大模块前端菜单与信息架构规范化（自然键幂等，不删改存量 API 权限）
-- 新增 3 个财务二级分组 DIRECTORY 与 30 个业务独立 MENU 叶子，按最小权限矩阵授予既有角色。

-- 1. 财务二级分组 DIRECTORY（depth = 2，挂在 finance 目录下）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, dirs.permission_code, dirs.permission_name, 'DIRECTORY', '', 2, dirs.sort, 1, 'system'
FROM sys_tenant tenant
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = 'finance'
JOIN (
    SELECT 'finance:gl' AS permission_code, '总账与核算' AS permission_name, 10 AS sort
    UNION ALL SELECT 'finance:ap-ar', '往来与结算', 20
    UNION ALL SELECT 'finance:treasury-tax', '资金与税务', 30
) dirs
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = dirs.permission_code
  );

UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code IN ('finance:gl', 'finance:ap-ar', 'finance:treasury-tax');

-- 2. 主数据 / 库存 / 销售 / 制造 / 项目 / 人力 二级 MENU 叶子（depth = 2）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, menus.permission_code, menus.permission_name, 'MENU', '', 2, menus.sort, 1, 'system'
FROM sys_tenant tenant
JOIN (
    -- 主数据 (master)
    SELECT 'master' AS parent_code, 'master:sku' AS permission_code, '物料与SKU' AS permission_name, 20 AS sort
    UNION ALL SELECT 'master', 'master:partner', '客商主数据', 30
    UNION ALL SELECT 'master', 'master:source-mapping', '来源映射与复核', 40
    -- 库存管理 (inventory)
    UNION ALL SELECT 'inventory', 'inventory:balance', '库存余额', 10
    UNION ALL SELECT 'inventory', 'inventory:stocktake', '库存盘点', 20
    UNION ALL SELECT 'inventory', 'inventory:receipt-status', '入库过账状态', 30
    -- 销售管理 (sales)
    UNION ALL SELECT 'sales', 'sales:quote', '销售报价单', 10
    UNION ALL SELECT 'sales', 'sales:order', '销售订单与履约', 20
    -- 制造执行 (manufacturing)
    UNION ALL SELECT 'manufacturing', 'manufacturing:plan', '生产计划', 10
    UNION ALL SELECT 'manufacturing', 'manufacturing:work-order', '生产工单', 20
    UNION ALL SELECT 'manufacturing', 'manufacturing:cost', '工单成本与追溯', 30
    UNION ALL SELECT 'manufacturing', 'manufacturing:rate', '工作中心费率', 40
    -- 项目管理 (project)
    UNION ALL SELECT 'project', 'project:list', '项目台账与任务', 10
    UNION ALL SELECT 'project', 'project:timesheet', '项目工时', 20
    UNION ALL SELECT 'project', 'project:profit', '项目利润', 30
    -- 人力资源 (hr)
    UNION ALL SELECT 'hr', 'hr:employee', '员工档案', 10
    UNION ALL SELECT 'hr', 'hr:attendance', '考勤管理', 20
    UNION ALL SELECT 'hr', 'hr:leave', '休假与额度', 30
    UNION ALL SELECT 'hr', 'hr:payroll', '薪酬与计薪输入', 40
) menus
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = menus.parent_code
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = menus.permission_code
  );

-- 3. 财务三级 MENU 叶子（depth = 3，挂在对应二级财务分组下）
INSERT INTO sys_permission
    (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT tenant.id, parent.id, menus.permission_code, menus.permission_name, 'MENU', '', 3, menus.sort, 1, 'system'
FROM sys_tenant tenant
JOIN (
    -- 总账与核算 (finance:gl)
    SELECT 'finance:gl' AS parent_code, 'finance:voucher' AS permission_code, '凭证管理' AS permission_name, 10 AS sort
    UNION ALL SELECT 'finance:gl', 'finance:exception', '过账异常', 20
    UNION ALL SELECT 'finance:gl', 'finance:closing', '期末关账与报表', 30
    UNION ALL SELECT 'finance:gl', 'finance:stocktake', '盘点差异核算', 40
    -- 往来与结算 (finance:ap-ar)
    UNION ALL SELECT 'finance:ap-ar', 'finance:invoice-match', '应付发票匹配', 10
    UNION ALL SELECT 'finance:ap-ar', 'finance:supplier-payment', '供应商付款', 20
    UNION ALL SELECT 'finance:ap-ar', 'finance:ar', '应收往来', 30
    UNION ALL SELECT 'finance:ap-ar', 'finance:payroll-payment', '薪酬付款', 40
    UNION ALL SELECT 'finance:ap-ar', 'finance:project-finance', '项目费控与付款', 50
    -- 资金与税务 (finance:treasury-tax)
    UNION ALL SELECT 'finance:treasury-tax', 'finance:bank-statement', '银行对账单', 10
    UNION ALL SELECT 'finance:treasury-tax', 'finance:tax-receipt', '税务回执与对账', 20
) menus
JOIN sys_permission parent ON parent.tenant_id = tenant.id AND parent.permission_code = menus.parent_code
WHERE tenant.tenant_code = 'default'
  AND NOT EXISTS (
      SELECT 1 FROM sys_permission existing
      WHERE existing.tenant_id = tenant.id AND existing.permission_code = menus.permission_code
  );

-- 4. 统一刷新全部新增 MENU 节点的物化路径 path
UPDATE sys_permission permission
JOIN sys_tenant tenant ON tenant.id = permission.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = permission.parent_id AND parent.tenant_id = permission.tenant_id
SET permission.path = CONCAT(parent.path, permission.id, '/')
WHERE permission.permission_code IN (
    'master:sku', 'master:partner', 'master:source-mapping',
    'inventory:balance', 'inventory:stocktake', 'inventory:receipt-status',
    'sales:quote', 'sales:order',
    'finance:voucher', 'finance:exception', 'finance:closing', 'finance:stocktake',
    'finance:invoice-match', 'finance:supplier-payment', 'finance:ar', 'finance:payroll-payment', 'finance:project-finance',
    'finance:bank-statement', 'finance:tax-receipt',
    'manufacturing:plan', 'manufacturing:work-order', 'manufacturing:cost', 'manufacturing:rate',
    'project:list', 'project:timesheet', 'project:profit',
    'hr:employee', 'hr:attendance', 'hr:leave', 'hr:payroll'
);

-- 5. 按最小权限矩阵授予既有角色（自然键幂等）
-- 5.1 SUPER_ADMIN 拥有全部 33 个新增目录与菜单
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1
  AND role.role_code = 'SUPER_ADMIN'
  AND permission.permission_code IN (
      'master:sku', 'master:partner', 'master:source-mapping',
      'inventory:balance', 'inventory:stocktake', 'inventory:receipt-status',
      'sales:quote', 'sales:order',
      'finance:gl', 'finance:ap-ar', 'finance:treasury-tax',
      'finance:voucher', 'finance:exception', 'finance:closing', 'finance:stocktake',
      'finance:invoice-match', 'finance:supplier-payment', 'finance:ar', 'finance:payroll-payment', 'finance:project-finance',
      'finance:bank-statement', 'finance:tax-receipt',
      'manufacturing:plan', 'manufacturing:work-order', 'manufacturing:cost', 'manufacturing:rate',
      'project:list', 'project:timesheet', 'project:profit',
      'hr:employee', 'hr:attendance', 'hr:leave', 'hr:payroll'
  );

-- 5.2 HR 角色分级授权（EMPLOYEE 仅考勤/休假；DEPT_LEADER 增员工档案；HR_ADMIN 全 HR 菜单）
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1 AND (
    (role.role_code = 'HR_ADMIN' AND permission.permission_code IN ('hr:employee', 'hr:attendance', 'hr:leave', 'hr:payroll'))
    OR (role.role_code = 'DEPT_LEADER' AND permission.permission_code IN ('hr:employee', 'hr:attendance', 'hr:leave'))
    OR (role.role_code = 'EMPLOYEE' AND permission.permission_code IN ('hr:attendance', 'hr:leave'))
);

-- 5.3 财务专岗按既有业务职责精确授予对应二级分组与叶子菜单（不扩大权限）
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_tenant tenant ON tenant.id = role.tenant_id AND tenant.tenant_code = 'default'
JOIN sys_permission permission ON permission.tenant_id = role.tenant_id AND permission.status = 1
WHERE role.status = 1 AND (
    (role.role_code IN ('ERP_PAYMENT_APPLICANT', 'ERP_PAYMENT_CASHIER')
        AND permission.permission_code IN ('finance:ap-ar', 'finance:supplier-payment'))
    OR (role.role_code IN ('ERP_PAYROLL_PAYMENT_APPLICANT', 'ERP_PAYROLL_PAYMENT_CASHIER')
        AND permission.permission_code IN ('finance:ap-ar', 'finance:payroll-payment'))
    OR (role.role_code IN ('ERP_PROJECT_PAYMENT_APPLICANT', 'ERP_PROJECT_PAYMENT_CASHIER')
        AND permission.permission_code IN ('finance:ap-ar', 'finance:project-finance'))
    OR (role.role_code = 'ERP_STOCKTAKE_APPLICANT'
        AND permission.permission_code IN ('finance:gl', 'finance:stocktake'))
);
