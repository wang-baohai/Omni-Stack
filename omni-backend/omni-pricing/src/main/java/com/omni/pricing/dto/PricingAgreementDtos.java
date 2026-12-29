package com.omni.pricing.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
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
 * WP-P03 二级运价模板、协议草稿、重叠检查、精确 Diff 与审批发布 DTO/VO 集合。
 *
 * @author Omni-Stack Team
 */
public final class PricingAgreementDtos {

    private PricingAgreementDtos() {
    }

    /** 一级模板保存请求 */
    @Data
    public static class TemplateL1SaveRequest {
        @NotBlank
        @Size(max = 64)
        private String templateCode;
        @NotBlank
        @Size(max = 128)
        private String templateName;
        @Size(max = 32)
        private String businessLine = "CARGO";
        @Pattern(regexp = "^(D|I|ALL)$")
        private String di = "I";
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
    }

    /** 二级模板保存请求 */
    @Data
    public static class TemplateL2SaveRequest {
        @NotNull
        private Long l1Id;
        @NotBlank
        @Size(max = 64)
        private String templateCode;
        @NotBlank
        @Size(max = 128)
        private String templateName;
        @NotBlank
        @Pattern(regexp = "^(WEIGHTLEVEL|MDBL|DBSY|ZBLJ|DBLJ|DXLD|THLD|BJMS|BCMS|KCBC)$")
        private String pricingMeth;
        @Pattern(regexp = "^(BULK|ULD|MIXED)$")
        private String packageType = "BULK";
        @Min(0)
        @Max(1)
        private Integer pmFlag = 0;
        @Min(0)
        @Max(1)
        private Integer optimalFlag = 0;
        @Min(0)
        @Max(1)
        private Integer bookingFlag = 1;
        @Size(max = 64)
        private String weightLevelCode;
        @Size(max = 64)
        private String densityLevelCode;
        @Size(max = 50)
        private String defaultSalesPolicyCode;
        @Pattern(regexp = "^(ACTIVE|DISABLED)$")
        private String status = "ACTIVE";
        @Size(max = 500)
        private String remark;
    }

    /** 二级模板视图 */
    public record TemplateL2VO(
            Long id, Long l1Id, String templateCode, String templateName,
            String pricingMeth, String packageType, Integer pmFlag, Integer optimalFlag,
            Integer bookingFlag, String weightLevelCode, String densityLevelCode,
            String defaultSalesPolicyCode, String status, String remark) {
    }

    /** 一级模板树视图 */
    public record TemplateTreeVO(
            Long id, String templateCode, String templateName, String businessLine,
            String di, String status, String remark, List<TemplateL2VO> children) {
    }

    /** 协议价格单元格输入 */
    @Data
    public static class AgreementPriceInput {
        @NotBlank
        @Size(max = 32)
        private String breakCode;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal weightBreak;
        @Size(max = 32)
        private String densityCode;
        @Size(max = 32)
        private String uldType;
        @Pattern(regexp = "^(UNIT|PIVOT|OVER_PIVOT|FLAT|DISCOUNT_RATE)$")
        private String priceType = "UNIT";
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal unitPrice;
        private Integer sortOrder = 0;
    }

    /** 协议航线与适用条件输入 */
    @Data
    public static class AgreementItemInput {
        @Size(max = 32)
        private String origin;
        @Size(max = 32)
        private String dest;
        private Long originGroupId;
        private Long destGroupId;
        @Size(max = 100)
        private String transAirports;
        @Size(max = 100)
        private String flightNo;
        @Size(max = 64)
        private String cargoCode;
        @Size(max = 64)
        private String splCode;
        private Long cargoGroupId;
        @Size(max = 32)
        private String uldType;
        @Min(0)
        @Max(1)
        private Integer isAllIn = 0;
        @Min(0)
        @Max(1)
        private Integer extraFlag = 1;
        @Size(max = 255)
        private String allowedExtraCodes;
        @Min(0)
        @Max(1)
        private Integer optimalFlag = 0;
        @Min(0)
        @Max(1)
        private Integer pmFlag = 0;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal minCharge;
        private Integer sortOrder = 0;
        @Valid
        private List<AgreementPriceInput> prices;
    }

    /** 多期有效期与班期输入 */
    @Data
    public static class AgreementDateRangeInput {
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate startDate;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate endDate;
        @Size(max = 16)
        private String dayOfWeek = "1234567";
    }

    /** 基准价联动输入（强制要求 salesPolicyCodeList） */
    @Data
    public static class AgreementBasePriceInput {
        @NotBlank
        @Size(max = 64)
        private String baseAgreementNo;
        @NotBlank
        @Size(max = 255)
        private String salesPolicyCodeList;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal discountRate = BigDecimal.ONE;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal adjustAmount = BigDecimal.ZERO;
    }

    /** 运价协议草稿保存请求 */
    @Data
    public static class AgreementSaveRequest {
        @Size(max = 64)
        private String agreementNo;
        @NotBlank
        @Size(max = 200)
        private String agreementName;
        private Long templateL2Id;
        @NotBlank
        @Pattern(regexp = "^(WEIGHTLEVEL|MDBL|DBSY|ZBLJ|DBLJ|DXLD|THLD|BJMS|BCMS|KCBC)$")
        private String pricingMeth = "WEIGHTLEVEL";
        @NotBlank
        @Size(max = 50)
        private String salesPolicyCode;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di = "I";
        @Size(max = 50)
        private String agentSixCode;
        private Long agentGroupId;
        @Size(max = 50)
        private String vipCode;
        @Size(max = 50)
        private String productCode;
        @Size(max = 8)
        private String currencyCode = "CNY";
        @Size(max = 32)
        private String areaCode = "CN";
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        private Long parentAgreementId;
        @Size(max = 500)
        private String remark;
        @Valid
        private List<AgreementItemInput> items;
        @Valid
        private List<AgreementDateRangeInput> dateRanges;
        @Valid
        private List<AgreementBasePriceInput> basePrices;
    }

    /** 协议价格单元格视图 */
    public record AgreementPriceVO(
            Long id, String breakCode, String weightBreak, String densityCode,
            String uldType, String priceType, String unitPrice, Integer sortOrder) {
    }

    /** 协议明细行视图 */
    public record AgreementItemVO(
            Long id, String origin, String dest, Long originGroupId, Long destGroupId,
            String transAirports, String flightNo, String cargoCode, String splCode,
            Long cargoGroupId, String uldType, Integer isAllIn, Integer extraFlag,
            String allowedExtraCodes, Integer optimalFlag, Integer pmFlag,
            String minCharge, Integer sortOrder, List<AgreementPriceVO> prices) {
    }

    /** 多期有效期视图 */
    public record AgreementDateRangeVO(
            Long id,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            String dayOfWeek) {
    }

    /** 基准价联动视图 */
    public record AgreementBasePriceVO(
            Long id, String baseAgreementNo, String salesPolicyCodeList,
            String discountRate, String adjustAmount) {
    }

    /** 协议完整详情视图 */
    public record AgreementDetailVO(
            Long id, String agreementNo, String agreementName, Long templateL2Id,
            String pricingMeth, String salesPolicyCode, String di, String agentSixCode,
            Long agentGroupId, String vipCode, String productCode, String currencyCode,
            String areaCode,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate effectiveDate,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate expireDate,
            String status, Integer versionNo, Long parentAgreementId,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime publishTime,
            String processInstanceId, String remark,
            List<AgreementItemVO> items,
            List<AgreementDateRangeVO> dateRanges,
            List<AgreementBasePriceVO> basePrices) {
    }

    /** 重叠协议检测单项 */
    public record OverlapConflictVO(
            Long conflictAgreementId,
            String conflictAgreementNo,
            String conflictAgreementName,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate conflictEffectiveDate,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate conflictExpireDate,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate suggestedTruncatedExpireDate,
            String overlapReason) {
    }

    /** 提交前重叠检测汇总 */
    public record OverlapCheckResult(boolean hasConflict, List<OverlapConflictVO> conflicts) {
    }

    /** 精确价格差异单元格（零 ×100 失真，按区域精度格式化） */
    public record PriceCellDiffVO(
            String routeKey,
            String breakCode,
            String densityCode,
            String uldType,
            String priceType,
            String diffType,
            String oldPrice,
            String newPrice,
            String delta,
            String percentChange) {
    }

    /** 协议版本精确 Diff 视图 */
    public record AgreementDiffResult(
            Long baseAgreementId,
            String baseAgreementNo,
            Long targetAgreementId,
            String targetAgreementNo,
            String currencyCode,
            int decimalScale,
            int addedCount,
            int removedCount,
            int changedCount,
            List<PriceCellDiffVO> diffs) {
    }

    /** 已发布协议审批删除提交请求 */
    @Data
    public static class AgreementDeleteSubmitRequest {
        @NotBlank
        @Size(max = 500)
        private String reason;
    }

    /** 已发布协议删除申请视图 */
    public record AgreementDeleteVO(
            Long id, String deleteNo, Long agreementId, String agreementNo,
            String reason, String status, String processInstanceId) {
    }

    /** 协议发布读模型汇总视图 */
    public record PublishedSummaryVO(
            Long agreementId, String agreementNo, Long publishedGroupId,
            int publishedRowCount, int publishedPriceCount,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime publishTime) {
    }

    /** 工作流完成事件 DTO（对齐 omni-workflow 发布的 workflow-domain-event） */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WorkflowCompletedEvent {
        private String eventId;
        private String eventType;
        private String occurredAt;
        private Long tenantId;
        private String producer;
        private String businessType;
        private String businessKey;
        private String processInstanceId;
        private String result;
        private String completedTime;
    }

    /** 工作流模型版本 DTO（对齐 omni-workflow InternalModelVersionResponse） */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WorkflowModelVersionDTO {
        private Long id;
        private Long modelId;
        private String modelKey;
        private String category;
        private Integer version;
        private String processDefinitionId;
        private String status;
    }

    /** 工作流启动请求 DTO */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WorkflowStartRequest {
        private String requestId;
        private Long tenantId;
        private Long modelVersionId;
        private String businessType;
        private String businessKey;
        private Long startUserId;
        private String startUserName;
        private String title;
        private java.util.Map<String, Object> variables;
    }

    /** 工作流启动响应 DTO（对齐 omni-workflow InternalStartProcessResponse） */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WorkflowStartResponse {
        private String requestId;
        private String businessType;
        private String businessKey;
        private String processInstanceId;
        private Boolean replayed;
        private String status;
    }
}
