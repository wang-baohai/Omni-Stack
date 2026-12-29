-- omni_flight 机场、共享航站、RFS卡班航线、中转衔接与机型业载模板仿真种子（幂等）。
INSERT IGNORE INTO flt_airport (tenant_id, airport_code, airport_name, city_code, country_code, di, meas_unit, origin_sale_hours, transfer_sale_hours, inter_sale_hours, status, create_by) VALUES
    (1, 'PVG', '上海浦东国际机场', 'SHA', 'CN', 'D', 'CM', 120, 168, 336, 'NORMAL', 'system'),
    (1, 'SHA', '上海虹桥国际机场', 'SHA', 'CN', 'D', 'CM', 120, 168, 336, 'NORMAL', 'system'),
    (1, 'PEK', '北京首都国际机场', 'BJS', 'CN', 'D', 'CM', 120, 168, 336, 'NORMAL', 'system'),
    (1, 'CAN', '广州白云国际机场', 'CAN', 'CN', 'D', 'CM', 120, 168, 336, 'NORMAL', 'system'),
    (1, 'HGH', '杭州萧山国际机场', 'HGH', 'CN', 'D', 'CM', 120, 168, 336, 'NORMAL', 'system'),
    (1, 'NKG', '南京禄口国际机场', 'NKG', 'CN', 'D', 'CM', 120, 168, 336, 'NORMAL', 'system'),
    (1, 'LAX', '洛杉矶国际机场',   'LAX', 'US', 'I', 'IN', 120, 168, 336, 'NORMAL', 'system'),
    (1, 'FRA', '法兰克福国际机场', 'FRA', 'DE', 'I', 'CM', 120, 168, 336, 'NORMAL', 'system'),
    (1, 'NRT', '东京成田国际机场', 'TYO', 'JP', 'I', 'CM', 120, 168, 336, 'NORMAL', 'system');

INSERT IGNORE INTO flt_airport_share_config (tenant_id, airport_code, replace_airport_code, status, create_by) VALUES
    (1, 'SHA', 'PVG', 'NORMAL', 'system');

INSERT IGNORE INTO flt_rfs_route (tenant_id, dep_airport_code, arr_airport_code, trans_hours, effective_date, expire_date, require_attachment, status, create_by) VALUES
    (1, 'PVG', 'HGH', 3, '2026-01-01', '2030-12-31', 1, 'NORMAL', 'system'),
    (1, 'PVG', 'NKG', 4, '2026-01-01', '2030-12-31', 1, 'NORMAL', 'system');

INSERT IGNORE INTO flt_transit_connect_rule (tenant_id, airport_code, in_di, out_di, min_connect_minutes, status, create_by) VALUES
    (1, 'PVG', 'D', 'I', 180, 'NORMAL', 'system'),
    (1, 'PVG', 'I', 'D', 180, 'NORMAL', 'system'),
    (1, 'PVG', 'D', 'D', 120, 'NORMAL', 'system'),
    (1, 'PVG', 'I', 'I', 150, 'NORMAL', 'system');

INSERT IGNORE INTO flt_aircraft_payload_template (tenant_id, actype, dep_airport_code, arr_airport_code, flight_category, default_max_weight, default_max_volume, default_passenger_num, default_baggage_weight, default_baggage_volume, status, create_by) VALUES
    (1, 'B77F', 'PVG', 'LAX', 'C', 102000.000, 612.000, 0,   0.000,    0.000,  'NORMAL', 'system'),
    (1, 'B77F', 'PVG', 'FRA', 'C', 100000.000, 600.000, 0,   0.000,    0.000,  'NORMAL', 'system'),
    (1, 'A359', 'PVG', 'LAX', 'P', 18500.000,  111.000, 280, 4200.000, 25.200, 'NORMAL', 'system'),
    (1, 'B789', 'PVG', 'NRT', 'P', 15000.000,  90.000,  240, 3600.000, 21.600, 'NORMAL', 'system'),
    (1, 'A333', 'PEK', 'PVG', 'P', 16000.000,  96.000,  260, 3900.000, 23.400, 'NORMAL', 'system'),
    (1, 'RFS',  'PVG', 'HGH', 'C', 15000.000,  75.000,  0,   0.000,    0.000,  'NORMAL', 'system'),
    (1, 'RFS',  'PVG', 'NKG', 'C', 15000.000,  75.000,  0,   0.000,    0.000,  'NORMAL', 'system');
