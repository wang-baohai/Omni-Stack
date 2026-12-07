package com.omni.inventory.dto;

import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 库存视图 DTO。
 *
 * @author Omni-Stack Team
 */
public final class InventoryViews {

    private InventoryViews() {
    }

    /** 库存移动视图。 */
    @Data
    @Builder
    public static class MovementVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String movementType;
        private String skuCode;
        private String quantity;
        private String status;
        private String sourceActionId;
        private String sourceLineId;
        private String businessDate;
    }

    /** 库存余额视图。 */
    @Data
    @Builder
    public static class BalanceVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private String warehouseCode;
        private String skuCode;
        private String pendingQty;
        private String availableQty;
        private String rejectedQty;
        private String value;
        private String reservedQty;
        private String avgCost;
    }

    /** 收货行仓储状态。 */
    @Data
    @Builder
    public static class ReceiptStatusVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long goodsReceiptLineId;
        private List<MovementVO> movements;
    }

    /** 库存估值（C-11）。 */
    @Data
    @Builder
    public static class ValuationVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private String warehouseCode;
        private String legalEntityCode;
        private String asOfDate;
        private String totalQty;
        private String pendingQty;
        private String totalValue;
        private String basis;
        private String effectiveAsOfDate;
        private Boolean valuationComplete;
        private List<String> incompleteSkuCodes;
        private List<BalanceVO> lines;
    }
}
