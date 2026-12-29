-- omni_pricing 产品、销售政策、阶梯运价、协议考核量与112票证池仿真种子（幂等）。
INSERT IGNORE INTO prc_product (tenant_id, product_code, product_name, product_name_en, allowed_voyage_flights_json, allowed_spl_codes, allowed_commodities, status, create_by) VALUES
    (1, 'GEN',     '标准普货', 'General Cargo',   NULL, 'GEN,HEA,BIG',          NULL,       'ONLINE', 'system'),
    (1, 'EXPRESS', '东航快运', 'CEAIR Express',   NULL, 'GEN,XPS,VAL',          NULL,       'ONLINE', 'system'),
    (1, 'FRESH',   '东航冷链', 'CEAIR ColdChain', NULL, 'PER,COL,ICE,AVI,GEN',  '0008,0010','ONLINE', 'system');

INSERT IGNORE INTO prc_sales_policy (tenant_id, sales_policy_code, sales_policy_name, sales_policy_name_en, policy_type, apply_type, require_limit_flag, status, create_by) VALUES
    (1, 'STD_112',  '标准散货112政策',   'Standard 112',    'Standard', '112', 0, 'NORMAL', 'system'),
    (1, 'CONTRACT', '核心协议包量政策',  'Contract BSA',    'Contract', '112', 1, 'NORMAL', 'system'),
    (1, 'PM',       '销售通告(免结算板)', 'Promo Notice PM', 'Standard', '112', 0, 'NORMAL', 'system'),
    (1, 'SPA_STD',  'SPA联运标准政策',   'SPA Standard',    'Standard', 'SPA', 0, 'NORMAL', 'system'),
    (1, 'ULD_XFER', '空板箱调拨政策',    'ULD Transfer',    'Standard', '112', 0, 'NORMAL', 'system');

INSERT IGNORE INTO prc_rate_tariff (tenant_id, tariff_code, sales_policy_code, origin, dest, agent_six_code, product_code, di, weight_break_code, min_weight, max_weight, unit_price, min_charge, currency_code, effective_date, expire_date, status, create_by) VALUES
    (1, 'TF-PVG-LAX-N',    'STD_112',  'PVG', 'LAX', NULL,      'GEN', 'I', 'N',     0.000,   44.999,  45.0000, 380.0000, 'CNY', '2026-01-01', '2030-12-31', 'NORMAL', 'system'),
    (1, 'TF-PVG-LAX-Q45',  'STD_112',  'PVG', 'LAX', NULL,      'GEN', 'I', 'Q45',   45.000,  299.999, 36.0000, 380.0000, 'CNY', '2026-01-01', '2030-12-31', 'NORMAL', 'system'),
    (1, 'TF-PVG-LAX-Q300', 'STD_112',  'PVG', 'LAX', NULL,      'GEN', 'I', 'Q300',  300.000, 999.999, 28.5000, 380.0000, 'CNY', '2026-01-01', '2030-12-31', 'NORMAL', 'system'),
    (1, 'TF-PVG-LAX-Q1000','STD_112',  'PVG', 'LAX', NULL,      'GEN', 'I', 'Q1000', 1000.000,NULL,    24.0000, 380.0000, 'CNY', '2026-01-01', '2030-12-31', 'NORMAL', 'system'),
    (1, 'TF-PVG-LAX-BSA',  'CONTRACT', 'PVG', 'LAX', 'AGT001',  'GEN', 'I', 'Q100',  100.000, NULL,    22.5000, 500.0000, 'CNY', '2026-01-01', '2030-12-31', 'NORMAL', 'system'),
    (1, 'TF-PVG-LAX-PM',   'PM',       'PVG', 'LAX', NULL,      'GEN', 'I', 'N',     0.000,   NULL,    26.0000, 300.0000, 'CNY', '2026-01-01', '2030-12-31', 'NORMAL', 'system'),
    (1, 'TF-PEK-PVG-DOM',  'STD_112',  'PEK', 'PVG', NULL,      'GEN', 'D', 'N',     0.000,   NULL,    6.5000,  80.0000,  'CNY', '2026-01-01', '2030-12-31', 'NORMAL', 'system'),
    (1, 'TF-PVG-HGH-RFS',  'STD_112',  'PVG', 'HGH', NULL,      'GEN', 'D', 'N',     0.000,   NULL,    2.0000,  50.0000,  'CNY', '2026-01-01', '2030-12-31', 'NORMAL', 'system');

INSERT IGNORE INTO prc_agreement_quota (tenant_id, agreement_no, agent_six_code, sales_policy_code, origin, dest, period_type, check_type, agreed_weight, completed_weight, daily_planned_weight, daily_actual_weight, effective_date, expire_date, status, create_by) VALUES
    (1, 'AGM-PVG-LAX-2026', 'AGT001', 'CONTRACT', 'PVG', 'LAX', 'WHOLEMON', '03', 50000.000, 0.000, 5000.000, 0.000, '2026-01-01', '2030-12-31', 'ACTIVE', 'system');

INSERT IGNORE INTO prc_awb_stock_range (tenant_id, awb_prefix, ticket_from, ticket_to, agent_six_code, iata_code, di, status, create_by) VALUES
    (1, '112', 1000000, 1099999, 'AGT001', '0831234', 'I', 'ACTIVE', 'system'),
    (1, '112', 2000000, 2099999, 'AGT001', '0831234', 'D', 'ACTIVE', 'system'),
    (1, '112', 3000000, 3099999, 'AGT002', '0835678', 'I', 'ACTIVE', 'system');
