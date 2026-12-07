package com.omni.procurement.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.common.core.finance.StockClosingContracts;
import com.omni.procurement.entity.ProcStockPosting;
import com.omni.procurement.entity.ProcPurchaseReturn;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

/** 采购本地库存和过账投影 Mapper。 */
public interface ProcStockPostingMapper extends BaseMapper<ProcStockPosting> {

    /** 以已确认收货行、已受理退货和各自原回执核对期末。 */
    @InterceptorIgnore(tenantLine = "true", dataPermission = "true")
    @Select("""
            WITH receipt_actions AS (
              SELECT CONCAT('RECEIPT:', g.id, '/', line.id) AS action_ref,
                     CASE WHEN line.quality_status = 'PENDING' THEN pending.movement_id IS NOT NULL
                          ELSE (direct.movement_id IS NOT NULL) + (released.movement_id IS NOT NULL) = 1
                            AND (ROUND(line.received_quantity * po_line.unit_price, 2) = 0.00
                              OR direct.voucher_id IS NOT NULL OR released.voucher_id IS NOT NULL)
                     END AS complete,
                     CONCAT_WS('|', line.quality_status, g.receive_time, line.received_quantity,
                       po_line.unit_price, pending.movement_id, direct.movement_id, direct.voucher_id,
                       released.movement_id, released.voucher_id) AS fact
              FROM proc_goods_receipt g
              JOIN proc_goods_receipt_line line ON line.tenant_id = g.tenant_id
                AND line.goods_receipt_id = g.id AND line.deleted = 0
              JOIN proc_purchase_order po ON po.tenant_id = g.tenant_id AND po.id = g.po_id AND po.deleted = 0
              LEFT JOIN proc_purchase_order_line po_line ON po_line.tenant_id = po.tenant_id
                AND po_line.po_id = po.id AND po_line.id = line.po_line_id AND po_line.deleted = 0
              LEFT JOIN proc_stock_posting pending ON pending.tenant_id = g.tenant_id
                AND pending.source_kind = 'PURCHASE_RECEIPT_LINE' AND pending.source_id = line.id
                AND pending.source_action_id = CONCAT(line.id, ':RECEIPT')
                AND pending.posting_type = 'RECEIPT_PENDING' AND pending.movement_type = 'RECEIPT_PENDING'
              LEFT JOIN proc_stock_posting direct ON direct.tenant_id = g.tenant_id
                AND direct.source_kind = 'PURCHASE_RECEIPT_LINE' AND direct.source_id = line.id
                AND direct.source_action_id = CONCAT(line.id, ':RECEIPT')
                AND direct.posting_type = 'GOODS_RECEIPT_ACCRUAL'
                AND direct.movement_type = 'RECEIPT_AVAILABLE'
                AND (direct.voucher_id IS NULL OR (direct.finance_status = 'POSTED'
                  AND direct.period_code <= DATE_FORMAT(#{asOfDate}, '%Y-%m')))
              LEFT JOIN proc_stock_posting released ON released.tenant_id = g.tenant_id
                AND released.source_kind = 'PURCHASE_RECEIPT_LINE' AND released.source_id = line.id
                AND released.source_action_id = CONCAT(line.id, ':RELEASE')
                AND released.posting_type = 'GOODS_RECEIPT_ACCRUAL' AND released.movement_type = 'RELEASE'
                AND (released.voucher_id IS NULL OR (released.finance_status = 'POSTED'
                  AND released.period_code <= DATE_FORMAT(#{asOfDate}, '%Y-%m')))
              WHERE g.tenant_id = #{tenantId} AND g.status = 'CONFIRMED' AND g.deleted = 0
                AND po.legal_entity_code = #{legalEntityCode}
                AND line.quality_status IN ('PENDING', 'PASS')
                AND (#{fromDate,jdbcType=DATE} IS NULL OR g.receive_time >= #{fromDate,jdbcType=DATE})
                AND g.receive_time < DATE_ADD(#{asOfDate}, INTERVAL 1 DAY)
            ), return_actions AS (
              SELECT CONCAT('PURCHASE_RETURN:', returned.request_id) AS action_ref,
                     returned.status = 'CONFIRMED' AND returned.inventory_movement_id IS NOT NULL
                       AND (returned.value = 0.00 OR p.voucher_id IS NOT NULL) AS complete,
                     CONCAT_WS('|', returned.id, returned.status, returned.create_time, returned.value,
                       returned.inventory_movement_id, p.voucher_id) AS fact
              FROM proc_purchase_return returned
              LEFT JOIN proc_stock_posting p ON p.tenant_id = returned.tenant_id
                AND p.source_kind = 'PURCHASE_RETURN' AND p.source_id = returned.id
                AND p.source_action_id = returned.request_id AND p.posting_type = 'PURCHASE_RETURN'
                AND p.finance_status = 'POSTED' AND p.period_code <= DATE_FORMAT(#{asOfDate}, '%Y-%m')
                AND (p.movement_id IS NULL OR p.movement_id = returned.inventory_movement_id)
              WHERE returned.tenant_id = #{tenantId} AND returned.legal_entity_code = #{legalEntityCode}
                AND returned.deleted = 0 AND returned.status IN ('REQUESTED', 'CONFIRMED')
                AND (#{fromDate,jdbcType=DATE} IS NULL OR returned.create_time >= #{fromDate,jdbcType=DATE})
                AND returned.create_time < DATE_ADD(#{asOfDate}, INTERVAL 1 DAY)
            ), actions AS (
              SELECT * FROM receipt_actions
              UNION ALL
              SELECT * FROM return_actions
            )
            SELECT COUNT(*) AS action_count, COUNT(CASE WHEN COALESCE(complete, 0) = 0 THEN 1 END) AS pending_count,
                   MIN(CASE WHEN COALESCE(complete, 0) = 0 THEN action_ref END) AS first_pending_action,
                   CASE WHEN COUNT(*) = 0 THEN REPEAT('0', 64)
                     ELSE LOWER(HEX(BIT_XOR(UNHEX(SHA2(CONCAT_WS('|', action_ref, COALESCE(complete, 0), fact), 256)))))
                   END AS watermark
            FROM actions
            """)
    StockClosingContracts.Progress closingProgress(@Param("tenantId") Long tenantId,
            @Param("legalEntityCode") String legalEntityCode, @Param("fromDate") LocalDate fromDate,
            @Param("asOfDate") LocalDate asOfDate);

    /**
     * 首次保留来源动作，重复命中时使现有投影参加同一事务的锁。
     *
     * @param tenantId 显式租户
     * @param kind 源单类型
     * @param sourceId 本服务源单行 ID
     * @param action 动作键
     * @param postingType 过账类型
     * @return 影响行数
     */
    @InterceptorIgnore(tenantLine = "true")
    @Insert("""
            INSERT INTO proc_stock_posting
              (tenant_id, source_kind, source_id, source_action_id, posting_type)
            VALUES (#{tenantId}, #{kind}, #{sourceId}, #{action}, #{postingType})
            ON DUPLICATE KEY UPDATE id = id
            """)
    int reserve(@Param("tenantId") Long tenantId, @Param("kind") String kind,
                @Param("sourceId") Long sourceId, @Param("action") String action,
                @Param("postingType") String postingType);

    /**
     * 锁定当前动作的投影行。
     *
     * @param tenantId 显式租户
     * @param kind 源单类型
     * @param action 动作键
     * @param postingType 过账类型
     * @return 投影当前行
     */
    @Select("""
            SELECT * FROM proc_stock_posting
            WHERE tenant_id = #{tenantId} AND source_kind = #{kind}
              AND source_action_id = #{action} AND posting_type = #{postingType}
            FOR UPDATE
            """)
    ProcStockPosting lockAction(@Param("tenantId") Long tenantId, @Param("kind") String kind,
                                  @Param("action") String action, @Param("postingType") String postingType);

    /**
     * 校验消息所指收货行确属本租户的已确认收货单。
     *
     * @param tenantId 可信事件租户
     * @param lineId 收货行 ID
     * @return 所属收货单 ID
     */
    @InterceptorIgnore(dataPermission = "true")
    @Select("""
            SELECT receipt.id
            FROM proc_goods_receipt_line line
            JOIN proc_goods_receipt receipt ON receipt.tenant_id = line.tenant_id
              AND receipt.id = line.goods_receipt_id
            WHERE line.tenant_id = #{tenantId} AND line.id = #{lineId} AND line.deleted = 0
              AND receipt.deleted = 0 AND receipt.status = 'CONFIRMED'
            """)
    Long confirmedReceiptId(@Param("tenantId") Long tenantId, @Param("lineId") Long lineId);

    /**
     * 校验消息所指退货动作确属本租户的已申请或已确认退货。
     *
     * @param tenantId 可信事件租户
     * @param actionId 退货请求键
     * @return 用于关联的退货字段
     */
    @InterceptorIgnore(dataPermission = "true")
    @Select("""
            SELECT id, return_no, receipt_line_id, inventory_movement_id
            FROM proc_purchase_return
            WHERE tenant_id = #{tenantId} AND request_id = #{actionId}
              AND deleted = 0 AND status IN ('REQUESTED', 'CONFIRMED')
            """)
    ProcPurchaseReturn pendingOrConfirmedReturn(@Param("tenantId") Long tenantId, @Param("actionId") String actionId);
}
