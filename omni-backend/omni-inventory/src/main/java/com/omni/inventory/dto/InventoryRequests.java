package com.omni.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 库存操作请求。
 *
 * @author Omni-Stack Team
 */
public final class InventoryRequests {

    private InventoryRequests() {
    }

    /** 预留请求。 */
    @Data
    public static class ReserveRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank private String warehouseCode;
        @NotBlank private String skuCode;
        @NotBlank private String quantity;
        @NotBlank @Size(max = 128) private String sourceActionId;
        private String businessDate;
    }

    /** 出库请求。 */
    @Data
    public static class IssueRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank private String warehouseCode;
        @NotBlank private String skuCode;
        @NotBlank private String quantity;
        @NotBlank @Size(max = 128) private String sourceActionId;
        private String sourceDocumentId;
        private Long reservationId;
        private String businessDate;
        @Size(max = 64) private String batchNo;
    }

    /** 盘点请求。 */
    @Data
    public static class StocktakeRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 64) private String warehouseCode;
        @NotBlank @Size(max = 64) private String skuCode;
        @Size(max = 64) private String batchNo;
        @NotBlank private String actualQty;
        @NotBlank @Size(max = 200) private String reason;
        @NotBlank @Size(max = 64) private String sourceDocumentId;
        @Size(max = 128) private String confirmationActionId;
        private String businessDate;
    }

    /** 调拨请求。 */
    @Data
    public static class TransferRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank private String fromWarehouseCode;
        @NotBlank private String toWarehouseCode;
        @NotBlank private String skuCode;
        @NotBlank private String quantity;
        @NotBlank @Size(max = 128) private String sourceActionId;
        private String businessDate;
    }

    /** 生产领料请求（C-15）。 */
    @Data
    public static class ProductionIssueRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank private String warehouseCode;
        @NotBlank private String skuCode;
        @NotBlank private String quantity;
        @NotBlank @Size(max = 128) private String sourceActionId;
        private String sourceDocumentId;
        @Size(max = 64) private String batchNo;
        private String businessDate;
    }

    /** 生产退料请求（C-15）。 */
    @Data
    public static class ProductionReturnRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank private String warehouseCode;
        @NotBlank private String skuCode;
        @NotBlank private String quantity;
        @NotBlank @Size(max = 128) private String sourceActionId;
        @NotBlank @Size(max = 128) private String originalIssueActionId;
        private String sourceDocumentId;
        @Size(max = 64) private String batchNo;
        private String businessDate;
    }

    /** 生产完工入库请求（C-16）。 */
    @Data
    public static class ProductionReceiptRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank private String warehouseCode;
        @NotBlank private String skuCode;
        @NotBlank private String quantity;
        @NotBlank private String unitCost;
        /** 新版制造成本分配冻结的本位币总额。 */
        @Pattern(regexp = "[0-9]{1,17}(?:\\.[0-9]{1,2})?") private String approvedValue;
        @NotBlank @Size(max = 64) private String batchNo;
        @NotBlank @Size(max = 128) private String sourceActionId;
        private String sourceDocumentId;
        private String businessDate;
    }

    /** 客户销退请求。 */
    @Data
    public static class CustomerReturnRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank private String warehouseCode;
        @NotBlank private String skuCode;
        @NotBlank private String quantity;
        @NotBlank @Size(max = 128) private String sourceActionId;
        @NotBlank @Size(max = 128) private String originalIssueActionId;
        private String sourceDocumentId;
        private String businessDate;
    }
}
