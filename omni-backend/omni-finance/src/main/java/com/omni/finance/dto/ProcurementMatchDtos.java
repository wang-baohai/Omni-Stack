package com.omni.finance.dto;

import com.omni.common.core.finance.TaxConfigurationContracts;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/**
 * Procurement C-10 匹配上下文。
 *
 * @author Omni-Stack Team
 */
public final class ProcurementMatchDtos {

    private ProcurementMatchDtos() {
    }

    /** 采购订单匹配上下文。 */
    @Data
    public static class MatchContext implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long poId;
        private String poNo;
        private Long supplierId;
        private String currencyCode;
        private String legalEntityCode;
        private LocalDate openingDate;
        private String status;
        private List<MatchLine> lines;
    }

    /** 原退货及同一采购快照内的数量组成。 */
    public record ReturnMatchContext(String requestId, String returnNo, String status, Long receiptLineId,
                                     Long movementId, Long originalMovementId,
                                     String originalReceiptActionId, String quantity, String value,
                                     String legalEntityCode, String warehouseCode, String currencyCode,
                                     MatchLine line) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 采购订单行匹配数量。 */
    @Data
    public static class MatchLine implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long poLineId;
        private Long projectId;
        private TaxConfigurationContracts.Snapshot taxSnapshot;
        private Integer lineNo;
        private String materialCode;
        private String unit;
        private String unitPrice;
        private String orderedQty;
        private String receivedQty;
        private String returnedQty;
        private String requestedReturnQty;
        private String replacementReturnedQty;
        private String remainingQty;
        private String invoiceEligibleQty;
    }
}
