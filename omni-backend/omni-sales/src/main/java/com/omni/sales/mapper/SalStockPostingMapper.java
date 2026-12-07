package com.omni.sales.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.common.core.finance.StockClosingContracts;
import com.omni.sales.entity.SalStockPosting;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

/** 销售本地库存和过账投影 Mapper。 */
public interface SalStockPostingMapper extends BaseMapper<SalStockPosting> {

    /** 以已提交交付、销退和各自原回执核对期末。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            WITH accepted AS (
              SELECT f.id, f.tenant_id, f.order_id, f.action_type, f.action_id, f.business_date,
                     f.create_time, f.quantity, f.value, f.inventory_ref_id
              FROM sal_fulfillment f
              JOIN sal_order o ON o.tenant_id = f.tenant_id AND o.id = f.order_id AND o.deleted = 0
              WHERE f.tenant_id = #{tenantId} AND o.legal_entity_code = #{legalEntityCode} AND f.deleted = 0
                AND f.status = 'POSTED' AND f.action_type IN ('DELIVER', 'RETURN')
            ), receipt_dates AS (
              SELECT f.id,
                     MIN(LEFT(JSON_UNQUOTE(JSON_EXTRACT(inbox.payload, '$.businessDate')), 10)) AS first_day,
                     MAX(LEFT(JSON_UNQUOTE(JSON_EXTRACT(inbox.payload, '$.businessDate')), 10)) AS last_day
              FROM accepted f
              JOIN sal_stock_posting_inbox inbox ON inbox.tenant_id = f.tenant_id
                AND inbox.event_type = 'inventory.stock-movement.confirmed.v1'
                AND JSON_UNQUOTE(JSON_EXTRACT(inbox.payload, '$.sourceDomain')) = 'SALES'
                AND JSON_UNQUOTE(JSON_EXTRACT(inbox.payload, '$.sourceActionId')) = f.action_id COLLATE utf8mb4_bin
                AND JSON_UNQUOTE(JSON_EXTRACT(inbox.payload, '$.movementId')) = CAST(f.inventory_ref_id AS CHAR)
                AND JSON_UNQUOTE(JSON_EXTRACT(inbox.payload, '$.movementType')) =
                  CASE f.action_type WHEN 'DELIVER' THEN 'ISSUE' ELSE 'RETURN_IN' END
              WHERE f.business_date IS NULL
                AND LEFT(JSON_UNQUOTE(JSON_EXTRACT(inbox.payload, '$.businessDate')), 10)
                  REGEXP '^[0-9]{4}-[0-9]{2}-[0-9]{2}$'
              GROUP BY f.id
            ), dated_actions AS (
              SELECT f.*, COALESCE(DATE_FORMAT(f.business_date, '%Y-%m-%d'),
                CASE WHEN dates.first_day = dates.last_day THEN dates.first_day END) AS business_day
              FROM accepted f
              LEFT JOIN receipt_dates dates ON dates.id = f.id
            ), actions AS (
              SELECT CONCAT(f.action_type, ':', f.action_id) AS action_ref,
                     f.business_day IS NOT NULL AND f.inventory_ref_id IS NOT NULL
                       AND (f.value = 0.00 OR p.voucher_id IS NOT NULL) AS complete,
                     CONCAT_WS('|', f.id, f.order_id, f.business_day, f.quantity, f.value, f.inventory_ref_id,
                       p.voucher_id) AS fact
              FROM dated_actions f
              LEFT JOIN sal_stock_posting p ON p.tenant_id = f.tenant_id
                AND p.source_kind = 'SALES_FULFILLMENT' AND p.source_id = f.id AND p.source_action_id = f.action_id
                AND p.posting_type = CASE f.action_type WHEN 'DELIVER' THEN 'SALES_COGS' ELSE 'SALES_RETURN' END
                AND p.finance_status = 'POSTED' AND p.period_code <= DATE_FORMAT(#{asOfDate}, '%Y-%m')
                AND (p.movement_id IS NULL OR p.movement_id = f.inventory_ref_id)
              WHERE (f.business_day <= DATE_FORMAT(#{asOfDate}, '%Y-%m-%d') AND
                    (#{fromDate,jdbcType=DATE} IS NULL OR f.business_day >= DATE_FORMAT(#{fromDate,jdbcType=DATE}, '%Y-%m-%d')))
                 OR (f.business_day IS NULL AND (#{fromDate,jdbcType=DATE} IS NULL OR f.create_time >= #{fromDate,jdbcType=DATE}))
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
            INSERT INTO sal_stock_posting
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
            SELECT * FROM sal_stock_posting
            WHERE tenant_id = #{tenantId} AND source_kind = #{kind}
              AND source_action_id = #{action} AND posting_type = #{postingType}
            FOR UPDATE
            """)
    SalStockPosting lockAction(@Param("tenantId") Long tenantId, @Param("kind") String kind,
                                  @Param("action") String action, @Param("postingType") String postingType);

    /**
     * 按来源事件 ID 登记销售 Inbox。
     *
     * @param tenantId 显式租户
     * @param eventType 事件类型
     * @param eventId 原事件 ID
     * @param payload 原载荷
     * @return 首次插入为 1
     */
    @InterceptorIgnore(tenantLine = "true")
    @Insert("""
            INSERT IGNORE INTO sal_stock_posting_inbox (tenant_id, event_type, event_id, payload)
            VALUES (#{tenantId}, #{eventType}, #{eventId}, #{payload})
            """)
    int recordEvent(@Param("tenantId") Long tenantId, @Param("eventType") String eventType,
                    @Param("eventId") String eventId, @Param("payload") String payload);

    /**
     * 查询已处理的相同投递。
     *
     * @param tenantId 显式租户
     * @param eventType 事件类型
     * @param eventId 原事件 ID
     * @return 原载荷
     */
    @Select("""
            SELECT payload FROM sal_stock_posting_inbox
            WHERE tenant_id = #{tenantId} AND event_type = #{eventType} AND event_id = #{eventId}
            FOR UPDATE
            """)
    String storedEvent(@Param("tenantId") Long tenantId, @Param("eventType") String eventType,
                       @Param("eventId") String eventId);
}
