package com.omni.procurement.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.procurement.dto.PurchaseOrderViews.OpenSupplyLine;
import com.omni.procurement.entity.ProcPurchaseOrderLine;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 采购订单行 Mapper。
 *
 * @author Omni-Stack Team
 */
public interface ProcPurchaseOrderLineMapper extends BaseMapper<ProcPurchaseOrderLine> {

    /**
     * 在同一读取快照内按采购订单待交口径计算指定法人的供给。
     *
     * @param tenantId 可信内部请求的租户
     * @param legalEntityCode 法人编码
     * @return 待交量为正的有效订单行
     */
    @InterceptorIgnore(tenantLine = "true", dataPermission = "true")
    @Select("""
            SELECT supply.legal_entity_code AS legalEntityCode,
                   CAST(supply.material_id AS CHAR) AS materialId,
                   supply.material_code AS materialCode, supply.material_code AS skuCode,
                   supply.unit, CAST(supply.remaining_qty AS CHAR) AS remainingQty,
                   CAST(supply.expected_date AS CHAR) AS expectedDate
            FROM (
                SELECT po.legal_entity_code, pol.material_id, pol.material_code, pol.unit,
                       COALESCE(pol.expected_delivery_date, po.expected_delivery_date) AS expected_date,
                       pol.quantity
                           - COALESCE((
                               SELECT SUM(grl.received_quantity)
                               FROM proc_goods_receipt gr
                               JOIN proc_goods_receipt_line grl
                                 ON grl.tenant_id = gr.tenant_id AND grl.goods_receipt_id = gr.id
                               WHERE gr.tenant_id = pol.tenant_id AND gr.po_id = po.id
                                 AND grl.po_line_id = pol.id AND gr.status = 'CONFIRMED'
                                 AND gr.deleted = 0 AND grl.deleted = 0
                           ), 0)
                           + COALESCE((
                               SELECT SUM(pr.quantity)
                               FROM proc_purchase_return pr
                               WHERE pr.tenant_id = pol.tenant_id AND pr.po_id = po.id
                                 AND pr.po_line_id = pol.id AND pr.status = 'CONFIRMED'
                                 AND pr.return_type = 'REPLACEMENT' AND pr.deleted = 0
                           ), 0) AS remaining_qty
                FROM proc_purchase_order po
                JOIN proc_purchase_order_line pol
                  ON pol.tenant_id = po.tenant_id AND pol.po_id = po.id
                WHERE po.tenant_id = #{tenantId} AND po.legal_entity_code = #{legalEntityCode}
                  AND po.status IN ('CONFIRMED', 'PARTIAL_RECEIVED')
                  AND po.deleted = 0 AND pol.deleted = 0
            ) supply
            WHERE supply.remaining_qty > 0
            """)
    List<OpenSupplyLine> selectOpenSupply(@Param("tenantId") Long tenantId,
                                        @Param("legalEntityCode") String legalEntityCode);
}
