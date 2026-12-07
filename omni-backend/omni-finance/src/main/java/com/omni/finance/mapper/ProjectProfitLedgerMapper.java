package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.util.List;

/** 按实际凭证期间计算项目的当期发生额，原凭证在所属期间继续可查。 */
public interface ProjectProfitLedgerMapper {

    /** 从授权项目的应收、贷项与费用来源读取本期生效金额。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            WITH RECURSIVE allocations AS (
                SELECT invoice.voucher_id, 'SALES_INVOICE' AS source_type, invoice.invoice_no AS source_action_id,
                       line.order_line_id AS source_line_id, line.total_amount AS amount, line.id AS allocation_id
                FROM fin_ar_invoice_line line
                JOIN fin_ar_invoice invoice ON invoice.tenant_id=line.tenant_id AND invoice.id=line.invoice_id
                WHERE line.tenant_id=#{tenantId} AND line.project_id=#{projectId} AND line.deleted=0
                  AND invoice.ledger_id=#{ledgerId} AND invoice.deleted=0 AND invoice.status='POSTED'
                UNION ALL
                SELECT note.voucher_id,
                       CASE WHEN applied.id IS NULL AND other.id IS NOT NULL
                            THEN 'UNASSIGNED_CREDIT' ELSE 'SALES_CREDIT' END,
                       note.credit_no, applied.order_line_id,
                       CASE WHEN applied.id IS NULL AND other.id IS NOT NULL THEN 0.00 ELSE -note.amount END, note.id
                FROM fin_credit_note note
                LEFT JOIN fin_ar_invoice_line applied ON applied.tenant_id=note.tenant_id AND applied.invoice_id=note.invoice_id
                    AND applied.id=note.invoice_line_id AND applied.project_id=#{projectId} AND applied.deleted=0
                LEFT JOIN LATERAL (
                    SELECT line.id FROM fin_ar_invoice_line line
                    WHERE line.tenant_id=note.tenant_id AND line.invoice_id=note.invoice_id AND line.deleted=0
                      AND (line.project_id IS NULL OR line.project_id<>#{projectId}) LIMIT 1
                ) other ON note.invoice_line_id IS NULL
                WHERE note.tenant_id=#{tenantId} AND note.ledger_id=#{ledgerId} AND note.status='POSTED' AND note.deleted=0
                  AND (applied.id IS NOT NULL OR note.invoice_line_id IS NULL AND EXISTS (
                    SELECT 1 FROM fin_ar_invoice_line line WHERE line.tenant_id=note.tenant_id
                      AND line.invoice_id=note.invoice_id AND line.project_id=#{projectId} AND line.deleted=0
                  ))
                UNION ALL
                SELECT cost.voucher_id, cost.source_type, cost.source_action_id, NULL, cost.amount, cost.id
                FROM fin_project_cost cost
                WHERE cost.tenant_id=#{tenantId} AND cost.project_id=#{projectId} AND cost.deleted=0
                  AND cost.status='ACTIVE' AND cost.source_type IN ('EXPENSE','REIMBURSEMENT','PROCUREMENT')
            ), effects AS (
                SELECT voucher.id, voucher.period_code, allocations.source_type, allocations.source_action_id,
                       allocations.source_line_id, allocations.amount, allocations.allocation_id, 1 AS direction
                FROM allocations
                JOIN fin_voucher voucher ON voucher.id=allocations.voucher_id
                WHERE voucher.tenant_id=#{tenantId} AND voucher.ledger_id=#{ledgerId} AND voucher.deleted=0
                  AND voucher.period_code<=#{period} AND voucher.status IN ('POSTED','REVERSED')
                  AND voucher.reversal_of IS NULL
                  AND (allocations.source_type='SALES_INVOICE' AND voucher.posting_type IN ('SALES_INVOICE','TAX_SALES_INVOICE')
                       OR allocations.source_type IN ('SALES_CREDIT','UNASSIGNED_CREDIT') AND voucher.posting_type='SALES_CREDIT'
                       OR allocations.source_type IN ('EXPENSE','REIMBURSEMENT','PROCUREMENT') AND EXISTS (
                          SELECT 1 FROM fin_voucher_line line WHERE line.tenant_id=voucher.tenant_id
                            AND line.voucher_id=voucher.id AND line.deleted=0 AND line.account_code LIKE '6%'
                            AND line.debit_amount>0
                       ))
                UNION ALL
                SELECT voucher.id, voucher.period_code, prior.source_type, prior.source_action_id,
                       prior.source_line_id, prior.amount, prior.allocation_id, -prior.direction
                FROM effects prior
                JOIN fin_voucher voucher ON voucher.reversal_of=prior.id
                WHERE voucher.tenant_id=#{tenantId} AND voucher.ledger_id=#{ledgerId} AND voucher.deleted=0
                  AND voucher.period_code<=#{period} AND voucher.status IN ('POSTED','REVERSED')
            )
            SELECT source_type, source_action_id, source_line_id, amount*direction AS amount, id AS voucher_id
            FROM effects WHERE period_code=#{period} ORDER BY id, allocation_id
            """)
    List<Entry> financeEntries(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                               @Param("projectId") Long projectId, @Param("period") String period);

    /** 以源订单、履约动作及凭证分录核对当期销售出库与销退成本。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            WITH RECURSIVE source_actions AS (
                SELECT facts.* FROM JSON_TABLE(#{facts}, '$[*]' COLUMNS (
                    action_id VARCHAR(128) PATH '$.actionId', valuation_action VARCHAR(128) PATH '$.valuationAction',
                    order_id BIGINT PATH '$.orderId', order_line_id BIGINT PATH '$.orderLineId',
                    posting_type VARCHAR(32) PATH '$.postingType'
                )) facts
            ), effects AS (
                SELECT voucher.id, voucher.period_code, source_actions.action_id, source_actions.order_line_id
                FROM source_actions
                JOIN fin_voucher voucher ON voucher.tenant_id=#{tenantId} AND voucher.ledger_id=#{ledgerId}
                    AND voucher.source_domain='SALES'
                    AND voucher.source_action_id=source_actions.action_id COLLATE utf8mb4_unicode_ci
                    AND voucher.posting_type=source_actions.posting_type COLLATE utf8mb4_unicode_ci
                WHERE voucher.period_code<=#{period} AND voucher.status IN ('POSTED','REVERSED') AND voucher.deleted=0
                  AND voucher.reversal_of IS NULL AND EXISTS (
                    SELECT 1 FROM fin_voucher_line line WHERE line.tenant_id=voucher.tenant_id
                      AND line.voucher_id=voucher.id AND line.deleted=0 AND line.account_code='6401'
                      AND line.source_document_id=CONCAT('SO-',source_actions.order_id)
                      AND line.source_line_id=source_actions.valuation_action COLLATE utf8mb4_unicode_ci
                  )
                UNION ALL
                SELECT voucher.id, voucher.period_code, prior.action_id, prior.order_line_id
                FROM effects prior
                JOIN fin_voucher voucher ON voucher.reversal_of=prior.id
                WHERE voucher.tenant_id=#{tenantId} AND voucher.ledger_id=#{ledgerId} AND voucher.deleted=0
                  AND voucher.period_code<=#{period} AND voucher.status IN ('POSTED','REVERSED')
            )
            SELECT 'INVENTORY_COST' AS source_type, effects.action_id AS source_action_id,
                   effects.order_line_id AS source_line_id, SUM(line.debit_amount-line.credit_amount) AS amount,
                   effects.id AS voucher_id
            FROM effects
            JOIN fin_voucher_line line ON line.tenant_id=#{tenantId} AND line.voucher_id=effects.id
                AND line.deleted=0 AND line.account_code='6401'
            WHERE effects.period_code=#{period}
            GROUP BY effects.id, effects.action_id, effects.order_line_id
            ORDER BY effects.id
            """)
    List<Entry> inventoryCost(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                              @Param("period") String period, @Param("facts") String facts);

    /** 由实际生效凭证支持的一笔当期发生额。 */
    record Entry(String sourceType, String sourceActionId, Long sourceLineId, BigDecimal amount, Long voucherId) {
    }
}
