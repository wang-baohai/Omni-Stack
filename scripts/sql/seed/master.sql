-- WP-002 试点法人、业务范围与组织映射（自然键幂等）
INSERT INTO md_legal_entity (tenant_id, entity_code, entity_name, base_currency, status, create_by)
SELECT 1, 'LE-PILOT-01', 'Omni 商贸（试点）有限公司', 'CNY', 1, 'system'
WHERE NOT EXISTS (
    SELECT 1 FROM md_legal_entity
    WHERE tenant_id = 1 AND entity_code = 'LE-PILOT-01'
);

INSERT INTO md_entity_scope (tenant_id, legal_entity_id, scope_code, scope_name, status, create_by)
SELECT entity.tenant_id, entity.id, scope.scope_code, scope.scope_name, 1, 'system'
FROM md_legal_entity entity
JOIN (
    SELECT 'DEFAULT' AS scope_code, '默认业务范围' AS scope_name
    UNION ALL SELECT 'PURCHASE', '采购'
    UNION ALL SELECT 'INVENTORY', '库存'
    UNION ALL SELECT 'SALES', '销售'
    UNION ALL SELECT 'FINANCE', '财务'
) scope
WHERE entity.tenant_id = 1
  AND entity.entity_code = 'LE-PILOT-01'
  AND NOT EXISTS (
      SELECT 1 FROM md_entity_scope existing
      WHERE existing.tenant_id = entity.tenant_id
        AND existing.legal_entity_id = entity.id
        AND existing.scope_code = scope.scope_code
  );

INSERT INTO md_org_entity_mapping (tenant_id, org_unit_id, legal_entity_id, status, create_by)
SELECT 1, mapping.org_unit_id, entity.id, 1, 'system'
FROM md_legal_entity entity
JOIN (
    SELECT 1 AS org_unit_id
    UNION ALL SELECT 100
) mapping
WHERE entity.tenant_id = 1
  AND entity.entity_code = 'LE-PILOT-01'
  AND NOT EXISTS (
      SELECT 1 FROM md_org_entity_mapping existing
      WHERE existing.tenant_id = 1
        AND existing.org_unit_id = mapping.org_unit_id
        AND existing.legal_entity_id = entity.id
  );
