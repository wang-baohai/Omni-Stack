-- WP-103-S01 试点账簿、科目与期间（自然键幂等）
INSERT INTO fin_ledger
    (tenant_id, ledger_code, ledger_name, legal_entity_code, base_currency, status, version, deleted, create_by)
SELECT 1, 'LEDGER-PILOT-01', '试点总账', 'LE-PILOT-01', 'CNY', 1, 0, 0, 'system'
WHERE NOT EXISTS (
    SELECT 1 FROM fin_ledger existing
    WHERE existing.tenant_id = 1 AND existing.ledger_code = 'LEDGER-PILOT-01'
);

INSERT INTO fin_account
    (tenant_id, ledger_id, account_code, account_name, account_type, status, version, deleted, create_by)
SELECT 1, ledger.id, codes.account_code, codes.account_name, codes.account_type, 1, 0, 0, 'system'
FROM fin_ledger ledger
JOIN (
    SELECT '1002' AS account_code, '银行存款' AS account_name, 'ASSET' AS account_type
    UNION ALL SELECT '1122', '应收账款', 'ASSET'
    UNION ALL SELECT '1405', '库存商品', 'ASSET'
    UNION ALL SELECT '2202', '应付账款', 'LIABILITY'
    UNION ALL SELECT '2202.01', '应付账款—收货暂估', 'LIABILITY'
    UNION ALL SELECT '4001', '实收资本', 'EQUITY'
    UNION ALL SELECT '4103', '本年利润', 'EQUITY'
    UNION ALL SELECT '6001', '主营业务收入', 'REVENUE'
    UNION ALL SELECT '6401', '主营业务成本', 'EXPENSE'
    UNION ALL SELECT '6603', '财务费用—尾差', 'EXPENSE'
) codes
WHERE ledger.tenant_id = 1 AND ledger.ledger_code = 'LEDGER-PILOT-01'
  AND NOT EXISTS (
      SELECT 1 FROM fin_account existing
      WHERE existing.tenant_id = ledger.tenant_id
        AND existing.ledger_id = ledger.id
        AND existing.account_code = codes.account_code
  );

INSERT INTO fin_period
    (tenant_id, ledger_id, period_code, start_date, end_date, status, version, deleted, create_by)
SELECT 1, ledger.id, periods.period_code, periods.start_date, periods.end_date,
       periods.status, 0, 0, 'system'
FROM fin_ledger ledger
JOIN (
    SELECT '2026-11' AS period_code, '2026-11-01' AS start_date,
           '2026-11-30' AS end_date, 'OPEN' AS status
    UNION ALL SELECT '2026-10', '2026-10-01', '2026-10-31', 'CLOSED'
) periods
WHERE ledger.tenant_id = 1 AND ledger.ledger_code = 'LEDGER-PILOT-01'
  AND NOT EXISTS (
      SELECT 1 FROM fin_period existing
      WHERE existing.tenant_id = ledger.tenant_id
        AND existing.ledger_id = ledger.id
        AND existing.period_code = periods.period_code
  );

INSERT INTO fin_rule_version
    (tenant_id, ledger_id, rule_code, version_no, effective_from, status, version, deleted, create_by)
SELECT 1, ledger.id, 'POSTING-RULES-v1', 1, '2026-01-01', 'ACTIVE', 0, 0, 'system'
FROM fin_ledger ledger
WHERE ledger.tenant_id = 1 AND ledger.ledger_code = 'LEDGER-PILOT-01'
  AND NOT EXISTS (
      SELECT 1 FROM fin_rule_version existing
      WHERE existing.tenant_id = ledger.tenant_id
        AND existing.ledger_id = ledger.id
        AND existing.rule_code = 'POSTING-RULES-v1'
        AND existing.version_no = 1
  );
