package com.omni.procurement.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.procurement.dto.GoodsReceiptContracts;
import com.omni.procurement.entity.ProcPurchaseReturn;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 采购退货 Mapper。
 *
 * @author Omni-Stack Team
 */
public interface ProcPurchaseReturnMapper extends BaseMapper<ProcPurchaseReturn> {

    /**
     * 锁定指定收货行当前占用退货数量，供并发上限校验。
     *
     * @param tenantId 租户 ID
     * @param receiptLineId 收货行 ID
     * @return 待退回或已退回的退货单
     */
    @InterceptorIgnore(dataPermission = "true")
    @Select("SELECT * FROM proc_purchase_return "
            + "WHERE tenant_id = #{tenantId} AND receipt_line_id = #{receiptLineId} "
            + "AND status IN ('REQUESTED','CONFIRMED') AND deleted = 0 FOR UPDATE")
    List<ProcPurchaseReturn> selectActiveForUpdate(@Param("tenantId") Long tenantId,
                                                   @Param("receiptLineId") Long receiptLineId);

    /** 读取已校验并锁定的订单上尚无库存回执的退货数量。 */
    @InterceptorIgnore(dataPermission = "true")
    @Select("SELECT COUNT(*) FROM proc_purchase_return WHERE tenant_id = #{tenantId} AND po_id = #{poId} "
            + "AND status = 'REQUESTED' AND deleted = 0")
    long countRequestedForOrder(@Param("tenantId") Long tenantId, @Param("poId") Long poId);

    /**
     * 按采购订单行汇总已确认退货数量。
     *
     * @param tenantId 租户 ID
     * @param poId 采购订单 ID
     * @return 订单行退货数量
     */
    @InterceptorIgnore(dataPermission = "true")
    @Select("SELECT po_line_id AS poLineId, SUM(quantity) AS totalQuantity "
            + "FROM proc_purchase_return WHERE tenant_id = #{tenantId} AND po_id = #{poId} "
            + "AND status = 'CONFIRMED' AND deleted = 0 GROUP BY po_line_id")
    List<GoodsReceiptContracts.ReceivedTotal> selectConfirmedTotals(
            @Param("tenantId") Long tenantId, @Param("poId") Long poId);

    /** 汇总已占用且尚未确认的退货，供财务校验匹配额度。 */
    @InterceptorIgnore(dataPermission = "true")
    @Select("SELECT po_line_id AS poLineId, SUM(quantity) AS totalQuantity "
            + "FROM proc_purchase_return WHERE tenant_id = #{tenantId} AND po_id = #{poId} "
            + "AND status = 'REQUESTED' AND deleted = 0 GROUP BY po_line_id")
    List<GoodsReceiptContracts.ReceivedTotal> selectRequestedTotals(
            @Param("tenantId") Long tenantId, @Param("poId") Long poId);

    /**
     * 按采购订单行汇总已确认的替换退货数量。
     *
     * @param tenantId 租户 ID
     * @param poId 采购订单 ID
     * @return 订单行替换退货数量
     */
    @InterceptorIgnore(dataPermission = "true")
    @Select("SELECT po_line_id AS poLineId, SUM(quantity) AS totalQuantity "
            + "FROM proc_purchase_return WHERE tenant_id = #{tenantId} AND po_id = #{poId} "
            + "AND status = 'CONFIRMED' AND return_type = 'REPLACEMENT' AND deleted = 0 "
            + "GROUP BY po_line_id")
    List<GoodsReceiptContracts.ReceivedTotal> selectConfirmedReplacementTotals(
            @Param("tenantId") Long tenantId, @Param("poId") Long poId);
}
