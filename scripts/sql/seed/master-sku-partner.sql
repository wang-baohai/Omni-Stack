-- WP-002-S02 试点 SKU、单位换算、伙伴与来源映射（自然键幂等）
INSERT INTO md_sku (tenant_id, sku_code, sku_name, base_unit, status, create_by)
SELECT 1, code.sku_code, code.sku_name, '件', 1, 'system'
FROM (
    SELECT 'SKU-PILOT-001' AS sku_code, '试点商品A' AS sku_name
    UNION ALL SELECT 'SKU-AVG-001', '移动平均验证商品'
    UNION ALL SELECT 'SKU-RET-001', '退货验证商品'
) code
WHERE NOT EXISTS (
    SELECT 1 FROM md_sku existing
    WHERE existing.tenant_id = 1 AND existing.sku_code = code.sku_code
);

INSERT INTO md_unit_conversion (tenant_id, sku_id, from_unit, to_unit, factor, status, create_by)
SELECT sku.tenant_id, sku.id, '箱', '件', 10.000000, 1, 'system'
FROM md_sku sku
WHERE sku.tenant_id = 1 AND sku.sku_code = 'SKU-PILOT-001'
  AND NOT EXISTS (
      SELECT 1 FROM md_unit_conversion existing
      WHERE existing.tenant_id = 1 AND existing.sku_id = sku.id
        AND existing.from_unit = '箱' AND existing.to_unit = '件'
  );

INSERT INTO md_partner (tenant_id, partner_code, partner_name, normalized_name, partner_type, status, create_by)
SELECT 1, partner.partner_code, partner.partner_name, partner.normalized_name, 'COMPANY', 1, 'system'
FROM (
    SELECT 'SUP-PILOT-001' AS partner_code, '试点供应商' AS partner_name, '试点供应商' AS normalized_name
    UNION ALL SELECT 'CUS-PILOT-001', '试点客户', '试点客户'
    UNION ALL SELECT 'BP-PILOT-001', '试点伙伴', '试点伙伴'
) partner
WHERE NOT EXISTS (
    SELECT 1 FROM md_partner existing
    WHERE existing.tenant_id = 1 AND existing.partner_code = partner.partner_code
);

INSERT INTO md_partner_role (tenant_id, partner_id, role_code, status, create_by)
SELECT partner.tenant_id, partner.id, role.role_code, 1, 'system'
FROM md_partner partner
JOIN (
    SELECT 'SUP-PILOT-001' AS partner_code, 'SUPPLIER' AS role_code
    UNION ALL SELECT 'CUS-PILOT-001', 'CUSTOMER'
    UNION ALL SELECT 'BP-PILOT-001', 'CUSTOMER'
    UNION ALL SELECT 'BP-PILOT-001', 'SUPPLIER'
) role
WHERE partner.tenant_id = 1
  AND partner.partner_code = role.partner_code
  AND NOT EXISTS (
      SELECT 1 FROM md_partner_role existing
      WHERE existing.tenant_id = 1 AND existing.partner_id = partner.id
        AND existing.role_code = role.role_code
  );

INSERT INTO md_source_mapping
    (tenant_id, source_domain, source_type, source_id, target_type, target_id, status, create_by)
SELECT 1, source.source_domain, source.source_type, source.source_id,
       source.target_type, source.target_id, 'ACTIVE', 'system'
FROM (
    SELECT 'PROCUREMENT' AS source_domain, 'MATERIAL' AS source_type,
           'PILOT-MAT-001' AS source_id, 'SKU' AS target_type,
           (SELECT id FROM md_sku WHERE tenant_id = 1 AND sku_code = 'SKU-PILOT-001') AS target_id
    UNION ALL
    SELECT 'CRM', 'CUSTOMER', 'PILOT-CUS-001', 'PARTNER',
           (SELECT id FROM md_partner WHERE tenant_id = 1 AND partner_code = 'BP-PILOT-001')
    UNION ALL
    SELECT 'SRM', 'SUPPLIER', 'PILOT-SUP-001', 'PARTNER',
           (SELECT id FROM md_partner WHERE tenant_id = 1 AND partner_code = 'BP-PILOT-001')
) source
WHERE source.target_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM md_source_mapping existing
      WHERE existing.tenant_id = 1
        AND existing.source_domain = source.source_domain
        AND existing.source_type = source.source_type
        AND existing.source_id = source.source_id
  );
