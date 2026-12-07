-- Q-14 试点口径。正式账簿由责任人批准启用专项规则。
INSERT INTO fin_account
    (tenant_id, ledger_id, account_code, account_name, account_type, status, version, deleted, create_by)
SELECT ledger.tenant_id, ledger.id, '1901', '待处理财产损溢', 'ASSET', 1, 0, 0, 'system'
FROM fin_ledger ledger
WHERE ledger.tenant_id = 1 AND ledger.ledger_code = 'LEDGER-PILOT-01'
  AND NOT EXISTS (
      SELECT 1 FROM fin_account existing
      WHERE existing.tenant_id = ledger.tenant_id AND existing.ledger_id = ledger.id
        AND existing.account_code = '1901'
  );

INSERT INTO fin_rule_version
    (tenant_id, ledger_id, rule_code, version_no, effective_from, status, version, deleted, create_by)
SELECT ledger.tenant_id, ledger.id, 'STOCKTAKE-PENDING-v1', 1, '2026-11-01', 'DRAFT', 0, 0, 'system'
FROM fin_ledger ledger
WHERE ledger.tenant_id = 1 AND ledger.ledger_code = 'LEDGER-PILOT-01'
  AND NOT EXISTS (
      SELECT 1 FROM fin_rule_version existing
      WHERE existing.tenant_id = ledger.tenant_id AND existing.ledger_id = ledger.id
        AND existing.rule_code = 'STOCKTAKE-PENDING-v1' AND existing.version_no = 1
  );

INSERT INTO fin_stocktake_account_rule
    (rule_version_id, inventory_account_code, pending_account_code, approval_ref)
SELECT rule.id, '1405', '1901', 'Q14-PILOT-IMPLEMENTATION-v1'
FROM fin_rule_version rule
JOIN fin_ledger ledger ON ledger.id = rule.ledger_id AND ledger.tenant_id = rule.tenant_id
WHERE ledger.tenant_id = 1 AND ledger.ledger_code = 'LEDGER-PILOT-01'
  AND rule.rule_code = 'STOCKTAKE-PENDING-v1' AND rule.version_no = 1
  AND NOT EXISTS (SELECT 1 FROM fin_stocktake_account_rule existing WHERE existing.rule_version_id = rule.id);
