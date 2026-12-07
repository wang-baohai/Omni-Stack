package com.omni.inventory.dto;

import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 库存操作视图。
 *
 * @author Omni-Stack Team
 */
public final class InventoryOperationViews {

    private InventoryOperationViews() {
    }

    /** 预留视图。 */
    @Data
    @Builder
    public static class ReservationVO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String skuCode;
        private String quantity;
        private String remainingQuantity;
        private String status;
        private String sourceActionId;
    }

    /** 盘点视图。 */
    @Data
    @Builder
    public static class StocktakeVO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String warehouseCode;
        private String legalEntityCode;
        private String skuCode;
        private String batchNo;
        private String bookQty;
        private String actualQty;
        private String differenceQty;
        private String reason;
        private String sourceDocumentId;
        private String confirmationActionId;
        private String businessDate;
        private String confirmedAt;
        private Long confirmedByUserId;
        private String confirmedBy;
        private Long movementId;
        private String bookValue;
        private String unitCost;
        private String adjustmentValue;
        private String currencyCode;
    }

    /** 出库结果视图。 */
    @Data
    @Builder
    public static class IssueVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long movementId;
        private String skuCode;
        private String quantity;
        private String unitCost;
        private String value;
        private List<BatchAllocationVO> batchAllocations;
    }

    /** C-15 实际分摊。历史流水缺分摊时省略列表。 */
    public record BatchAllocationVO(Long allocationId, String kind, Long batchId, String batchNo,
                                    String batchSourceActionId, String quantity, String value,
                                    Long originalIssueAllocationId) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 客户销退视图。 */
    @Data
    @Builder
    public static class ReturnVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long movementId;
        private String skuCode;
        private String quantity;
        private String unitCost;
        private String value;
        private String originalIssueActionId;
        private List<BatchAllocationVO> batchAllocations;
    }

    /** 成品入库视图。 */
    @Data
    @Builder
    public static class ProductionReceiptVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long movementId;
        private String skuCode;
        private String quantity;
        private String unitCost;
        private String value;
        private String batchNo;
    }

    /** 调拨视图。 */
    @Data
    @Builder
    public static class TransferVO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String skuCode;
        private String quantity;
        private String unitCost;
        private String value;
        private String sourceActionId;
    }
}
