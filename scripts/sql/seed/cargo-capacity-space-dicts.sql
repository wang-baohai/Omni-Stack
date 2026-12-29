-- 航空货运运力与舱控全量升级增量数据字典种子（forward-only，幂等）。
INSERT IGNORE INTO sys_dict_type (tenant_id, type_code, type_name, remark, sort, status, create_by) VALUES
    (1, 'CPC_FLT_BODY_TYPE',    '机身宽窄体类型',     '宽体/窄体货机与客机腹舱分类',             65, 1, 'system'),
    (1, 'CPC_FLT_CABIN_TYPE',   '航空器客货机类型',   '全货机/客机腹舱/客改货机分类',             66, 1, 'system'),
    (1, 'CPC_SCR_PHASE',        'SCR-SSIM时刻阶段',   'SAL/SRD/HDB/SHL/KPL 国际协调时刻阶段',     67, 1, 'system'),
    (1, 'SPC_EXCEED_STATUS',    '超限货物处置状态',   '超限大件货物审核与处置状态',               68, 1, 'system'),
    (1, 'SPC_TRUCK_STATUS',     '包车调度单状态',     '卡车包车调度执行状态',                     69, 1, 'system');

INSERT IGNORE INTO sys_dict_data (tenant_id, type_code, dict_value, dict_label, tag_type, sort, status, create_by) VALUES
    (1, 'SPC_BOOKING_ATTACHMENTS_TYPE', 'EXCEED_GOODS', '超限货物尺寸/装机图纸', 'danger',  2, 1, 'system'),
    (1, 'CPC_FLT_BODY_TYPE',  'WIDE',       '宽体机(W)',       'primary', 1, 1, 'system'),
    (1, 'CPC_FLT_BODY_TYPE',  'NARROW',     '窄体机(N)',       'info',    2, 1, 'system'),
    (1, 'CPC_FLT_CABIN_TYPE', 'F',          '全货机(F)',       'warning', 1, 1, 'system'),
    (1, 'CPC_FLT_CABIN_TYPE', 'P',          '客机腹舱(P)',     'success', 2, 1, 'system'),
    (1, 'CPC_FLT_CABIN_TYPE', 'C',          '客货混装(C)',     'info',    3, 1, 'system'),
    (1, 'CPC_SCR_PHASE',      'SAL',        '初始分配(SAL)',   'info',    1, 1, 'system'),
    (1, 'CPC_SCR_PHASE',      'SRD',        '历史返还(SRD)',   'warning', 2, 1, 'system'),
    (1, 'CPC_SCR_PHASE',      'HDB',        '80%达标(HDB)',    'primary', 3, 1, 'system'),
    (1, 'CPC_SCR_PHASE',      'SHL',        '历史确认(SHL)',   'success', 4, 1, 'system'),
    (1, 'CPC_SCR_PHASE',      'KPL',        '保留清单(KPL)',   'success', 5, 1, 'system'),
    (1, 'SPC_EXCEED_STATUS',  'UNDO',       '待确认/处理',     'warning', 1, 1, 'system'),
    (1, 'SPC_EXCEED_STATUS',  'DONE',       '已确认装机',      'success', 2, 1, 'system'),
    (1, 'SPC_TRUCK_STATUS',   'SCHEDULED',  '已排班',          'info',    1, 1, 'system'),
    (1, 'SPC_TRUCK_STATUS',   'DISPATCHED', '已派车',          'warning', 2, 1, 'system'),
    (1, 'SPC_TRUCK_STATUS',   'COMPLETED',  '已完成',          'success', 3, 1, 'system'),
    (1, 'SPC_TRUCK_STATUS',   'CANCELLED',  '已取消',          'danger',  4, 1, 'system');
