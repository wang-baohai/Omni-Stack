-- 航空货运三服务（flight / pricing / booking）菜单、按钮权限与角色种子（幂等）。
-- 1. 新增吨控审批角色 CARGO_CONTROLLER 与代理人门户角色 CARGO_AGENT
INSERT IGNORE INTO sys_role (tenant_id, role_code, role_name, data_scope, sort, status, create_by)
SELECT t.id, r.role_code, r.role_name, r.data_scope, r.sort, 1, 'system'
FROM sys_tenant t
JOIN (
    SELECT 'CARGO_CONTROLLER' role_code, '货运吨控员' role_name, 'ALL' data_scope, 60 sort
    UNION ALL SELECT 'CARGO_AGENT', '货运代理人门户', 'SELF', 61
) r
WHERE t.tenant_code = 'default';

-- 2. 一级模块目录：flight / pricing / booking
INSERT INTO sys_permission (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT t.id, 0, m.code, m.name, 'DIRECTORY', '', 1, m.sort, 1, 'system'
FROM sys_tenant t
JOIN (
    SELECT 'flight' code, '运力与航班' name, 70 sort
    UNION ALL SELECT 'pricing', '产品与运价', 71
    UNION ALL SELECT 'booking', '舱位与订舱', 72
) m
WHERE t.tenant_code = 'default'
  AND NOT EXISTS (SELECT 1 FROM sys_permission e WHERE e.tenant_id = t.id AND e.permission_code = m.code);

UPDATE sys_permission p
JOIN sys_tenant t ON t.id = p.tenant_id AND t.tenant_code = 'default'
SET p.path = CONCAT('/', p.id, '/')
WHERE p.permission_code IN ('flight', 'pricing', 'booking');

-- 3. 二级业务菜单（共 16 个管理菜单）
INSERT INTO sys_permission (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT t.id, parent.id, m.code, m.name, 'MENU', '', 2, m.sort, 1, 'system'
FROM sys_tenant t
JOIN (
    SELECT 'flight' pcode, 'flight:overview' code, '运力概览' name, 1 sort
    UNION ALL SELECT 'flight', 'flight:schedule', '航班动态与排班', 2
    UNION ALL SELECT 'flight', 'flight:airport-route', '机场与航线配置', 3
    UNION ALL SELECT 'pricing', 'pricing:overview', '运价概览', 1
    UNION ALL SELECT 'pricing', 'pricing:tariff', '产品与阶梯运价', 2
    UNION ALL SELECT 'pricing', 'pricing:agreement-quota', '协议考核量', 3
    UNION ALL SELECT 'pricing', 'pricing:awb-stock', '112票证与成本', 4
    UNION ALL SELECT 'booking', 'booking:overview', '订舱概览', 1
    UNION ALL SELECT 'booking', 'booking:reservation', '订舱申请与管理', 2
    UNION ALL SELECT 'booking', 'booking:approve', '批舱作业台', 3
    UNION ALL SELECT 'booking', 'booking:allocate', '无转有分配', 4
    UNION ALL SELECT 'booking', 'booking:change', '订舱变更审批', 5
    UNION ALL SELECT 'booking', 'booking:space-preset', '舱位预设与重建', 6
    UNION ALL SELECT 'booking', 'booking:approve-rule', '规则与开关配置', 7
    UNION ALL SELECT 'booking', 'booking:cba', 'CBA装机计划', 8
    UNION ALL SELECT 'booking', 'booking:pull-goods', '拉货库存与补运', 9
    UNION ALL SELECT 'booking', 'booking:uld-transfer', '板箱调拨订舱', 10
) m
JOIN sys_permission parent ON parent.tenant_id = t.id AND parent.permission_code = m.pcode
WHERE t.tenant_code = 'default'
  AND NOT EXISTS (SELECT 1 FROM sys_permission e WHERE e.tenant_id = t.id AND e.permission_code = m.code);

UPDATE sys_permission p
JOIN sys_tenant t ON t.id = p.tenant_id AND t.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = p.parent_id AND parent.tenant_id = p.tenant_id
SET p.path = CONCAT(parent.path, p.id, '/')
WHERE p.depth = 2 AND (p.permission_code LIKE 'flight:%' OR p.permission_code LIKE 'pricing:%' OR p.permission_code LIKE 'booking:%');

-- 4. 三级 API / 按钮权限码
INSERT INTO sys_permission (tenant_id, parent_id, permission_code, permission_name, type, path, depth, sort, status, create_by)
SELECT t.id, parent.id, a.code, a.name, 'API', '', 3, a.sort, 1, 'system'
FROM sys_tenant t
JOIN (
    SELECT 'flight:overview' pcode, 'flight:overview:view' code, '查看运力概览' name, 1 sort
    UNION ALL SELECT 'flight:schedule', 'flight:schedule:list', '查询航班动态', 1
    UNION ALL SELECT 'flight:schedule', 'flight:schedule:create', '新建航班动态', 2
    UNION ALL SELECT 'flight:schedule', 'flight:schedule:update', '更新航班动态', 3
    UNION ALL SELECT 'flight:schedule', 'flight:schedule:generate', '生成仿真排班', 4
    UNION ALL SELECT 'flight:airport-route', 'flight:airport:list', '查询机场航线', 1
    UNION ALL SELECT 'flight:airport-route', 'flight:airport:write', '维护机场航线', 2
    UNION ALL SELECT 'pricing:overview', 'pricing:overview:view', '查看运价概览', 1
    UNION ALL SELECT 'pricing:tariff', 'pricing:tariff:list', '查询产品与运价', 1
    UNION ALL SELECT 'pricing:tariff', 'pricing:tariff:write', '维护产品与运价', 2
    UNION ALL SELECT 'pricing:agreement-quota', 'pricing:quota:list', '查询协议考核量', 1
    UNION ALL SELECT 'pricing:agreement-quota', 'pricing:quota:write', '维护协议考核量', 2
    UNION ALL SELECT 'pricing:awb-stock', 'pricing:awb:list', '查询票证与成本', 1
    UNION ALL SELECT 'pricing:awb-stock', 'pricing:awb:write', '维护票证与成本', 2
    UNION ALL SELECT 'booking:overview', 'booking:overview:view', '查看订舱概览', 1
    UNION ALL SELECT 'booking:reservation', 'booking:reservation:list', '查询订舱', 1
    UNION ALL SELECT 'booking:reservation', 'booking:reservation:create', '创建订舱', 2
    UNION ALL SELECT 'booking:reservation', 'booking:reservation:update', '修改订舱', 3
    UNION ALL SELECT 'booking:reservation', 'booking:reservation:delete', '删除订舱', 4
    UNION ALL SELECT 'booking:approve', 'booking:approve:list', '查询批舱视图', 1
    UNION ALL SELECT 'booking:approve', 'booking:approve:confirm', '批复确认SS', 2
    UNION ALL SELECT 'booking:approve', 'booking:approve:reject', '批复拒绝UU', 3
    UNION ALL SELECT 'booking:approve', 'booking:approve:edit-remarks', '批量修改备注', 4
    UNION ALL SELECT 'booking:approve', 'booking:approve:transfer', '航班转订', 5
    UNION ALL SELECT 'booking:allocate', 'booking:allocate:list', '查询无转有', 1
    UNION ALL SELECT 'booking:allocate', 'booking:allocate:execute', '执行无转有', 2
    UNION ALL SELECT 'booking:change', 'booking:change:list', '查询订舱变更', 1
    UNION ALL SELECT 'booking:change', 'booking:change:submit', '提交订舱变更', 2
    UNION ALL SELECT 'booking:change', 'booking:change:retry', '重试变更审批启动', 3
    UNION ALL SELECT 'booking:change', 'booking:change:approve', '查看变更审批详情', 4
    UNION ALL SELECT 'booking:space-preset', 'booking:space:list', '查询舱位与预设', 1
    UNION ALL SELECT 'booking:space-preset', 'booking:space:preset-save', '维护预设销售开关', 2
    UNION ALL SELECT 'booking:space-preset', 'booking:space:rebuild', '人工重建舱位', 3
    UNION ALL SELECT 'booking:approve-rule', 'booking:rule:list', '查询订舱规则与开关', 1
    UNION ALL SELECT 'booking:approve-rule', 'booking:rule:write', '维护订舱规则与开关', 2
    UNION ALL SELECT 'booking:cba', 'booking:cba:list', '查询CBA装机计划', 1
    UNION ALL SELECT 'booking:cba', 'booking:cba:publish', '发布CBA装机计划', 2
    UNION ALL SELECT 'booking:cba', 'booking:cba:send-fbl', '发送FBL报文', 3
    UNION ALL SELECT 'booking:pull-goods', 'booking:pull-goods:list', '查询拉货库存与补运', 1
    UNION ALL SELECT 'booking:pull-goods', 'booking:pull-goods:save', '维护拉货库存与补运', 2
    UNION ALL SELECT 'booking:pull-goods', 'booking:pull-goods:delete', '删除补运记录', 3
    UNION ALL SELECT 'booking:uld-transfer', 'booking:uld-transfer:list', '查询板箱调拨订舱', 1
    UNION ALL SELECT 'booking:uld-transfer', 'booking:uld-transfer:write', '操作板箱调拨订舱', 2
    UNION ALL SELECT 'booking:reservation', 'booking:portal:access', '代理人门户订舱访问', 10
    UNION ALL SELECT 'booking:reservation', 'booking:open:read', '开放平台订舱查询', 11
    UNION ALL SELECT 'booking:reservation', 'booking:open:write', '开放平台订舱写入', 12
) a
JOIN sys_permission parent ON parent.tenant_id = t.id AND parent.permission_code = a.pcode
WHERE t.tenant_code = 'default'
  AND NOT EXISTS (SELECT 1 FROM sys_permission e WHERE e.tenant_id = t.id AND e.permission_code = a.code);

UPDATE sys_permission p
JOIN sys_tenant t ON t.id = p.tenant_id AND t.tenant_code = 'default'
JOIN sys_permission parent ON parent.id = p.parent_id AND parent.tenant_id = p.tenant_id
SET p.path = CONCAT(parent.path, p.id, '/')
WHERE p.depth = 3 AND (p.permission_code LIKE 'flight:%' OR p.permission_code LIKE 'pricing:%' OR p.permission_code LIKE 'booking:%');

-- 5. 授予 SUPER_ADMIN 与 CARGO_CONTROLLER 全部管理端航空货运权限
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, perm.id
FROM sys_role role
JOIN sys_tenant t ON t.id = role.tenant_id AND t.tenant_code = 'default'
JOIN sys_permission perm ON perm.tenant_id = t.id AND perm.status = 1
WHERE role.role_code IN ('SUPER_ADMIN', 'CARGO_CONTROLLER')
  AND (
      perm.permission_code IN ('flight', 'pricing', 'booking')
      OR perm.permission_code LIKE 'flight:%'
      OR perm.permission_code LIKE 'pricing:%'
      OR (perm.permission_code LIKE 'booking:%' AND perm.permission_code NOT IN ('booking:portal:access'))
  );

-- 6. 授予 CARGO_AGENT 仅门户访问权限（严格隔离内部批舱/配置权限）
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, perm.id
FROM sys_role role
JOIN sys_tenant t ON t.id = role.tenant_id AND t.tenant_code = 'default'
JOIN sys_permission perm ON perm.tenant_id = t.id AND perm.status = 1
WHERE role.role_code = 'CARGO_AGENT'
  AND perm.permission_code = 'booking:portal:access';
