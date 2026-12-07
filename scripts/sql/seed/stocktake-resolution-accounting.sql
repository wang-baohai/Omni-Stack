-- Q-14 普通盘盈盘亏隔离试点。正式规则保留草案，生效以已批准的账簿配置为准。
INSERT INTO fin_rule_version
    (tenant_id, ledger_id, rule_code, version_no, effective_from, status, version, deleted, create_by)
SELECT ledger.tenant_id, ledger.id, 'STOCKTAKE-RESOLUTION-v1', 1, '2026-11-01', 'DRAFT', 0, 0, 'system'
FROM fin_ledger ledger
WHERE ledger.tenant_id = 1 AND ledger.ledger_code = 'LEDGER-PILOT-01'
  AND NOT EXISTS (
    SELECT 1 FROM fin_rule_version existing
    WHERE existing.tenant_id = ledger.tenant_id AND existing.ledger_id = ledger.id
      AND existing.rule_code = 'STOCKTAKE-RESOLUTION-v1' AND existing.version_no = 1
  );

INSERT INTO fin_stocktake_resolution_rule
    (rule_version_id, direction, reason_code, reason_name, offset_account_code, approval_ref)
SELECT rule.id, item.direction, item.reason_code, item.reason_name, '6601', 'Q14-PILOT-RESOLUTION-v1'
FROM fin_rule_version rule
JOIN fin_ledger ledger ON ledger.id = rule.ledger_id AND ledger.tenant_id = rule.tenant_id
CROSS JOIN (
    SELECT 'GAIN' AS direction, 'COUNTING_GAIN' AS reason_code, '计量或收发差错盘盈' AS reason_name
    UNION ALL SELECT 'LOSS', 'ORDINARY_LOSS', '计量或日常管理差错盘亏'
) item
WHERE ledger.tenant_id = 1 AND ledger.ledger_code = 'LEDGER-PILOT-01'
  AND rule.rule_code = 'STOCKTAKE-RESOLUTION-v1' AND rule.version_no = 1
  AND NOT EXISTS (
    SELECT 1 FROM fin_stocktake_resolution_rule existing
    WHERE existing.rule_version_id = rule.id AND existing.direction = item.direction
      AND existing.reason_code = item.reason_code
  );
