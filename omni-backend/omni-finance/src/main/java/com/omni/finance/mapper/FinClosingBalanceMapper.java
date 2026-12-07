package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** 关账控制科目和可追溯子账的同一时点查询。 */
public interface FinClosingBalanceMapper {

    /** 同时点读取每个盘点待处理科目的总账、未处理子账及可下钻样本。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            WITH scoped_counts AS (
              SELECT id, pending_account_code, direction, amount, resolution_date, source_action_id
              FROM fin_stocktake_pending
              WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND currency_code = #{currency}
                AND business_date <= #{cutoff}
            ), control_accounts AS (
              SELECT DISTINCT rule.pending_account_code AS account_code
              FROM fin_stocktake_account_rule rule JOIN fin_rule_version version ON version.id = rule.rule_version_id
              WHERE version.tenant_id = #{tenantId} AND version.ledger_id = #{ledgerId}
                AND version.rule_code = 'STOCKTAKE-PENDING-v1' AND version.status = 'ACTIVE'
                AND version.deleted = 0 AND version.effective_from <= #{cutoff}
              UNION SELECT pending_account_code FROM scoped_counts
            ), pending_summary AS (
              SELECT pending_account_code, COUNT(*) AS pending_count, MIN(id) AS sample_id,
                     SUM(CASE direction WHEN 'LOSS' THEN amount ELSE -amount END) AS subledger_amount
              FROM scoped_counts
              WHERE resolution_date IS NULL OR resolution_date > #{cutoff}
              GROUP BY pending_account_code
            ), gl_summary AS (
              SELECT line.account_code, SUM(line.debit_amount - line.credit_amount) AS gl_amount
              FROM fin_voucher voucher
              JOIN fin_voucher_line line ON line.voucher_id = voucher.id AND line.tenant_id = voucher.tenant_id
                AND line.deleted = 0
              JOIN control_accounts account ON account.account_code = line.account_code
              WHERE voucher.tenant_id = #{tenantId} AND voucher.ledger_id = #{ledgerId} AND voucher.currency_code = #{currency}
                AND voucher.period_code <= #{periodCode} AND voucher.voucher_date <= #{cutoff}
                AND voucher.status IN ('POSTED','REVERSED') AND voucher.deleted = 0
              GROUP BY line.account_code
            )
            SELECT account.account_code, COALESCE(gl.gl_amount, 0.00) AS gl_amount,
                   COALESCE(pending.subledger_amount, 0.00) AS subledger_amount,
                   COALESCE(pending.pending_count, 0) AS pending_count, sample.source_action_id
            FROM control_accounts account
            LEFT JOIN gl_summary gl ON account.account_code = gl.account_code
            LEFT JOIN pending_summary pending ON account.account_code = pending.pending_account_code
            LEFT JOIN scoped_counts sample ON sample.id = pending.sample_id
            ORDER BY account.account_code
            """)
    List<StocktakeBalance> stocktakeThrough(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
            @Param("currency") String currency, @Param("periodCode") String periodCode, @Param("cutoff") LocalDate cutoff);

    /** 单个待处理科目的截止余额与未处理笔数。 */
    record StocktakeBalance(String accountCode, BigDecimal glAmount, BigDecimal subledgerAmount,
                            long pendingCount, String sourceActionId) {
    }

    /** 按批准的供应商待收科目核对当前截止的原贷项子账与总账。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            WITH posted AS (
                SELECT id FROM fin_voucher
                WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND currency_code = #{currency}
                  AND period_code <= #{periodCode} AND voucher_date <= #{cutoff}
                  AND status IN ('POSTED','REVERSED') AND deleted = 0
            ), settled AS (
                SELECT settlement.credit_id, SUM(settlement.amount) AS amount
                FROM fin_supplier_credit_settlement settlement
                JOIN posted ON posted.id = settlement.voucher_id
                WHERE settlement.tenant_id = #{tenantId} AND settlement.ledger_id = #{ledgerId}
                GROUP BY settlement.credit_id
            ), recoveries AS (
                SELECT credit.recovery_account_code AS account_code,
                       SUM(credit.gross_amount - credit.ap_applied_amount > COALESCE(settled.amount, 0.00)) AS pending_count,
                       SUM(credit.gross_amount - credit.ap_applied_amount - COALESCE(settled.amount, 0.00)) AS subledger_amount
                FROM fin_supplier_credit credit
                JOIN posted ON posted.id = credit.voucher_id
                LEFT JOIN settled ON settled.credit_id = credit.id
                WHERE credit.tenant_id = #{tenantId} AND credit.ledger_id = #{ledgerId}
                  AND credit.recovery_method IS NOT NULL
                GROUP BY recovery_account_code
            ), totals AS (
                SELECT recovery.account_code, SUM(line.debit_amount - line.credit_amount) AS gl_amount
                FROM recoveries recovery
                JOIN fin_voucher_line line ON line.account_code COLLATE utf8mb4_bin = recovery.account_code
                JOIN posted ON posted.id = line.voucher_id
                WHERE line.tenant_id = #{tenantId} AND line.deleted = 0
                GROUP BY recovery.account_code
            )
            SELECT recovery.account_code, COALESCE(totals.gl_amount, 0.00) AS gl_amount,
                   recovery.subledger_amount, recovery.pending_count
            FROM recoveries recovery LEFT JOIN totals ON totals.account_code = recovery.account_code
            ORDER BY recovery.account_code
            """)
    List<SupplierRecoveryBalance> supplierRecoveryThrough(@Param("tenantId") Long tenantId,
            @Param("ledgerId") Long ledgerId, @Param("currency") String currency, @Param("periodCode") String periodCode,
            @Param("cutoff") LocalDate cutoff);

    /** 待收科目的总账与未处置供应商贷项。 */
    record SupplierRecoveryBalance(String accountCode, BigDecimal glAmount, BigDecimal subledgerAmount, long pendingCount) {
    }

    /**
     * 读取已入账的原单、核销和冲销，金额使用凭证所属账簿的本位币。
     *
     * @param tenantId 租户
     * @param ledgerId 账簿
     * @param baseCurrency 本位币
     * @param periodCode 期末期间
     * @param cutoff 期末会计日期
     * @return 控制科目与各自独立的子账来源金额
     */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            WITH RECURSIVE cutoff_vouchers AS (
                SELECT id, reversal_of, posting_type, voucher_no, source_domain, source_action_id, rule_version
                FROM fin_voucher
                WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId}
                  AND currency_code = #{baseCurrency} AND period_code <= #{periodCode}
                  AND voucher_date <= #{cutoff} AND status IN ('POSTED', 'REVERSED') AND deleted = 0
            ), voucher_effects AS (
                SELECT id, id AS original_id, 1 AS effect
                FROM cutoff_vouchers
                WHERE reversal_of IS NULL
                UNION ALL
                SELECT reversal.id, prior.original_id, -prior.effect
                FROM voucher_effects prior
                JOIN cutoff_vouchers reversal ON reversal.reversal_of = prior.id
            ), original_effects AS (
                SELECT original_id AS id, SUM(effect) AS multiplier
                FROM voucher_effects
                GROUP BY original_id
            ), subledger AS (
                SELECT 'AR' AS side, invoice.total_amount * e.multiplier AS amount
                FROM fin_ar_invoice invoice
                JOIN original_effects e ON e.id = invoice.voucher_id
                WHERE invoice.tenant_id = #{tenantId} AND invoice.ledger_id = #{ledgerId}
                  AND invoice.deleted = 0
                UNION ALL
                SELECT 'AR', -allocation.amount * e.multiplier
                FROM fin_receipt receipt
                JOIN original_effects e ON e.id = receipt.voucher_id
                JOIN fin_receipt_allocation allocation
                  ON allocation.tenant_id = receipt.tenant_id AND allocation.receipt_id = receipt.id
                  AND allocation.deleted = 0
                JOIN fin_ar_balance balance
                  ON balance.tenant_id = receipt.tenant_id AND balance.ledger_id = receipt.ledger_id
                  AND balance.id = allocation.ar_balance_id AND balance.deleted = 0
                WHERE receipt.tenant_id = #{tenantId} AND receipt.ledger_id = #{ledgerId}
                  AND receipt.deleted = 0
                UNION ALL
                SELECT 'AR', -note.amount * e.multiplier
                FROM fin_credit_note note
                JOIN original_effects e ON e.id = note.voucher_id
                JOIN fin_ar_balance balance
                  ON balance.tenant_id = note.tenant_id AND balance.ledger_id = note.ledger_id
                  AND balance.id = note.ar_balance_id AND balance.invoice_id = note.invoice_id
                  AND balance.deleted = 0
                WHERE note.tenant_id = #{tenantId} AND note.ledger_id = #{ledgerId} AND note.deleted = 0
                UNION ALL
                SELECT 'AP', invoice.total_amount * e.multiplier
                FROM fin_supplier_invoice invoice
                JOIN original_effects e ON e.id = invoice.voucher_id
                WHERE invoice.tenant_id = #{tenantId} AND invoice.ledger_id = #{ledgerId}
                  AND invoice.deleted = 0
                UNION ALL
                SELECT 'AP', -COALESCE(credit.ap_applied_amount, credit.gross_amount) * e.multiplier
                FROM fin_supplier_credit credit
                JOIN original_effects e ON e.id = credit.voucher_id
                JOIN fin_ap_balance balance
                  ON balance.tenant_id = credit.tenant_id AND balance.ledger_id = credit.ledger_id
                  AND balance.id = credit.ap_balance_id AND balance.invoice_id = credit.invoice_id
                  AND balance.deleted = 0
                WHERE credit.tenant_id = #{tenantId} AND credit.ledger_id = #{ledgerId}
                UNION ALL
                SELECT 'AP', -settlement.amount * e.multiplier
                FROM fin_supplier_credit_settlement settlement
                JOIN original_effects e ON e.id = settlement.voucher_id
                JOIN fin_ap_balance balance
                  ON balance.tenant_id = settlement.tenant_id AND balance.ledger_id = settlement.ledger_id
                  AND balance.id = settlement.offset_ap_balance_id AND balance.invoice_id = settlement.offset_invoice_id
                  AND balance.deleted = 0
                WHERE settlement.tenant_id = #{tenantId} AND settlement.ledger_id = #{ledgerId}
                  AND settlement.method = 'OFFSET'
                UNION ALL
                SELECT 'AP', -allocation.amount * e.multiplier
                FROM fin_payment payment
                JOIN original_effects e ON e.id = payment.voucher_id
                JOIN fin_payment_allocation allocation
                  ON allocation.tenant_id = payment.tenant_id AND allocation.payment_id = payment.id
                  AND allocation.deleted = 0
                JOIN fin_ap_balance balance
                  ON balance.tenant_id = payment.tenant_id AND balance.ledger_id = payment.ledger_id
                  AND balance.id = allocation.ap_balance_id AND balance.invoice_id = payment.invoice_id
                  AND balance.deleted = 0
                WHERE payment.tenant_id = #{tenantId} AND payment.ledger_id = #{ledgerId}
                  AND payment.deleted = 0
            ), control_lines AS (
                SELECT line.account_code, line.debit_amount - line.credit_amount AS net_debit,
                       voucher.id, voucher.posting_type, voucher.voucher_no
                FROM fin_voucher_line line
                JOIN cutoff_vouchers voucher ON voucher.id = line.voucher_id
                WHERE line.tenant_id = #{tenantId} AND line.deleted = 0
                  AND line.account_code IN ('1122', '2202', '1405', '5001', '2202.01')
            ), opening_gaps AS (
                SELECT MIN(CASE WHEN line.account_code = '1122' THEN COALESCE(batch.batch_key, line.voucher_no) END)
                           AS ar_opening_reference,
                       MIN(CASE WHEN line.account_code = '2202' THEN COALESCE(batch.batch_key, line.voucher_no) END)
                           AS ap_opening_reference
                FROM control_lines line
                JOIN original_effects e ON e.id = line.id AND e.multiplier <> 0
                LEFT JOIN fin_opening_batch batch
                  ON batch.tenant_id = #{tenantId} AND batch.ledger_id = #{ledgerId}
                  AND batch.voucher_id = line.id AND batch.deleted = 0
                WHERE line.posting_type = 'OPENING_BALANCE' AND line.net_debit <> 0
                  AND line.account_code IN ('1122', '2202')
                  AND batch.subledger_sha256 IS NULL
            ), accrual_vouchers AS (
                SELECT id, SUM(-net_debit) AS amount FROM control_lines
                WHERE account_code = '2202.01'
                GROUP BY id
            ), receipt_movements AS (
                SELECT voucher.id, MAX(CASE WHEN JSON_VALID(inbox.event_payload) THEN
                    CASE inbox.consumer_name WHEN 'finance-stock-movement' THEN
                        JSON_VALUE(inbox.event_payload, '$.value' RETURNING DECIMAL(19, 2) NULL ON ERROR)
                    ELSE JSON_VALUE(inbox.event_payload, '$.payload.value' RETURNING DECIMAL(19, 2) NULL ON ERROR) END
                    END) AS value_amount
                FROM cutoff_vouchers voucher
                JOIN original_effects effect ON effect.id = voucher.id AND effect.multiplier <> 0
                JOIN fin_inbox_event inbox
                  ON inbox.tenant_id = #{tenantId} AND inbox.ledger_id = #{ledgerId}
                  AND inbox.voucher_id = voucher.id AND inbox.source_key = voucher.source_action_id
                  AND inbox.status = 'POSTED' AND inbox.canonical_inbox_id IS NULL
                WHERE (voucher.posting_type = 'GOODS_RECEIPT_ACCRUAL' AND voucher.source_domain = 'PROCUREMENT'
                       AND inbox.consumer_name = 'finance-stock-movement')
                   OR (voucher.posting_type = 'PURCHASE_RETURN' AND voucher.source_domain = 'PROCUREMENT_RETURN'
                       AND inbox.consumer_name = 'finance-supplier-return')
                GROUP BY voucher.id
                HAVING COUNT(*) = 1
            ), receipt_accrual_facts AS (
                SELECT voucher.id, CASE voucher.posting_type WHEN 'GOODS_RECEIPT_ACCRUAL' THEN movement.value_amount
                       ELSE COALESCE(credit.net_amount, 0.00) - movement.value_amount END AS amount
                FROM receipt_movements movement
                JOIN cutoff_vouchers voucher ON voucher.id = movement.id
                LEFT JOIN fin_supplier_credit credit
                  ON credit.tenant_id = #{tenantId} AND credit.ledger_id = #{ledgerId} AND credit.voucher_id = voucher.id
                  AND credit.return_action_id = voucher.source_action_id COLLATE utf8mb4_bin
                  AND voucher.posting_type = 'PURCHASE_RETURN'
                WHERE movement.value_amount > 0 AND (
                    (voucher.rule_version NOT LIKE 'TAX-INVOICE-POSTING:%' AND credit.id IS NULL)
                    OR (credit.net_amount <= movement.value_amount AND voucher.rule_version LIKE 'TAX-INVOICE-POSTING:%'))
                UNION ALL
                SELECT invoice.voucher_id, -SUM(allocation.amount)
                FROM cutoff_vouchers voucher
                JOIN original_effects effect ON effect.id = voucher.id AND effect.multiplier <> 0
                JOIN fin_supplier_invoice invoice
                  ON invoice.tenant_id = #{tenantId} AND invoice.ledger_id = #{ledgerId} AND invoice.deleted = 0
                  AND invoice.voucher_id = voucher.id AND invoice.status = 'MATCHED'
                JOIN fin_invoice_allocation allocation
                  ON allocation.tenant_id = invoice.tenant_id AND allocation.invoice_id = invoice.id AND allocation.deleted = 0
                WHERE (voucher.posting_type = 'SUPPLIER_INVOICE' AND voucher.source_domain = 'SUPPLIER_INVOICE'
                       AND invoice.source_action_id = voucher.source_action_id AND invoice.tax_receipt_id IS NULL)
                   OR (voucher.posting_type = 'TAX_PURCHASE_INVOICE' AND voucher.source_domain = 'TAX_RECEIPT'
                       AND invoice.tax_receipt_id IS NOT NULL)
                GROUP BY invoice.voucher_id
            ), accrual_comparison AS (
                SELECT COALESCE(SUM(fact.amount * effect.multiplier), 0.00) AS amount,
                       MIN(CASE WHEN fact.id IS NULL AND gl.id IS NOT NULL THEN voucher.voucher_no END) AS missing_source,
                       MIN(CASE WHEN fact.id IS NOT NULL AND fact.amount <> COALESCE(gl.amount, 0.00)
                           THEN voucher.voucher_no END) AS different_source
                FROM original_effects effect
                JOIN cutoff_vouchers voucher ON voucher.id = effect.id
                LEFT JOIN accrual_vouchers gl ON gl.id = voucher.id
                LEFT JOIN receipt_accrual_facts fact ON fact.id = voucher.id
                WHERE effect.multiplier <> 0
            )
            SELECT COALESCE(SUM(CASE WHEN account_code = '1122' THEN net_debit END), 0.00) AS ar_gl,
                   COALESCE(SUM(CASE WHEN account_code = '2202' THEN -net_debit END), 0.00) AS ap_gl,
                   COALESCE(SUM(CASE WHEN account_code = '1405' THEN net_debit END), 0.00) AS inventory_gl,
                   COALESCE(SUM(CASE WHEN account_code = '5001' THEN net_debit END), 0.00) AS wip_gl,
                   (SELECT COALESCE(SUM(amount), 0.00) FROM subledger WHERE side = 'AR') AS ar_subledger,
                   (SELECT COALESCE(SUM(amount), 0.00) FROM subledger WHERE side = 'AP') AS ap_subledger,
                   (SELECT ar_opening_reference FROM opening_gaps) AS ar_opening_reference,
                   (SELECT ap_opening_reference FROM opening_gaps) AS ap_opening_reference,
                   (SELECT COALESCE(SUM(amount), 0.00) FROM accrual_vouchers) AS receipt_accrual_gl,
                   (SELECT amount FROM accrual_comparison) AS receipt_accrual_subledger,
                   (SELECT missing_source FROM accrual_comparison) AS receipt_accrual_missing_source,
                   (SELECT different_source FROM accrual_comparison) AS receipt_accrual_different_source
            FROM control_lines
            """)
    Snapshot throughPeriod(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                           @Param("baseCurrency") String baseCurrency, @Param("periodCode") String periodCode,
                           @Param("cutoff") LocalDate cutoff);

    /** 对账控制金额及首个缺少子账依据或存在差异的凭证引用。 */
    record Snapshot(BigDecimal arGl, BigDecimal apGl, BigDecimal inventoryGl, BigDecimal wipGl,
                    BigDecimal arSubledger, BigDecimal apSubledger,
                    String arOpeningReference, String apOpeningReference,
                    BigDecimal receiptAccrualGl, BigDecimal receiptAccrualSubledger,
                    String receiptAccrualMissingSource, String receiptAccrualDifferentSource) {
    }
}
