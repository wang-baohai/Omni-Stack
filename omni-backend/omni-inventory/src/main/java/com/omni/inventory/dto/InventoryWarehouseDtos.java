package com.omni.inventory.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 多仓调拨、批次与补货 DTO。
 *
 * @author Omni-Stack Team
 */
public final class InventoryWarehouseDtos {

    private InventoryWarehouseDtos() {
    }

    /** 在途调拨发出请求。 */
    @Data
    public static class TransferShipRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank private String fromWarehouseCode;
        @NotBlank private String toWarehouseCode;
        @NotBlank private String skuCode;
        @NotBlank private String quantity;
        @NotBlank @Size(max = 128) private String sourceActionId;
        @Size(max = 64) private String batchNo;
        private String businessDate;
    }

    /** 调拨视图。 */
    @Data
    public static class TransferView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String fromWarehouseCode;
        private String toWarehouseCode;
        private String skuCode;
        private String quantity;
        private String receivedQuantity;
        private String unitCost;
        private String value;
        private String sourceActionId;
        private String status;
    }

    /** 批次入库请求。 */
    @Data
    public static class BatchReceiveRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank private String warehouseCode;
        @NotBlank private String skuCode;
        @NotBlank @Size(max = 64) private String batchNo;
        @NotBlank private String quantity;
        @NotBlank private String unitCost;
        private LocalDate expiryDate;
        @Pattern(regexp = "AVAILABLE|QUARANTINED|EXPIRED")
        private String qualityStatus = "AVAILABLE";
        @NotBlank @Size(max = 128) private String sourceActionId;
        @Size(max = 64) private String sourceDocumentId;
        private String businessDate;
    }

    /** 批次视图。 */
    @Data
    public static class BatchView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String warehouseCode;
        private String skuCode;
        private String batchNo;
        private String quantity;
        private String value;
        private String expiryDate;
        private String qualityStatus;
        private String sourceActionId;
        private String sourceDocumentId;
        private String status;
        private String available;
    }

    /** 补货策略请求。 */
    @Data
    public static class PolicyRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank private String warehouseCode;
        @NotBlank private String skuCode;
        @NotNull @DecimalMin("0.000001") private BigDecimal reorderPoint;
        @NotNull @DecimalMin("0.000001") private BigDecimal targetQty;
        @NotNull @Min(0) private Integer leadDays;
    }

    /** 补货建议。 */
    @Data
    public static class ReplenishmentLine implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String warehouseCode;
        private String skuCode;
        private String availableQty;
        private String inTransitQty;
        private String reorderPoint;
        private String targetQty;
        private String suggestedQty;
        private Integer leadDays;
        private String status;
    }

    /** 补货建议集合。 */
    @Data
    public static class ReplenishmentView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String warehouseCode;
        private List<ReplenishmentLine> lines;
        private String generatedAt;
    }
}
