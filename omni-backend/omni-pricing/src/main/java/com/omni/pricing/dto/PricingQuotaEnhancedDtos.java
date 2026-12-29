package com.omni.pricing.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * WP-P06 考核量多周期三口径、三调整池、空舱违约金与 EQ 合并导出 DTO/VO 集合。
 *
 * @author Omni-Stack Team
 */
public final class PricingQuotaEnhancedDtos {

    private PricingQuotaEnhancedDtos() {
    }

    @Data
    public static class PeriodItemSaveRequest {
        @NotNull
        private Long quotaId;
        @NotBlank
        @Size(max = 32)
        private String periodCode;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate periodStart;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate periodEnd;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal plannedWeight;
        private Integer plannedUldCount = 0;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal marketCompletedWeight = BigDecimal.ZERO;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal financeCompletedWeight = BigDecimal.ZERO;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal bookingCompletedWeight = BigDecimal.ZERO;
        private Integer completedUldCount = 0;
    }

    @Data
    public static class QuotaAwbUsageInput {
        @NotNull
        private Long quotaId;
        private Long periodItemId;
        @NotBlank
        private String fltId;
        @NotBlank
        private String flightNo;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        @NotBlank
        private String policyType;
        @NotBlank
        private String awbPrefix;
        @NotBlank
        private String awbNo;
        private Integer blnUld = 0;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal blnPivotWeight = BigDecimal.ZERO;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal blnWeightDiff = BigDecimal.ZERO;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal actualWeight;
        @Min(0)
        @Max(1)
        private Integer isIata = 0;
        @NotBlank
        private String segmentStatus = "SS";
        private String sourceEventId;
    }

    @Data
    public static class QuotaAdjustRequest {
        @NotNull
        private Long quotaId;
        @NotBlank
        @Pattern(regexp = "^(TOTAL|FLIGHT_DYNAMIC)$")
        private String adjustScope = "TOTAL";
        private String fltId;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal deltaWeight;
        private Integer deltaUldCount = 0;
        @NotBlank
        @Size(max = 500)
        private String reason;
    }

    @Data
    public static class QuotaReliefSaveRequest {
        @NotNull
        private Long quotaId;
        @NotBlank
        @Pattern(regexp = "^(DELAY|REDUCTION|WRONG_ACCOUNT)$")
        private String reliefType;
        private String awbNo;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal reliefWeight = BigDecimal.ZERO;
        private Integer extendDays = 0;
        @NotBlank
        @Size(max = 500)
        private String reason;
    }

    @Data
    public static class ReliefBatchActionRequest {
        @NotEmpty
        private List<Long> ids;
        @Pattern(regexp = "^(SUBMIT|APPROVE|REJECT)$")
        private String action = "APPROVE";
    }

    @Data
    public static class PenaltyRuleSaveRequest {
        @NotBlank
        @Size(max = 64)
        private String ruleCode;
        @NotBlank
        @Size(max = 128)
        private String ruleName;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        private String origin;
        private String dest;
        private String salesPolicyCode;
        @NotBlank
        @Pattern(regexp = "^(FIXED_UNIT|REF_PRICE_PCT)$")
        private String calcMode = "FIXED_UNIT";
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal fixedUnitPrice;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal refPricePct;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal graceThresholdPct = new BigDecimal("0.9000");
        private String currencyCode = "CNY";
        private String status = "ACTIVE";
        private String remark;
    }

    @Data
    public static class PenaltyGenerateRequest {
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate startDate;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate endDate;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal defaultReferenceUnitPrice = new BigDecimal("20.0000");
    }

    /** EQ 合并清单行视图（按 fltId 合并，剔除 IATA 参与 Pivot，同班闭口/开口/优选共显） */
    public record EqMergedRowVO(
            String fltId,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            List<String> policyTypes,
            int awbCount,
            int totalBlnUld,
            String mergedBlnPivotWeight,
            String mergedBlnWeightDiff,
            String totalActualWeight,
            List<String> awbNumbers) {
    }
}
