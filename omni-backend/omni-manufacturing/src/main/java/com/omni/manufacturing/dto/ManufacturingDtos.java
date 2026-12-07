package com.omni.manufacturing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 制造工程数据 DTO。
 *
 * @author Omni-Stack Team
 */
public final class ManufacturingDtos {

    private ManufacturingDtos() {
    }

    /** 工作中心创建请求。 */
    @Data
    public static class WorkCenterCreateRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 64) private String legalEntityCode;
        @NotBlank @Size(max = 64) private String workCenterCode;
        @NotBlank @Size(max = 200) private String workCenterName;
        @NotNull @DecimalMin("0.000001") private BigDecimal capacityPerDay;
    }

    /** 工作中心视图。 */
    @Data
    public static class WorkCenterView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String legalEntityCode;
        private String workCenterCode;
        private String workCenterName;
        private String capacityPerDay;
        private String status;
    }

    /** BOM 创建请求。 */
    @Data
    public static class BomCreateRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String requestId;
        @NotBlank @Size(max = 64) private String legalEntityCode;
        @NotNull @Positive private Long productSkuId;
        @NotNull @Positive private Integer versionNo;
        @NotNull @DecimalMin("0.000001") private BigDecimal outputQty;
        @NotBlank @Size(max = 32) private String unit;
        @NotNull private LocalDate effectiveFrom;
        private LocalDate effectiveTo;
        @NotEmpty @Size(max = 200) private List<@Valid BomLineInput> lines;
        @Valid @Size(max = 100) private List<OperationInput> operations;
    }

    /** BOM 组成件输入。 */
    @Data
    public static class BomLineInput implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotNull @Positive private Long componentSkuId;
        @NotNull @DecimalMin("0.000001") private BigDecimal quantity;
        @DecimalMin("0") @DecimalMax("0.999999") private BigDecimal lossRate = BigDecimal.ZERO;
        @NotBlank @Size(max = 32) private String unit;
    }

    /** 工艺工序输入。 */
    @Data
    public static class OperationInput implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotNull @Min(1) private Integer operationNo;
        @NotBlank @Size(max = 200) private String operationName;
        @NotNull @Positive private Long workCenterId;
        @DecimalMin("0") private BigDecimal setupMinutes = BigDecimal.ZERO;
        @DecimalMin("0") private BigDecimal runMinutesPerUnit = BigDecimal.ZERO;
    }

    /** BOM 视图。 */
    @Data
    public static class BomView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String bomNo;
        private String legalEntityCode;
        private Long productSkuId;
        private String productSkuCode;
        private String productSkuName;
        private Integer versionNo;
        private String outputQty;
        private String unit;
        private String effectiveFrom;
        private String effectiveTo;
        private String status;
        private String publishedTime;
        private List<BomLineView> lines;
        private List<OperationView> operations;
    }

    /** BOM 组成件视图。 */
    @Data
    public static class BomLineView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Integer lineNo;
        private Long componentSkuId;
        private String componentSkuCode;
        private String componentSkuName;
        private String quantity;
        private String lossRate;
        private String unit;
    }

    /** 工艺工序视图。 */
    @Data
    public static class OperationView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Integer operationNo;
        private String operationName;
        private Long workCenterId;
        private String setupMinutes;
        private String runMinutesPerUnit;
    }

    /** BOM 发布请求。 */
    @Data
    public static class PublishRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String actionId;
    }

    /** BOM 展开行。 */
    @Data
    public static class ExpansionLine implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Integer level;
        private String path;
        private Long bomVersionId;
        private Long parentSkuId;
        private Long skuId;
        private String skuCode;
        private String skuName;
        private String requiredQty;
        private String unit;
        private String effectiveFrom;
        private String effectiveTo;
    }

    /** BOM 展开结果。 */
    @Data
    public static class ExpansionView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long productSkuId;
        private String businessDate;
        private String requestedQty;
        private List<ExpansionLine> lines;
    }

    /** 物料计划运行请求。 */
    @Data
    public static class PlanRunRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String requestId;
        @NotBlank @Size(max = 64) private String legalEntityCode;
        @NotBlank @Size(max = 64) private String warehouseCode;
        @NotNull private LocalDate demandFrom;
        @NotNull private LocalDate demandTo;
    }

    /** 计划确认请求。 */
    @Data
    public static class PlanConfirmRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String actionId;
    }

    /** 计划建议行。 */
    @Data
    public static class PlanLineView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Integer lineNo;
        private String suggestionType;
        private Long skuId;
        private String skuCode;
        private String skuName;
        private String demandQty;
        private String availableQty;
        private String inTransitQty;
        private String shortageQty;
        private String suggestedQty;
        private String dueDate;
        private String status;
        private String confirmedActionId;
    }

    /** 物料计划视图。 */
    @Data
    public static class PlanView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String runNo;
        private String requestId;
        private String demandFrom;
        private String demandTo;
        private String status;
        private String inputWatermark;
        private List<PlanLineView> lines;
        private List<String> unmappedSupplyWarnings = List.of();
    }
}
