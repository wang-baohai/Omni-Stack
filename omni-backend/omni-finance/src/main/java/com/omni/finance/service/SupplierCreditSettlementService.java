package com.omni.finance.service;

import com.omni.finance.dto.TaxReceiptDtos;

/** 按获批的银行退款或应付抵扣关闭采购贷项待收。 */
public interface SupplierCreditSettlementService {
    /** 从同账簿的实际入账回单确认退款并过账。 */
    TaxReceiptDtos.CreditSettlement refund(Long creditId, TaxReceiptDtos.RefundSettlement command);

    /** 按已生效结算依据冲减同一供应商的未清应付。 */
    TaxReceiptDtos.CreditSettlement offset(Long creditId, TaxReceiptDtos.OffsetSettlement command);
}
