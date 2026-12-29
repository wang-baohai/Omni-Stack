package com.omni.pricing.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * WP-P04 TACT、特货倍率、杂费服务费、运单账前账后调整、指导价与 4 类算价规则 DTO/VO 集合。
 *
 * @author Omni-Stack Team
 */
public final class PricingSpecialDtos {

    private PricingSpecialDtos() {
    }

    // ==================== 1. TACT 公布运价 ====================

    @Data
    public static class TactRateSaveRequest {
        private Long agmId;
        @Pattern(regexp = "^(IATA|MANUAL)$")
        private String sourceType = "MANUAL";
        @NotBlank
        @Size(max = 16)
        private String period;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @NotBlank
        @Size(max = 16)
        private String origin;
        @NotBlank
        @Size(max = 16)
        private String dest;
        @Size(max = 16)
        private String carrierCode;
        @Size(max = 32)
        private String cargoCode;
        @Size(max = 32)
        private String parentCargoCode;
        @NotBlank
        @Pattern(regexp = "^(M|N|Q|C|S)$")
        private String rateClass;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal weightBreak;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal unitPrice;
        @Size(max = 8)
        private String currencyCode = "CNY";
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
    }

    /** TACT 计算命中结果（含回写 actualRateClass 与期次） */
    public record TactCalcResult(
            boolean matched,
            Long tactRateId,
            String sourceBucket,
            String period,
            String actualRateClass,
            String carrierCode,
            String cargoCode,
            String appliedWeightBreak,
            BigDecimal unitPrice,
            BigDecimal totalCharge,
            String currencyCode,
            String note) {
    }

    // ==================== 2. 特货 N/M 倍率 ====================

    @Data
    public static class SpecialCargoSaveRequest {
        @NotBlank
        @Size(max = 32)
        private String splCode;
        @NotBlank
        @Size(max = 128)
        private String splName;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @Size(max = 16)
        private String origin;
        @Size(max = 16)
        private String dest;
        @Size(max = 16)
        private String carrierCode;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal nMultiplier = new BigDecimal("1.5000");
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal mMultiplier = new BigDecimal("1.5000");
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal agentMOverride;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal minChargeFloor;
        @Size(max = 8)
        private String currencyCode = "CNY";
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
    }

    // ==================== 3. 杂费与服务费 ====================

    @Data
    public static class ExtraChargeSaveRequest {
        @NotBlank
        @Size(max = 16)
        private String extraCode;
        @NotBlank
        @Size(max = 128)
        private String extraName;
        @Pattern(regexp = "^(EXTRA|SERVICE|ADDITIONAL)$")
        private String chargeCategory = "EXTRA";
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @Size(max = 16)
        private String origin;
        @Size(max = 16)
        private String dest;
        @Size(max = 16)
        private String carrierCode;
        @Size(max = 32)
        private String splCode;
        @NotBlank
        @Pattern(regexp = "^(C|J|T|K|D)$")
        private String chargeUnit;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal unitPrice;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal minWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal minCharge;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxCharge;
        @Size(max = 8)
        private String currencyCode = "CNY";
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
    }

    /** 单项杂费计算明细 */
    public record ExtraChargeItemVO(
            String extraCode,
            String extraName,
            String chargeCategory,
            String chargeUnit,
            String quantity,
            String unitPrice,
            String amount,
            String currencyCode,
            String source) {
    }

    // ==================== 4. 运单级账前/账后/额外费用调整 ====================

    @Data
    public static class AwbAdjustExtraInput {
        @NotBlank
        @Size(max = 16)
        private String extraCode;
        @Pattern(regexp = "^(C|J|T|K|D)$")
        private String chargeUnit = "T";
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal amount;
        @Size(max = 8)
        private String currencyCode = "CNY";
        @Size(max = 255)
        private String remark;
    }

    @Data
    public static class AwbAdjustSaveRequest {
        @Size(max = 64)
        private String adjustNo;
        @NotBlank
        @Pattern(regexp = "^(ZQ|ZH|SPAZQ|SPAZH)$")
        private String adjustType;
        @NotBlank
        @Size(max = 8)
        private String awbPrefix;
        @NotBlank
        @Size(max = 16)
        private String awbNo;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @NotBlank
        @Size(max = 16)
        private String origin;
        @NotBlank
        @Size(max = 16)
        private String dest;
        @Size(max = 32)
        private String flightNo;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        @Size(max = 50)
        private String agentSixCode;
        @Min(0)
        @Max(1)
        private Integer isAllIn = 0;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal bulkyRate;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal adjustedUnitPrice;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal adjustedCharge;
        @Size(max = 8)
        private String currencyCode = "CNY";
        @NotBlank
        @Size(max = 500)
        private String reason;
        @Pattern(regexp = "^(DRAFT|APPROVED|PUBLISHED|REJECTED)$")
        private String status = "PUBLISHED";
        @Size(max = 500)
        private String remark;
        @Valid
        private List<AwbAdjustExtraInput> extras;
    }

    @Data
    public static class AwbAdditionalFeeSaveRequest {
        @Size(max = 64)
        private String feeNo;
        @NotBlank
        @Size(max = 8)
        private String awbPrefix;
        @NotBlank
        @Size(max = 16)
        private String awbNo;
        @NotBlank
        @Size(max = 16)
        private String extraCode;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal amount;
        @Size(max = 8)
        private String currencyCode = "CNY";
        @NotBlank
        @Size(max = 500)
        private String reason;
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
    }

    @Data
    public static class AdjustThresholdSaveRequest {
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @NotBlank
        @Size(max = 16)
        private String origin;
        @NotBlank
        @Size(max = 16)
        private String dest;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxDiscountPct;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal minUnitPrice;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxAdjustAmount;
        @Size(max = 8)
        private String currencyCode = "CNY";
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
    }

    // ==================== 5. 指导价与自动生成 ====================

    @Data
    public static class GuideRateSaveRequest {
        @Size(max = 64)
        private String guideNo;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @NotBlank
        @Size(max = 16)
        private String origin;
        @NotBlank
        @Size(max = 16)
        private String dest;
        @Size(max = 32)
        private String cargoType = "GEN";
        @NotBlank
        @Size(max = 32)
        private String breakCode;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal weightBreak;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal guidePrice;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal minGuidePrice;
        @Size(max = 8)
        private String currencyCode = "CNY";
        @NotBlank
        @Size(max = 32)
        private String periodCode;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @Pattern(regexp = "^(MANUAL|AUTO_GEN)$")
        private String sourceType = "MANUAL";
        @Pattern(regexp = "^(ACTIVE|EXPIRED|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
    }

    @Data
    public static class GuideGenConfigSaveRequest {
        @NotBlank
        @Size(max = 64)
        private String configCode;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @NotBlank
        @Size(max = 16)
        private String origin;
        @NotBlank
        @Size(max = 16)
        private String dest;
        @Size(max = 32)
        private String cargoType = "GEN";
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal quantilePct = new BigDecimal("0.5000");
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal floorRatio = new BigDecimal("0.8500");
        @Min(1)
        @Max(365)
        private Integer lookbackDays = 90;
        @Min(1)
        @Max(365)
        private Integer validityDays = 30;
        @Size(max = 8)
        private String currencyCode = "CNY";
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
    }

    /** 指导价自动生成结果回执 */
    public record GuideGenerateSummary(
            String periodCode,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate effectiveDate,
            int generatedCount,
            int closedPreviousCount) {
    }

    // ==================== 6. 4 类算价规则配置 ====================

    @Data
    public static class RuleMatchPrioritySaveRequest {
        @NotBlank
        @Size(max = 64)
        private String ruleCode;
        @NotBlank
        @Size(max = 128)
        private String ruleName;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @NotBlank
        @Size(max = 32)
        private String policyType;
        @NotNull
        @Min(1)
        @Max(20)
        private Integer priorityOrder;
        @Pattern(regexp = "^(AA|AC|CA|CC)$")
        private String agmRuleMode = "AA";
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
    }

    @Data
    public static class RuleBottomMatchSaveRequest {
        @NotBlank
        @Size(max = 64)
        private String ruleCode;
        @NotBlank
        @Size(max = 128)
        private String ruleName;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @NotBlank
        @Size(max = 50)
        private String salesPolicyCode;
        @Size(max = 255)
        private String exclusionAgmTypes;
        @Min(1)
        @Max(100)
        private Integer fallbackOrder = 10;
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
    }

    @Data
    public static class RuleTactExtraSaveRequest {
        @NotBlank
        @Size(max = 64)
        private String ruleCode;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @Size(max = 16)
        private String origin;
        @Size(max = 16)
        private String dest;
        @Size(max = 16)
        private String carrierCode;
        @NotBlank
        @Size(max = 255)
        private String excludedExtraCodes;
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
    }

    @Data
    public static class RuleLinkageSaveRequest {
        @NotBlank
        @Size(max = 64)
        private String ruleCode;
        @NotBlank
        @Size(max = 128)
        private String ruleName;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @NotBlank
        @Size(max = 16)
        private String mainOrigin;
        @NotBlank
        @Size(max = 16)
        private String mainDest;
        @NotBlank
        @Size(max = 16)
        private String addonOrigin;
        @NotBlank
        @Size(max = 16)
        private String addonDest;
        @Size(max = 32)
        private String linkageMode = "ADDON_BIND";
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal discountRate = BigDecimal.ONE;
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
    }
}
