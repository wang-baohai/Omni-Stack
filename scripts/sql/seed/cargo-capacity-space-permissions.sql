-- CARGO-CAPACITY-SPACE-2026 航空货运运力与舱控全量升级菜单与细粒度 API 权限种子（forward-only，幂等）。
-- 1. 新增运力与舱控二级菜单（挂载于 flight 与 booking 目录下）
INSERT INTO sys_permission (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT t.id, parent.id, m.code, m.name, 'MENU', '', 2, m.sort, 1, 'system'
FROM sys_tenant t
JOIN (
    SELECT 'flight' pcode, 'flight:actype' code, '机型与货舱门配置' name, 4 sort
    UNION ALL SELECT 'flight', 'flight:season-scr', '航季与SCR-SSIM' name, 5 sort
    UNION ALL SELECT 'flight', 'flight:pool-plan', '闭环航线与运力池' name, 6 sort
    UNION ALL SELECT 'flight', 'flight:capacity-plan', '周月编排甘特工作台' name, 7 sort
    UNION ALL SELECT 'flight', 'flight:execution-rate', '80%时刻执行率' name, 8 sort
    UNION ALL SELECT 'booking', 'booking:availability', '航班航线可用性' name, 11 sort
    UNION ALL SELECT 'booking', 'booking:exceed-goods', '超限大件货物' name, 12 sort
    UNION ALL SELECT 'booking', 'booking:truck', '包车调度管理' name, 13 sort
    UNION ALL SELECT 'booking', 'booking:marketing-auth', '营销域与主数据配置' name, 14 sort
) m
JOIN sys_permission parent ON parent.tenant_id = t.id AND parent.permission_code = m.pcode
WHERE t.tenant_code = 'default'
  AND NOT EXISTS (SELECT 1 FROM sys_permission e WHERE e.tenant_id = t.id AND e.permission_code = m.code);

UPDATE sys_permission p
JOIN sys_tenant t ON t.id = p.tenant_id AND t.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = p.parent_id AND parent.tenant_id = p.tenant_id
SET p.path = CONCAT(parent.path, p.id, '/')
WHERE p.depth = 2
  AND p.permission_code IN (
    'flight:actype', 'flight:season-scr', 'flight:pool-plan', 'flight:capacity-plan', 'flight:execution-rate',
    'booking:availability', 'booking:exceed-goods', 'booking:truck', 'booking:marketing-auth'
  );

-- 2. 新增运力与舱控三级 API / 按钮权限码（共 14 项）
INSERT INTO sys_permission (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT t.id, parent.id, a.code, a.name, 'API', '', 3, a.sort, 1, 'system'
FROM sys_tenant t
JOIN (
    SELECT 'flight:pool-plan' pcode, 'flight:pool:list' code, '查询闭环航线与运力池' name, 1 sort
    UNION ALL SELECT 'flight:pool-plan', 'flight:pool:create', '新建闭环航线与运力池', 2
    UNION ALL SELECT 'flight:pool-plan', 'flight:pool:update', '编辑与切分运力池', 3
    UNION ALL SELECT 'flight:pool-plan', 'flight:pool:delete', '删除闭环航线与运力池', 4
    UNION ALL SELECT 'flight:capacity-plan', 'flight:capacity:list', '查询编排计划与甘特视图', 1
    UNION ALL SELECT 'flight:capacity-plan', 'flight:capacity:plan', '执行五模式自动编排与人工调整', 2
    UNION ALL SELECT 'flight:capacity-plan', 'flight:capacity:publish', '发布编排至航班动态', 3
    UNION ALL SELECT 'flight:capacity-plan', 'flight:capacity:export', '导出三文件编排压缩包', 4
    UNION ALL SELECT 'booking:marketing-auth', 'booking:marketing:list', '查询营销域权限与舱控主数据', 1
    UNION ALL SELECT 'booking:marketing-auth', 'booking:marketing:write', '维护营销域权限与舱控主数据', 2
    UNION ALL SELECT 'booking:exceed-goods', 'booking:exceed:list', '查询超限货物与舱门校核', 1
    UNION ALL SELECT 'booking:exceed-goods', 'booking:exceed:write', '维护与删除超限货物', 2
    UNION ALL SELECT 'booking:truck', 'booking:truck:list', '查询包车调度单', 1
    UNION ALL SELECT 'booking:truck', 'booking:truck:write', '维护与删除包车调度单', 2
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
    'flight:pool:list', 'flight:pool:create', 'flight:pool:update', 'flight:pool:delete',
    'flight:capacity:list', 'flight:capacity:plan', 'flight:capacity:publish', 'flight:capacity:export',
    'booking:marketing:list', 'booking:marketing:write',
    'booking:exceed:list', 'booking:exceed:write',
    'booking:truck:list', 'booking:truck:write'
  );

-- 3. 授予 SUPER_ADMIN 与 CARGO_CONTROLLER 全部新增运力与舱控权限（CARGO_AGENT 严格零授权）
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, perm.id
FROM sys_role role
JOIN sys_tenant t ON t.id = role.tenant_id AND t.tenant_code = 'default'
JOIN sys_permission perm ON perm.tenant_id = t.id AND perm.status = 1
WHERE role.role_code IN ('SUPER_ADMIN', 'CARGO_CONTROLLER')
  AND perm.permission_code IN (
    'flight:actype', 'flight:season-scr', 'flight:pool-plan', 'flight:capacity-plan', 'flight:execution-rate',
    'booking:availability', 'booking:exceed-goods', 'booking:truck', 'booking:marketing-auth',
    'flight:pool:list', 'flight:pool:create', 'flight:pool:update', 'flight:pool:delete',
    'flight:capacity:list', 'flight:capacity:plan', 'flight:capacity:publish', 'flight:capacity:export',
    'booking:marketing:list', 'booking:marketing:write',
    'booking:exceed:list', 'booking:exceed:write',
    'booking:truck:list', 'booking:truck:write'
  );
