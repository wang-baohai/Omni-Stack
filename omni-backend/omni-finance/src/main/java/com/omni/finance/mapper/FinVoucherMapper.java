package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinOpeningBatch;
import com.omni.finance.entity.FinVoucher;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

/** 凭证 Mapper。 */
public interface FinVoucherMapper extends BaseMapper<FinVoucher> {

    /** 查找原始、同账簿且可使用的总账期初凭证。 */
    default FinVoucher usableOpening(FinLedger ledger, FinOpeningBatch batch, boolean lock) {
        var query = new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, ledger.getTenantId()).eq(FinVoucher::getLedgerId, ledger.getId())
                .eq(FinVoucher::getId, batch.getVoucherId()).eq(FinVoucher::getStatus, "POSTED")
                .eq(FinVoucher::getSourceDomain, "OPENING").eq(FinVoucher::getPostingType, "OPENING_BALANCE")
                .eq(FinVoucher::getSourceActionId, batch.getBatchKey()).last(lock, "FOR UPDATE");
        FinVoucher voucher = selectOne(query);
        if (voucher == null || voucher.getBusinessDate() == null || voucher.getVoucherDate() == null
                || !ledger.getLegalEntityCode().equals(voucher.getLegalEntityCode())
                || !ledger.getBaseCurrency().equals(voucher.getCurrencyCode())
                || exists(new LambdaQueryWrapper<FinVoucher>()
                        .eq(FinVoucher::getTenantId, ledger.getTenantId()).eq(FinVoucher::getLedgerId, ledger.getId())
                        .eq(FinVoucher::getReversalOf, batch.getVoucherId()).eq(FinVoucher::getStatus, "POSTED"))) {
            return null;
        }
        return voucher;
    }

    /** 冲销期初时与未清导入共用的凭证锁。 */
    @Select("SELECT * FROM fin_voucher WHERE tenant_id = #{tenantId} AND id = #{id} AND deleted = 0 FOR UPDATE")
    FinVoucher lockOpeningVoucher(@Param("tenantId") Long tenantId, @Param("id") Long id);

    /** 用当前读核对期初凭证是否已有未清子账。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT id FROM fin_opening_batch
            WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND voucher_id = #{voucherId}
              AND subledger_sha256 IS NOT NULL AND deleted = 0
            LIMIT 1 FOR UPDATE
            """)
    Long lockOpeningSubledger(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                              @Param("voucherId") Long voucherId);

    /** 用当前读核对原期初是否已接入固定资产子账。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT id FROM fin_opening_batch
            WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND voucher_id = #{voucherId}
              AND fixed_asset_sha256 IS NOT NULL AND deleted = 0
            LIMIT 1 FOR UPDATE
            """)
    Long lockOpeningFixedAssets(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                                @Param("voucherId") Long voucherId);

    /** 检查切换日及以后是否已经发生非开账会计活动。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT EXISTS(SELECT 1 FROM fin_voucher
              WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND business_date >= #{date}
                AND status IN ('POSTED', 'REVERSED') AND deleted = 0
                AND NOT (business_date = #{date} AND source_domain = 'OPENING' AND (posting_type = 'OPENING_BALANCE'
                    OR (posting_type = 'REVERSAL' AND reversal_of IS NOT NULL))))
            """)
    boolean hasNormalCutoverPosting(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                                    @Param("date") LocalDate date);

    /** 记录冻结期起始后的期初及其调整水位。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT CONCAT(COUNT(*), ':', COALESCE(MAX(id), 0)) FROM fin_voucher
            WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND business_date >= #{date}
              AND status IN ('POSTED', 'REVERSED') AND deleted = 0
            """)
    String openingCutoverWatermark(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                                   @Param("date") LocalDate date);

    /** 工资计提绑定批准净额后，由工资链路决定更正。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT COUNT(*) FROM fin_payroll_handoff
            WHERE tenant_id = #{tenantId} AND voucher_id = #{voucherId} AND approved_net_amount IS NOT NULL
            """)
    long countPayrollAccrualWithApprovedNet(@Param("tenantId") Long tenantId, @Param("voucherId") Long voucherId);

    /** 已被贷项抵扣的原应付凭证保留账簿、账单和核销关系。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT settlement.id FROM fin_supplier_invoice invoice
            JOIN fin_supplier_credit_settlement settlement
              ON settlement.tenant_id = invoice.tenant_id AND settlement.ledger_id = invoice.ledger_id
              AND settlement.offset_invoice_id = invoice.id AND settlement.method = 'OFFSET'
            WHERE invoice.tenant_id = #{tenantId} AND invoice.ledger_id = #{ledgerId}
              AND invoice.voucher_id = #{voucherId} AND invoice.deleted = 0
            LIMIT 1 FOR UPDATE
            """)
    Long lockSupplierOffset(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                            @Param("voucherId") Long voucherId);

    /**
     * 记录期间冻结时的已过账凭证数和最大凭证 ID。
     *
     * @param tenantId 租户
     * @param ledgerId 账簿
     * @param periodId 期间
     * @return 数量和凭证 ID 组成的水位
     */
    @Select("""
            SELECT CONCAT(COUNT(*), ':', COALESCE(MAX(id), 0))
            FROM fin_voucher
            WHERE tenant_id = #{tenantId} AND ledger_id = #{ledgerId} AND period_id = #{periodId}
              AND status IN ('POSTED', 'REVERSED') AND deleted = 0
            """)
    String closingWatermark(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
                            @Param("periodId") Long periodId);
}
