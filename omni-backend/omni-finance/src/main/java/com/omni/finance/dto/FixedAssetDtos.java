package com.omni.finance.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 固定资产 DTO。
 *
 * @author Omni-Stack Team
 */
public final class FixedAssetDtos {

    private FixedAssetDtos() {
    }

    /** 资本化命令。 */
    @Data
    public static class CapitalizeCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String sourceActionId;
        @Pattern(regexp = "DIRECT|INVENTORY|OPENING") private String sourceType = "DIRECT";
        @Positive private Long assetRefId;
        @NotBlank @Size(max = 64) private String assetNo;
        @NotBlank @Size(max = 200) private String assetName;
        @Size(max = 64) private String categoryCode;
        @NotNull @DecimalMin("0.01") private BigDecimal originalCost;
        @DecimalMin("0.00") private BigDecimal residualValue = BigDecimal.ZERO;
        @NotNull @Positive private Integer usefulLifeMonths;
        @NotNull private LocalDate startDate;
        @Size(max = 32) private String creditAccountCode = "1002";
    }

    /** 折旧过账命令。 */
    @Data
    public static class DepreciationCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 7) private String periodCode;
    }

    /** 处置命令。 */
    @Data
    public static class DisposalCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String disposalActionId;
        @NotNull @Positive private Long fixedAssetId;
        @NotNull @DecimalMin("0.00") private BigDecimal proceeds;
        @Size(max = 32) private String proceedsAccountCode = "1002";
        @NotNull private LocalDate disposalDate;
        @Size(max = 500) private String reason;
    }

    /** 盘点缺失核销命令。 */
    @Data
    public static class WriteOffCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String sourceActionId;
        @NotNull @Positive private Long assetRefId;
        @Size(max = 500) private String reason;
    }

    /** 固定资产视图。 */
    @Data
    public static class AssetView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long assetRefId;
        private String assetNo;
        private String assetName;
        private String categoryCode;
        private String originalCost;
        private String residualValue;
        private Integer usefulLifeMonths;
        private String startDate;
        private String accumulatedDepreciation;
        private String netValue;
        private String sourceType;
        private String sourceActionId;
        private String capitalizedDate;
        private String openingDate;
        private Long voucherId;
        private String status;
    }

    /** 折旧计划视图。 */
    @Data
    public static class PlanView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long fixedAssetId;
        private String assetNo;
        private String periodCode;
        private String amount;
        private String status;
        private Long voucherId;
        private String actionKey;
    }

    /** 折旧过账结果。 */
    @Data
    public static class DepreciationResult implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String periodCode;
        private int posted;
        private String totalAmount;
        private List<PlanView> plans;
    }

    /** 处置视图。 */
    @Data
    public static class DisposalView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long fixedAssetId;
        private String disposalActionId;
        private String proceeds;
        private String netBookValue;
        private String gainLoss;
        private Long voucherId;
        private String status;
        private String disposalDate;
    }

    /** 资产对账视图。 */
    @Data
    public static class AssetReconciliation implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String ledgerCode;
        private String glOriginalCost;
        private String subledgerOriginalCost;
        private String glAccumulatedDepreciation;
        private String subledgerAccumulatedDepreciation;
        private boolean balanced;
    }
}
