package com.omni.finance.dto;

import java.time.LocalDate;

/** 盘点待处理记录，数量和金额以十进制字符串传输。 */
public record StocktakeAccountingView(Long id, Long stocktakeId, Long movementId, Long voucherId,
                                    String warehouseCode, String skuCode, String batchNo,
                                    String sourceDocumentId, String sourceActionId, String legalEntityCode,
                                    LocalDate businessDate, String periodCode, String direction,
                                    String bookQty, String actualQty, String reason,
                                    Long confirmedByUserId, String confirmedBy, String confirmedAt,
                                    String inventoryAccountCode, String pendingAccountCode,
                                    String ruleVersion, String approvalRef, String currencyCode,
                                    String amount, String pendingAmount, String status, Integer version,
                                    Long resolutionId, Long resolutionVoucherId, LocalDate resolutionDate) {
}
