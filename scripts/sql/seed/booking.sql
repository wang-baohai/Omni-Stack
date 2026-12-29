-- omni_booking 业务运行开关、自动批复规则、禁运与包舱仿真种子（幂等）。
INSERT IGNORE INTO bkg_config_flag (tenant_id, flag_key, flag_name, enabled, description, create_by) VALUES
    (1, 'SPC_BOOKING_FLIGHT_DEP_SS',                   '跳过航班已起飞时间窗口校验', 0, '开启后批复/转订/变更/补运/无转有24h/改备注48h与2d窗口均按未起飞放行', 'system'),
    (1, 'SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION','销售政策跳过运价外部交集',   0, '开启后仅查本地舱位开关，不与omni-pricing求交集',                       'system'),
    (1, 'SPC_AGENT_TICKET_SKIP_VALIDATION',            '跳过112代理人票证校验',      0, '开启后新建/修改/无转有跳过112票证归属检查',                            'system'),
    (1, 'SPC_AGENT_TICKET_USE_INTERNAL',               '112票证优先走内部结算通道',  0, '开启后112票证校验优先使用内部结算号段通道',                            'system'),
    (1, 'SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW',         '跳过订舱变更审批流触发',     0, '开启后变更单停留在APPLYING不触发审批流',                               'system'),
    (1, 'SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL',        '订舱变更跳过工作流直接生效', 0, '开启后变更单在提交事务内直接生效并置AGREED',                           'system');

INSERT IGNORE INTO bkg_approve_rule (tenant_id, rule_type, priority, dep_airport_code, arr_airport_code, flight_category, sales_policy_code, sph_rule, sph, day_limit, period_limit, day_limit_weight_rate, period_limit_weight_rate, effective_date, expire_date, di, remarks, status, create_by) VALUES
    (1, 'AGREEMENT', 1, 'PVG', 'LAX', 'C', 'CONTRACT', 'NOT', 'DGR,AVI', 'Y', 'Y', 10, 15, '2026-01-01', '2030-12-31', 'I', '浦东至洛杉矶货机协议包量自动批复', 'ENABLED', 'system'),
    (1, 'AIRPORT',   2, 'PEK', 'PVG', 'P', 'STD_112',  'NOT', 'DGR',     'N', 'N', 0,  0,  '2026-01-01', '2030-12-31', 'D', '北京至浦东国内普货自动批舱',       'ENABLED', 'system');

INSERT IGNORE INTO bkg_auto_confirm_rule (tenant_id, dep_airport_code, arr_airport_code, apply_flight_no, exclude_flight_no, apply_spl_code, sales_policy_code, participant_agent_code, product_code, priority, effective_date, expire_date, remark, status, create_by) VALUES
    (1, 'PEK', 'PVG', 'MU5101', NULL, NULL, 'STD_112', NULL, 'GEN', 1, '2026-01-01', '2030-12-31', '航站规则自动确认', 'ENABLED', 'system');

INSERT IGNORE INTO bkg_embargo_rule (tenant_id, rule_name, airport_codes, carrier_code, sphcd, effective_date, expire_date, reason, status, create_by) VALUES
    (1, '全航线禁运爆炸品示例', NULL, NULL, 'REX', '2026-01-01', '2030-12-31', '含爆炸品特货代码REX禁止订舱', 'ENABLED', 'system');

INSERT IGNORE INTO bkg_charter_cabin (tenant_id, carrier_code, flight_no, dep_airport_code, arr_airport_code, charter_company, effective_date, expire_date, status, create_by) VALUES
    (1, 'CK', '221', 'PVG', 'FRA', 'CEAIR_CHARTER_CO', '2026-01-01', '2030-12-31', 'ENABLED', 'system');
