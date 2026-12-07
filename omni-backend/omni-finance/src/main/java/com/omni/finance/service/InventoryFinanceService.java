package com.omni.finance.service;

import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.TaxReceiptDtos;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinTaxReceipt;

import java.util.Map;

/**
 * 库存事件到财务过账的消费者服务。
 *
 * @author Omni-Stack Team
 */
public interface InventoryFinanceService {

    /**
     * 消费 C-04 库存移动事件。
     *
     * @param event 事件信封
     */
    void handleStockMovement(Map<String, Object> event);

    /**
     * 消费 C-14 采购退货结果事件。
     *
     * @param event 事件信封
     */
    void handleSupplierReturn(Map<String, Object> event);

    /** 在授权红字过账事务内接续唯一的库存退货收件。 */
    SupplierReturnPosted postSupplierReturnCredit(FinLedger ledger, FinTaxReceipt row, TaxReceiptDtos.Import red,
                                                 TaxReceiptDtos.CreditRecoveryDecision recovery);

    /** 采购贷项凭证及其冻结批准依据。 */
    record SupplierReturnPosted(LedgerDtos.VoucherView voucher, String approvalRef) {
    }

    /**
     * 通过原始收件重试库存过账异常，其他来源沿用原过账请求重试。
     *
     * @param tenantId 当前租户
     * @param exceptionId 异常记录 ID
     * @return 已过账凭证
     */
    LedgerDtos.VoucherView retryException(Long tenantId, Long exceptionId);
}
