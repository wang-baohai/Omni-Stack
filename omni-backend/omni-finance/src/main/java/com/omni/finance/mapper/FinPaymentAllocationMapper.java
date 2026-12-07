package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.dto.TaxReceiptDtos.OriginalPayment;
import com.omni.finance.entity.FinPaymentAllocation;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/** 付款分摊 Mapper。 */
public interface FinPaymentAllocationMapper extends BaseMapper<FinPaymentAllocation> {
    /** 核对当前账簿原应付上实际过账的付款分摊。 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT payment.id AS payment_id, payment.voucher_id, allocation.amount
            FROM fin_payment_allocation allocation
            JOIN fin_payment payment ON payment.tenant_id = allocation.tenant_id
              AND payment.id = allocation.payment_id AND payment.deleted = 0
            JOIN fin_voucher voucher ON voucher.tenant_id = payment.tenant_id AND voucher.id = payment.voucher_id
              AND voucher.ledger_id = payment.ledger_id AND voucher.currency_code = payment.currency_code
              AND voucher.posting_type = 'SUPPLIER_PAYMENT' AND voucher.status = 'POSTED' AND voucher.deleted = 0
            WHERE allocation.tenant_id = #{tenantId} AND allocation.ap_balance_id = #{balanceId}
              AND allocation.deleted = 0 AND payment.ledger_id = #{ledgerId} AND payment.invoice_id = #{invoiceId}
              AND payment.supplier_id = #{supplierId} AND payment.status = 'CONFIRMED'
              AND voucher.voucher_date <= #{throughDate}
            ORDER BY voucher.voucher_date, payment.id
            """)
    List<OriginalPayment> confirmedForCreditRecovery(@Param("tenantId") Long tenantId, @Param("ledgerId") Long ledgerId,
            @Param("invoiceId") Long invoiceId, @Param("supplierId") Long supplierId, @Param("balanceId") Long balanceId,
            @Param("throughDate") LocalDate throughDate);
}
