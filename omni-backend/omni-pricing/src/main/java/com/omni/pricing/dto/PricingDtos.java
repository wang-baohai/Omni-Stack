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
import java.util.Map;

/**
 * 产品、运价、协议考核量、112 票证与航班成本 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class PricingDtos {

    private PricingDtos() {
    }

    /** 产品保存请求 */
    @Data
    public static class ProductSaveRequest {
        @NotBlank
        @Size(max = 50)
        private String productCode;
        @NotBlank
        @Size(max = 120)
        private String productName;
        @Size(max = 120)
        private String productNameEn;
        private String allowedVoyageFlightsJson;
        @Size(max = 500)
        private String allowedSplCodes;
        @Size(max = 500)
        private String allowedCommodities;
        @Pattern(regexp = "^(ONLINE|OFFLINE)$")
        private String status = "ONLINE";
    }

    /** 产品准入校验请求 */
    @Data
    public static class ProductValidateRequest {
        private Long tenantId;
        @NotBlank
        private String productCode;
        private String commodityCode;
        private String sphcd;
        private List<String> voyageFlights;
    }

    /** 产品准入校验结果 */
    public record ProductValidateResult(boolean valid, String productCode, String message) {
    }

    /** 销售政策保存请求 */
    @Data
    public static class SalesPolicySaveRequest {
        @NotBlank
        @Size(max = 50)
        private String salesPolicyCode;
        @NotBlank
        @Size(max = 120)
        private String salesPolicyName;
        @Size(max = 120)
        private String salesPolicyNameEn;
        @Pattern(regexp = "^(Standard|Contract)$")
        private String policyType = "Standard";
        @Pattern(regexp = "^(112|SPA)$")
        private String applyType = "112";
        private Integer requireLimitFlag = 0;
        @Pattern(regexp = "^(NORMAL|DISABLED)$")
        private String status = "NORMAL";
    }

    /** 销售政策视图 */
    public record SalesPolicyVO(
            Long id,
            String salesPolicyCode,
            String salesPolicyName,
            String salesPolicyNameEn,
            String policyType,
            String applyType,
            Integer requireLimitFlag,
            String status) {
    }

    /** 阶梯运价保存请求 */
    @Data
    public static class RateTariffSaveRequest {
        @NotBlank
        @Size(max = 64)
        private String tariffCode;
        @NotBlank
        @Size(max = 50)
        private String salesPolicyCode;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String origin;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String dest;
        @Size(max = 50)
        private String agentSixCode;
        @Size(max = 50)
        private String vipCode;
        @Size(max = 50)
        private String productCode;
        @Size(max = 32)
        private String commodityCode;
        @Size(max = 32)
        private String splCode;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di;
        @NotBlank
        @Pattern(regexp = "^(M|N|Q45|Q100|Q300|Q500|Q1000)$")
        private String weightBreakCode;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal minWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxWeight;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal unitPrice;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal minCharge;
        @Size(max = 8)
        private String currencyCode = "CNY";
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @Pattern(regexp = "^(NORMAL|DISABLED)$")
        private String status = "NORMAL";
    }

    /** 运价试算航段权重项 */
    @Data
    public static class SegmentShareInput {
        private Long segmentId;
        @NotBlank
        private String depAirportCode;
        @NotBlank
        private String arrAirportCode;
        private Integer distanceWeight = 1;
    }

    /** 运价匹配与试算请求 */
    @Data
    public static class RateCalcQuery {
        private Long tenantId;
        @NotBlank
        private String origin;
        @NotBlank
        private String dest;
        private String salesPolicyCode;
        private String agentSixCode;
        private String vipCode;
        private String productCode;
        private String commodityCode;
        private String splCode;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal grossWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal volume;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal chargeWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal addUpWeight;
        @Valid
        private List<SegmentShareInput> segments;
    }

    /** 航段费用分摊结果 */
    public record SegmentCostInfo(
            Long segmentId,
            String depAirportCode,
            String arrAirportCode,
            String shareRate,
            String segmentPrice,
            String segmentFee) {
    }

    /** 运价试算结果（向后兼容 v1 全部 10 个字段，扩展 v2 杂费/佣金/汇率/追踪号字段） */
    public record RateCalcResult(
            boolean hasValidRate,
            String tariffCode,
            String salesPolicyCode,
            String weightBreakCode,
            String billableWeight,
            String unitPrice,
            String totalCharge,
            String currencyCode,
            List<SegmentCostInfo> costSegmentInfos,
            String message,
            String matchedRateType,
            String freightCharge,
            String extraTotal,
            List<PricingSpecialDtos.ExtraChargeItemVO> extraCharges,
            String commissionAmount,
            String exchangeRate,
            String calcTraceId,
            Boolean faceChargeAdjusted) {

        /** 兼容 v1 10 参构造器 */
        public RateCalcResult(
                boolean hasValidRate,
                String tariffCode,
                String salesPolicyCode,
                String weightBreakCode,
                String billableWeight,
                String unitPrice,
                String totalCharge,
                String currencyCode,
                List<SegmentCostInfo> costSegmentInfos,
                String message) {
            this(hasValidRate, tariffCode, salesPolicyCode, weightBreakCode, billableWeight,
                    unitPrice, totalCharge, currencyCode, costSegmentInfos, message,
                    hasValidRate ? "LEGACY_TARIFF" : null, totalCharge, "0.00", List.of(),
                    "0.00", "1.000000", null, false);
        }
    }

    /** 可售政策匹配请求 */
    @Data
    public static class SalesPolicyMatchQuery {
        private Long tenantId;
        @NotBlank
        private String origin;
        @NotBlank
        private String dest;
        private String agentSixCode;
        private String vipCode;
        private String productCode;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
    }

    /** 112 票证池号段保存请求 */
    @Data
    public static class AwbStockRangeSaveRequest {
        @NotBlank
        @Pattern(regexp = "^[0-9]{3}$")
        private String awbPrefix = "112";
        @NotNull
        @Min(0)
        @Max(9999999)
        private Integer ticketFrom;
        @NotNull
        @Min(0)
        @Max(9999999)
        private Integer ticketTo;
        @NotBlank
        @Size(max = 50)
        private String agentSixCode;
        @Size(max = 50)
        private String iataCode;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di;
        @Pattern(regexp = "^(ACTIVE|FROZEN)$")
        private String status = "ACTIVE";
    }

    /** 112 票证校验请求 */
    @Data
    public static class AwbValidateRequest {
        private Long tenantId;
        @NotBlank
        private String awbPrefix;
        @NotBlank
        private String awbNo;
        @NotBlank
        private String agentSixCode;
        private String iataCode;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di;
    }

    /** 112 票证校验结果 */
    public record AwbValidateResult(boolean valid, String awbPrefix, String awbNo, String ownerAgentSixCode, String message) {
    }

    /** 协议考核量保存请求 */
    @Data
    public static class AgreementQuotaSaveRequest {
        @NotBlank
        @Size(max = 64)
        private String agreementNo;
        @NotBlank
        @Size(max = 50)
        private String agentSixCode;
        @Size(max = 50)
        private String vipCode;
        @NotBlank
        @Size(max = 50)
        private String salesPolicyCode;
        @NotBlank
        @Size(max = 100)
        private String origin;
        @NotBlank
        @Size(max = 500)
        private String dest;
        @Size(max = 100)
        private String transAirports;
        @Size(max = 100)
        private String flightNo;
        @Size(max = 100)
        private String commodityCode;
        @Size(max = 100)
        private String splCode;
        @Pattern(regexp = "^(WEEK|HALFMON|WHOLEMON)$")
        private String periodType = "WHOLEMON";
        @Pattern(regexp = "^(01|03)$")
        private String checkType = "03";
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate checkDate;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal agreedWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal dailyPlannedWeight;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @Pattern(regexp = "^(ACTIVE|CLOSED)$")
        private String status = "ACTIVE";
    }

    /** 协议考核量查询请求 */
    @Data
    public static class AgreementQuotaCheckQuery {
        private Long tenantId;
        @NotBlank
        private String agentSixCode;
        @NotBlank
        private String salesPolicyCode;
        @NotBlank
        private String origin;
        @NotBlank
        private String dest;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        private String flightNo;
        private String commodityCode;
        private String splCode;
    }

    /** 协议考核量查询结果 */
    public record AgreementQuotaVO(
            Long id,
            String agreementNo,
            String agentSixCode,
            String salesPolicyCode,
            String periodType,
            String checkType,
            String agreedWeight,
            String completedWeight,
            String remainingPeriodWeight,
            String dailyPlannedWeight,
            String dailyActualWeight,
            String remainingDailyWeight) {
    }

    /** 航班成本保存请求 */
    @Data
    public static class FlightCostSaveRequest {
        @NotBlank
        @Size(min = 2, max = 2)
        private String carrierCode;
        @NotBlank
        @Size(min = 1, max = 5)
        private String flightNo;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @Size(max = 32)
        private String actype;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal quotaFlightChargeT1;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal chargeSubtotal;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal varCostSubtotal;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal profitSubtotal;
    }

    /** 航班成本视图（批舱边贡保留 1 位小数字符串） */
    public record FlightCostVO(
            Long id,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String depAirportCode,
            String actype,
            String chargeSubtotalDisplay,
            String varCostSubtotal,
            String profitSubtotal) {
    }

    /** 航班成本分页列表视图（同时返回编辑所需的 4 位精度字段与 1 位展示字段） */
    public record FlightCostItemVO(
            Long id,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String depAirportCode,
            String actype,
            String quotaFlightChargeT1,
            String chargeSubtotal,
            String chargeSubtotalDisplay,
            String varCostSubtotal,
            String profitSubtotal) {
    }

    /** 订舱领域事件消息载荷（供协议考核量核销消费） */
    @Data
    public static class BookingQuotaEventPayload {
        private String eventId;
        private String eventType;
        private Long tenantId;
        private String agentSixCode;
        private String salesPolicyCode;
        private String origin;
        private String dest;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        private String flightNo;
        private String commodityCode;
        private String splCode;
        /** 正数表示 SS 确认扣减（增加已完成量），负数表示 SS->UU/NN 或删除回退 */
        private BigDecimal deltaWeight;
    }

    /** 运价概览视图 */
    public record PricingOverviewVO(
            long onlineProductCount,
            long activePolicyCount,
            long activeTariffCount,
            long activeQuotaCount,
            long activeAwbRangeCount,
            long flightCostCount,
            Map<String, Long> policyCountByApplyType) {
    }
}
