-- 航空货运订舱核心数据字典种子（幂等）。
INSERT IGNORE INTO sys_dict_type (tenant_id, type_code, type_name, remark, sort, status, create_by) VALUES
    (1, 'SPC_BOOKING_ATTACHMENTS_TYPE',    '订舱附件类型',         '卡车航段RFS等附件子类型定义',           60, 1, 'system'),
    (1, 'SPC_BLN_ULD_EXEMPT_SALES_POLICY', '结算板箱免填销售政策', '上海始发国际航班免填结算板箱豁免政策', 61, 1, 'system'),
    (1, 'SPC_ALLOT_ULD_SALES_POLICY',      '板箱调拨销售政策',     '板箱调拨订舱允许的销售政策范围',       62, 1, 'system'),
    (1, 'SPC_ALLOT_ULD_PARTICIPANT',       '板箱调拨订舱代理',     '板箱调拨订舱允许的参与者代码',         63, 1, 'system'),
    (1, 'SPC_EXTERNAL_CARRIER',            '外部可展示承运人',     '航班查询额外展示的外部承运人清单',     64, 1, 'system');

INSERT IGNORE INTO sys_dict_data (tenant_id, type_code, dict_value, dict_label, tag_type, sort, status, create_by) VALUES
    (1, 'SPC_BOOKING_ATTACHMENTS_TYPE',    'RFS',       '卡车运输确认书',   'warning', 1, 1, 'system'),
    (1, 'SPC_BLN_ULD_EXEMPT_SALES_POLICY', 'PM',        '销售通告(PM)',     'info',    1, 1, 'system'),
    (1, 'SPC_BLN_ULD_EXEMPT_SALES_POLICY', 'BSA_OPEN',  '包量开口协议',     'info',    2, 1, 'system'),
    (1, 'SPC_BLN_ULD_EXEMPT_SALES_POLICY', 'BSA_CLOSE', '包量闭口协议',     'info',    3, 1, 'system'),
    (1, 'SPC_ALLOT_ULD_SALES_POLICY',      'ULD_XFER',  '空板箱调拨政策',   'primary', 1, 1, 'system'),
    (1, 'SPC_ALLOT_ULD_PARTICIPANT',       'MU_ULD',    '东航板箱调拨中心', 'primary', 1, 1, 'system'),
    (1, 'SPC_EXTERNAL_CARRIER',            'JL',        '日本航空(JL)',     'info',    1, 1, 'system'),
    (1, 'SPC_EXTERNAL_CARRIER',            'AF',        '法国航空(AF)',     'info',    2, 1, 'system'),
    (1, 'workflow_category',               'BOOKING_CHANGE',      '订舱变更审批',   'warning', 20, 1, 'system'),
    (1, 'workflow_category',               'SPACE_PRESET_SWITCH', '舱位预设开关审批', 'primary', 21, 1, 'system');
