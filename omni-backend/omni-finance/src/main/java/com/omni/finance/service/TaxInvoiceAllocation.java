package com.omni.finance.service;

import com.omni.finance.dto.TaxReceiptDtos;

import java.math.BigDecimal;
import java.util.List;

/** 已核对外部票据在单个来源订单上的子账入账数据。 */
public record TaxInvoiceAllocation(Long receiptId, TaxReceiptDtos.Import receipt, Long orderId,
                                   List<TaxReceiptDtos.Line> lines, String operator) {
    /** 与外部票号分开，标识票据在原订单上的唯一内部账单。 */
    public String invoiceNo() {
        return "EXT-" + receiptId + "-" + orderId;
    }

    /** 供子账匹配和幂等防护使用的来源动作。 */
    public String actionKey() {
        return "TAX_RECEIPT:" + receiptId + ":" + orderId;
    }

    /** 该订单适用含税往来金额。净额继续在原单据行和匹配额度上核对。 */
    public BigDecimal gross() {
        return lines.stream().map(line -> new BigDecimal(line.grossAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
