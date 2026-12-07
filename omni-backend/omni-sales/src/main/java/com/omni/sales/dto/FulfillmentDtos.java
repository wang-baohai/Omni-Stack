package com.omni.sales.dto;

import com.omni.common.mqlog.posting.StockPostingProjection;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;

/**
 * 销售履约 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class FulfillmentDtos {

    private FulfillmentDtos() {
    }

    /** 预留命令。 */
    @Data
    public static class ReserveCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotNull @Positive private Long lineId;
        @NotNull @DecimalMin("0.000001") @Digits(integer = 13, fraction = 6)
        private BigDecimal quantity;
        @NotBlank @Size(max = 128) private String actionId;
    }

    /** 出库命令。 */
    @Data
    public static class DeliverCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotNull @Positive private Long lineId;
        @NotNull @DecimalMin("0.000001") @Digits(integer = 13, fraction = 6)
        private BigDecimal quantity;
        @NotBlank @Size(max = 128) private String actionId;
        @Positive private Long reservationId;
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "businessDate 格式为 yyyy-MM-dd")
        private String businessDate;
    }

    /** 销退命令。 */
    @Data
    public static class ReturnCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotNull @Positive private Long lineId;
        @NotNull @DecimalMin("0.000001") @Digits(integer = 13, fraction = 6)
        private BigDecimal quantity;
        @NotBlank @Size(max = 128) private String actionId;
        @NotBlank @Size(max = 128) private String deliverActionId;
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "businessDate 格式为 yyyy-MM-dd")
        private String businessDate;
    }

    /** 履约视图。 */
    @Data
    public static class FulfillmentView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long orderId;
        private Long orderLineId;
        private Long projectId;
        private String actionType;
        private String actionId;
        private String quantity;
        private String remainingQuantity;
        private String status;
        private Long inventoryRefId;
        private String originalActionId;
        private String unitCost;
        private String value;
        private List<StockPostingProjection.View> postingResults;
    }
}
