package com.omni.finance.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 付款条件、三层继承账期与客商自定义汇率 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class PartnerFinanceDtos {

    /** 工具类禁止实例化。 */
    private PartnerFinanceDtos() {
    }

    /** 付款条件请求。 */
    @Data
    public static class PaymentTermRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 条款编码。 */ @NotBlank @Size(max = 32) private String termCode;
        /** 条款名称。 */ @NotBlank @Size(max = 100) private String termName;
        /** 结算模式。 */ @Pattern(regexp = "PREPAID|CREDIT") private String settlementMode;
        /** 计算基准。 */ @Pattern(regexp = "INVOICE_DATE|MONTH_END|STATEMENT_DATE") private String calcBasis;
        /** 净账期天数。 */ @Min(0) private Integer netDays;
        /** 宽限天数。 */ @Min(0) private Integer graceDays;
        /** 是否默认模板。 */ @Min(0) @Max(1) private Integer isDefault;
        /** 状态。 */ @Min(0) @Max(1) private Integer status;
        /** 乐观锁版本。 */ @Min(0) private Integer version;
    }

    /** 付款条件视图。 */
    @Data
    @Builder
    public static class PaymentTermVO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String termCode;
        private String termName;
        private String settlementMode;
        private String calcBasis;
        private Integer netDays;
        private Integer graceDays;
        private Integer isDefault;
        private Integer status;
        private Integer version;
    }

    /** 三层继承账期配置请求。 */
    @Data
    public static class SettlementRuleRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 层级。 */ @NotBlank @Pattern(regexp = "ENTITY_DEFAULT|PARTNER_DEFAULT|PARTNER_ENTITY") private String scopeLevel;
        /** 我方法人编码。 */ @Size(max = 64) private String legalEntityCode;
        /** 伙伴 ID（0 表示全局）。 */ @Min(0) private Long partnerId;
        /** 付款条件编码。 */ @NotBlank @Size(max = 32) private String paymentTermCode;
        /** 结算模式。 */ @Pattern(regexp = "PREPAID|CREDIT") private String settlementMode;
        /** 账单复核人用户 ID。 */ private Long statementReviewerUserId;
        /** 是否要求有效合同。 */ @Min(0) @Max(1) private Integer requireActiveContract;
        /** 是否开启逾期硬拦截。 */ @Min(0) @Max(1) private Integer overdueBlockEnabled;
        /** 状态。 */ @Min(0) @Max(1) private Integer status;
        /** 乐观锁版本。 */ @Min(0) private Integer version;
    }

    /** 三层继承账期配置视图。 */
    @Data
    @Builder
    public static class SettlementRuleVO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String scopeLevel;
        private String legalEntityCode;
        private Long partnerId;
        private String paymentTermCode;
        private String settlementMode;
        private Long statementReviewerUserId;
        private Integer requireActiveContract;
        private Integer overdueBlockEnabled;
        private Integer status;
        private Integer version;
    }

    /** 客商自定义汇率请求。 */
    @Data
    public static class FxRateRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 我方法人编码。 */ @NotBlank @Size(max = 64) private String legalEntityCode;
        /** 伙伴 ID。 */ @NotNull @Positive private Long partnerId;
        /** 源币种。 */ @NotBlank @Pattern(regexp = "[A-Za-z]{3}") private String fromCurrency;
        /** 目标币种。 */ @NotBlank @Pattern(regexp = "[A-Za-z]{3}") private String toCurrency;
        /** 汇率（十进制字符串）。 */ @NotNull @DecimalMin("0.000001") @Digits(integer = 13, fraction = 6) private BigDecimal rate;
        /** 生效起始日。 */ @NotNull private LocalDate effectiveFrom;
        /** 生效截止日。 */ @NotNull private LocalDate effectiveTo;
        /** 状态。 */ @Min(0) @Max(1) private Integer status;
        /** 乐观锁版本。 */ @Min(0) private Integer version;
    }

    /** 客商自定义汇率视图。 */
    @Data
    @Builder
    public static class FxRateVO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String legalEntityCode;
        private Long partnerId;
        private String fromCurrency;
        private String toCurrency;
        private String rate;
        private LocalDate effectiveFrom;
        private LocalDate effectiveTo;
        private Integer status;
        private Integer version;
    }

    /** 客商自定义汇率批量导入请求。 */
    @Data
    public static class FxRateImportRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 汇率条目列表。 */ @NotEmpty @Size(max = 500) private List<@Valid FxRateRequest> items;
    }

    /** 客商自定义汇率批量导入结果。 */
    @Data
    @Builder
    public static class FxRateImportResultVO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private int imported;
    }

    /** 应收逾期摘要。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OverdueSummaryVO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 逾期未清笔数。 */
        private long overdueCount;
        /** 逾期未清总金额（十进制字符串）。 */
        private String overdueAmount;
        /** 最长逾期天数。 */
        private long maxOverdueDays;
        /** 是否触发下单拦截。 */
        private boolean blockTriggered;
        /** 宽限天数。 */
        private int graceDays;
        /** 命中的账期层级。 */
        private String ruleLevel;
    }
}
