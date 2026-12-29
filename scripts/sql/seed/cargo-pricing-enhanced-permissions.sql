-- CARGO-PRICING-2026 运价功能完整增强菜单与 API 权限种子（forward-only，幂等）。
-- 1. 新增运价增强二级菜单（挂载于 pricing 目录下）
INSERT INTO sys_permission (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT t.id, parent.id, m.code, m.name, 'MENU', '', 2, m.sort, 1, 'system'
FROM sys_tenant t
JOIN (
    SELECT 'pricing' pcode, 'pricing:master-data' code, '运价基础配置' name, 5 sort
    UNION ALL SELECT 'pricing', 'pricing:agreement', '模板与协议运价', 6
    UNION ALL SELECT 'pricing', 'pricing:special-tariff', 'TACT特货与杂费', 7
    UNION ALL SELECT 'pricing', 'pricing:calc-monitor', '算价工作台与追踪', 8
) m
JOIN sys_permission parent ON parent.tenant_id = t.id AND parent.permission_code = m.pcode
WHERE t.tenant_code = 'default'
  AND NOT EXISTS (SELECT 1 FROM sys_permission e WHERE e.tenant_id = t.id AND e.permission_code = m.code);

UPDATE sys_permission p
JOIN sys_tenant t ON t.id = p.tenant_id AND t.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = p.parent_id AND parent.tenant_id = p.tenant_id
SET p.path = CONCAT(parent.path, p.id, '/')
WHERE p.depth = 2
  AND p.permission_code IN ('pricing:master-data', 'pricing:agreement', 'pricing:special-tariff', 'pricing:calc-monitor');

-- 2. 新增运价增强三级 API / 按钮权限码
INSERT INTO sys_permission (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT t.id, parent.id, a.code, a.name, 'API', '', 3, a.sort, 1, 'system'
FROM sys_tenant t
JOIN (
    SELECT 'pricing:master-data' pcode, 'pricing:master:list' code, '查询运价主数据' name, 1 sort
    UNION ALL SELECT 'pricing:master-data', 'pricing:master:write', '维护运价主数据', 2
    UNION ALL SELECT 'pricing:agreement', 'pricing:agreement:list', '查询模板与协议运价', 1
    UNION ALL SELECT 'pricing:agreement', 'pricing:agreement:write', '维护模板与协议运价', 2
    UNION ALL SELECT 'pricing:agreement', 'pricing:agreement:approve', '提审与审批删除协议', 3
    UNION ALL SELECT 'pricing:agreement', 'pricing:import:execute', 'Excel预检与批量导入', 4
    UNION ALL SELECT 'pricing:special-tariff', 'pricing:tact:list', '查询TACT与特货倍率', 1
    UNION ALL SELECT 'pricing:special-tariff', 'pricing:tact:write', '维护TACT与特货倍率', 2
    UNION ALL SELECT 'pricing:special-tariff', 'pricing:extra:list', '查询杂费与服务费', 3
    UNION ALL SELECT 'pricing:special-tariff', 'pricing:extra:write', '维护杂费与服务费', 4
    UNION ALL SELECT 'pricing:special-tariff', 'pricing:adjust:list', '查询账前账后运单调整', 5
    UNION ALL SELECT 'pricing:special-tariff', 'pricing:adjust:write', '维护账前账后运单调整', 6
    UNION ALL SELECT 'pricing:special-tariff', 'pricing:guide:list', '查询销售指导价', 7
    UNION ALL SELECT 'pricing:special-tariff', 'pricing:guide:write', '维护与生成指导价', 8
    UNION ALL SELECT 'pricing:special-tariff', 'pricing:rule:list', '查询算价规则配置', 9
    UNION ALL SELECT 'pricing:special-tariff', 'pricing:rule:write', '维护算价规则配置', 10
    UNION ALL SELECT 'pricing:calc-monitor', 'pricing:calc:execute', '执行增强试算与批量重算', 1
    UNION ALL SELECT 'pricing:calc-monitor', 'pricing:calc:switch', '切换国内票面价开关', 2
    UNION ALL SELECT 'pricing:calc-monitor', 'pricing:calc:abnormal', '处理算价异常队列', 3
    UNION ALL SELECT 'pricing:agreement-quota', 'pricing:quota:relief', '维护考核量延期减免错账', 3
    UNION ALL SELECT 'pricing:agreement-quota', 'pricing:quota:penalty', '维护空舱违约金与EQ导出', 4
) a
JOIN sys_permission parent ON parent.tenant_id = t.id AND parent.permission_code = a.pcode
WHERE t.tenant_code = 'default'
  AND NOT EXISTS (SELECT 1 FROM sys_permission e WHERE e.tenant_id = t.id AND e.permission_code = a.code);

UPDATE sys_permission p
JOIN sys_tenant t ON t.id = p.tenant_id AND t.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = p.parent_id AND parent.tenant_id = p.tenant_id
SET p.path = CONCAT(parent.path, p.id, '/')
WHERE p.depth = 3
  AND p.permission_code IN (
    'pricing:master:list', 'pricing:master:write',
    'pricing:agreement:list', 'pricing:agreement:write', 'pricing:agreement:approve', 'pricing:import:execute',
    'pricing:tact:list', 'pricing:tact:write', 'pricing:extra:list', 'pricing:extra:write',
    'pricing:adjust:list', 'pricing:adjust:write', 'pricing:guide:list', 'pricing:guide:write',
    'pricing:rule:list', 'pricing:rule:write',
    'pricing:calc:execute', 'pricing:calc:switch', 'pricing:calc:abnormal',
    'pricing:quota:relief', 'pricing:quota:penalty'
  );

-- 3. 授予 SUPER_ADMIN 与 CARGO_CONTROLLER 全部新增运价增强权限（CARGO_AGENT 严格零授权）
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, perm.id
FROM sys_role role
JOIN sys_tenant t ON t.id = role.tenant_id AND t.tenant_code = 'default'
JOIN sys_permission perm ON perm.tenant_id = t.id AND perm.status = 1
WHERE role.role_code IN ('SUPER_ADMIN', 'CARGO_CONTROLLER')
  AND perm.permission_code IN (
    'pricing:master-data', 'pricing:agreement', 'pricing:special-tariff', 'pricing:calc-monitor',
    'pricing:master:list', 'pricing:master:write',
    'pricing:agreement:list', 'pricing:agreement:write', 'pricing:agreement:approve', 'pricing:import:execute',
    'pricing:tact:list', 'pricing:tact:write', 'pricing:extra:list', 'pricing:extra:write',
    'pricing:adjust:list', 'pricing:adjust:write', 'pricing:guide:list', 'pricing:guide:write',
    'pricing:rule:list', 'pricing:rule:write',
    'pricing:calc:execute', 'pricing:calc:switch', 'pricing:calc:abnormal',
    'pricing:quota:relief', 'pricing:quota:penalty'
  );
