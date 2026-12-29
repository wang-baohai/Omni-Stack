package com.omni.pricing.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * WP-P05 算价引擎 v2、国内票面价开关、6 页签诊断器与异常队列 DTO/VO 集合。
 *
 * @author Omni-Stack Team
 */
public final class PricingCalcV2Dtos {

    private PricingCalcV2Dtos() {
    }

    /** 多航段输入 */
    @Data
    public static class LegInput {
        private Long segmentId;
        @NotBlank
        private String depAirportCode;
        @NotBlank
        private String arrAirportCode;
        private Integer distanceWeight = 1;
    }

    /** 算价引擎 v2 请求 */
    @Data
    public static class RateCalcV2Request {
        private String awbPrefix;
        private String awbNo;
        private Boolean focFlag = false;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @NotBlank
        private String origin;
        @NotBlank
        private String dest;
        private String carrierCode = "MU";
        private String flightNo;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        private String agentSixCode;
        private String vipCode;
        private String salesPolicyCode;
        private String productCode;
        private String cargoCode;
        private String parentCargoCode;
        /** 支持多特货逗号分隔（用于 ZDTH 特货就高分叉） */
        private String splCodes;
        private String uldType;
        private Integer uldCount = 0;
        private String densityCode;
        private Integer pieces = 1;
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal grossWeight;
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal volume;
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal chargeWeight;
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal addUpWeight;
        /** 结算目标币种（触发 30 天三跳汇率换算） */
        private String targetCurrency = "CNY";
        private String areaCode = "CN";
        /** TACT 佣金三条件参数：代理人手续费资格 Y/N 与毛手续费率（如 0.0500） */
        private String agentFeeType;
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal grossFeeRate;
        /** 国内票面价（开启票面开关时用于比较扣减） */
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal invoiceWeightCharge;
        private Boolean bxlFlag = false;
        private Boolean recordAbnormalOnFail = true;
        private Boolean persistLog = true;
        @Valid
        private List<LegInput> segments;
    }

    /** 算价引擎 v2 完整响应 */
    public record RateCalcV2Result(
            boolean hasValidRate,
            String traceId,
            String matchedRateType,
            Long matchedAgreementId,
            String matchedAgreementNo,
            String salesPolicyCode,
            String pricingMeth,
            String actualRateClass,
            String weightBreakCode,
            String billableWeight,
            String unitPrice,
            String freightCharge,
            String extraTotal,
            String commissionAmount,
            String totalCharge,
            String sourceCurrency,
            String targetCurrency,
            String exchangeRate,
            String convertedTotalCharge,
            boolean faceChargeAdjusted,
            List<PricingSpecialDtos.ExtraChargeItemVO> extraCharges,
            List<PricingDtos.SegmentCostInfo> costSegmentInfos,
            List<com.omni.pricing.domain.RateFilterLogger.TraceEntry> filterTraces,
            String message) {
    }

    /** 国内票面价开关状态 */
    public record FaceChargeSwitchVO(
            boolean enabled,
            String syncMode,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime updatedAt) {
    }

    /** 国内票面价扣减结果 */
    public record FaceChargeDeductionResult(
            boolean adjusted,
            BigDecimal adjustedMainCharge,
            BigDecimal adjustedUnitPrice,
            BigDecimal adjustedExchangeCharge,
            String note) {
    }

    /** 批量/单票重算请求（录运单号自动放宽批次日期必填） */
    @Data
    public static class BatchRecalcRequest {
        private String awbPrefix;
        private String awbNo;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate startDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate endDate;
        private List<RateCalcV2Request> items;
    }

    /** 批量重算结果 */
    public record BatchRecalcResult(
            int totalCount,
            int successCount,
            int abnormalCount,
            List<RateCalcV2Result> results) {
    }

    /** 异常手工消除请求 */
    @Data
    public static class AbnormalResolveRequest {
        @Pattern(regexp = "^(RESOLVED|IGNORED)$")
        private String status = "IGNORED";
        @Size(max = 500)
        private String resolveRemark;
    }
}
