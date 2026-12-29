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
import java.time.LocalDateTime;
import java.util.List;

/**
 * WP-P02 运价主数据与计费参数底座 DTO/VO 集合。
 *
 * @author Omni-Stack Team
 */
public final class PricingMasterDataDtos {

    private PricingMasterDataDtos() {
    }

    /** 分组成员保存项 */
    @Data
    public static class GroupMemberInput {
        @NotBlank
        @Size(max = 64)
        private String memberCode;
        @Size(max = 128)
        private String memberName;
        @Pattern(regexp = "^(INCLUDE|EXCLUDE)$")
        private String memberMode = "INCLUDE";
        private Integer sortOrder = 0;
    }

    /** 分组保存请求 */
    @Data
    public static class GroupSaveRequest {
        @NotBlank
        @Pattern(regexp = "^(AIRPORT|CARGO|AGENT|FLIGHT|ULD|COUNTRY|REGION)$")
        private String groupType;
        @NotBlank
        @Size(max = 64)
        private String groupCode;
        @NotBlank
        @Size(max = 128)
        private String groupName;
        @Pattern(regexp = "^(INCLUDE|EXCLUDE)$")
        private String matchMode = "INCLUDE";
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
        @Valid
        private List<GroupMemberInput> members;
    }

    /** 分组成员视图 */
    public record GroupMemberVO(
            Long id,
            Long groupId,
            String memberCode,
            String memberName,
            String memberMode,
            Integer sortOrder) {
    }

    /** 分组详情视图（含成员列表） */
    public record GroupDetailVO(
            Long id,
            String groupType,
            String groupCode,
            String groupName,
            String matchMode,
            Integer refCount,
            String status,
            String remark,
            List<GroupMemberVO> members) {
    }

    /** 重量等级分界点输入项 */
    @Data
    public static class WeightLevelItemInput {
        @NotBlank
        @Size(max = 32)
        private String breakCode;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal minWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxWeight;
        private Integer sortOrder = 0;
    }

    /** 密度比分档输入项 */
    @Data
    public static class WeightLevelScaleInput {
        @NotBlank
        @Size(max = 32)
        private String scaleCode;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal minDensity;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxDensity;
        private Integer sortOrder = 0;
    }

    /** 重量等级/密度比模板保存请求 */
    @Data
    public static class WeightLevelSaveRequest {
        @NotBlank
        @Size(max = 64)
        private String levelCode;
        @NotBlank
        @Size(max = 128)
        private String levelName;
        @Pattern(regexp = "^(WEIGHT|DENSITY)$")
        private String levelType = "WEIGHT";
        @Min(0)
        @Max(1)
        private Integer hasMinCharge = 1;
        @Pattern(regexp = "^(D|I|ALL)$")
        private String di = "ALL";
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
        @Valid
        private List<WeightLevelItemInput> items;
        @Valid
        private List<WeightLevelScaleInput> scales;
    }

    /** 重量等级分界点视图 */
    public record WeightLevelItemVO(Long id, String breakCode, String minWeight, String maxWeight, Integer sortOrder) {
    }

    /** 密度比分档视图 */
    public record WeightLevelScaleVO(Long id, String scaleCode, String minDensity, String maxDensity, Integer sortOrder) {
    }

    /** 重量等级/密度比模板详情视图 */
    public record WeightLevelDetailVO(
            Long id,
            String levelCode,
            String levelName,
            String levelType,
            Integer hasMinCharge,
            String di,
            String status,
            String remark,
            List<WeightLevelItemVO> items,
            List<WeightLevelScaleVO> scales) {
    }

    /** ULD 基重保存请求 */
    @Data
    public static class UldBaseWeightSaveRequest {
        @NotBlank
        @Size(max = 32)
        private String uldType;
        @Size(max = 32)
        private String actype = "ALL";
        @Pattern(regexp = "^(D|I|ALL)$")
        private String di = "I";
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal pivotWeight;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal volumeCbm;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
        @Size(max = 255)
        private String changeReason;
    }

    /** ULD 基重视图 */
    public record UldBaseWeightVO(
            Long id,
            String uldType,
            String actype,
            String di,
            String pivotWeight,
            String maxWeight,
            String volumeCbm,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate effectiveDate,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate expireDate,
            String status,
            String remark) {
    }

    /** ULD 基重变更日志视图 */
    public record UldBaseWeightLogVO(
            Long id,
            Long uldBaseWeightId,
            String uldType,
            String actype,
            String beforePivotWeight,
            String afterPivotWeight,
            String beforeMaxWeight,
            String afterMaxWeight,
            String changeReason,
            String operatorName,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime operatedTime) {
    }

    /** 区域精度保存请求 */
    @Data
    public static class AreaPrecisionSaveRequest {
        @NotBlank
        @Size(max = 32)
        private String areaCode;
        @NotBlank
        @Size(max = 8)
        private String currencyCode;
        @NotBlank
        @Pattern(regexp = "^(PRICE|CHARGE|EXTRA|HANDLE)$")
        private String sceneType;
        @NotNull
        @Min(0)
        @Max(6)
        private Integer decimalScale;
        @NotBlank
        @Pattern(regexp = "^(HALF_UP|UP|DOWN|HALF_EVEN)$")
        private String roundingMode = "HALF_UP";
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 255)
        private String remark;
    }

    /** 区域精度解析结果 */
    public record PrecisionRule(String areaCode, String currencyCode, String sceneType, int decimalScale, String roundingMode) {
    }

    /** 航线最低计费重量保存请求 */
    @Data
    public static class LineMinWeightSaveRequest {
        @NotBlank
        @Size(max = 32)
        private String origin;
        @NotBlank
        @Size(max = 32)
        private String dest;
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @Size(max = 50)
        private String productCode = "ALL";
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal minChargeableWeight;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 255)
        private String remark;
    }

    /** 代理人最低运费保存请求 */
    @Data
    public static class AgentMinChargeSaveRequest {
        @NotBlank
        @Size(max = 50)
        private String agentSixCode;
        @Size(max = 32)
        private String origin = "ALL";
        @Size(max = 32)
        private String dest = "ALL";
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @Size(max = 8)
        private String currencyCode = "CNY";
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal minChargeAmount;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 255)
        private String remark;
    }

    /** 运价汇率保存请求 */
    @Data
    public static class FxRateSaveRequest {
        @NotBlank
        @Size(max = 8)
        private String fromCurrency;
        @NotBlank
        @Size(max = 8)
        private String toCurrency;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate rateDate;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal exchangeRate;
        @Pattern(regexp = "^(MANUAL|SYNC)$")
        private String sourceType = "MANUAL";
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 255)
        private String remark;
    }

    /** 汇率试算与解析结果 */
    public record FxConvertResult(
            String fromCurrency,
            String toCurrency,
            String hopMode,
            String exchangeRate,
            String sourceAmount,
            String convertedAmount,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate effectiveRateDate) {
    }

    /** 流水号配置保存请求 */
    @Data
    public static class SerialConfigSaveRequest {
        @NotBlank
        @Size(max = 32)
        private String bizType;
        @NotBlank
        @Size(max = 16)
        private String prefix;
        @Size(max = 16)
        private String datePattern = "yyyyMMdd";
        @Min(2)
        @Max(10)
        private Integer seqLength = 4;
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
    }
}
