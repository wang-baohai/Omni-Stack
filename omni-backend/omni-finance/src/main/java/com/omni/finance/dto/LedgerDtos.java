package com.omni.finance.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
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
 * 总账过账与查询 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class LedgerDtos {

    private LedgerDtos() {
    }

    /** 过账请求。 */
    @Data
    public static class PostingRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 账簿编码。 */ @NotBlank @Size(max = 64) private String ledgerCode;
        /** 法人编码。 */ @NotBlank @Size(max = 64) private String legalEntityCode;
        /** 来源域。 */ @NotBlank @Size(max = 32) private String sourceDomain;
        /** 来源动作 ID。 */ @NotBlank @Size(max = 128) private String sourceActionId;
        /** 过账类型。 */ @NotBlank @Size(max = 32) private String postingType;
        /** 业务与会计日期。 */ @NotNull private LocalDate businessDate;
        /** 币种。 */ @NotBlank @Size(max = 3) private String currencyCode;
        /** 凭证摘要。 */ @Size(max = 500) private String memo;
        /** 分录。 */ @NotEmpty @Size(max = 200) private List<@Valid PostingLine> lines;
    }

    /** 制造已确认工序的工时与批准费率快照。 */
    public record ManufacturingOperationCost(
            @NotBlank @Size(max = 64) String ledgerCode,
            @NotBlank @Size(max = 64) String legalEntityCode,
            @NotBlank @Size(min = 3, max = 3) String currencyCode,
            @NotBlank @Size(max = 128) String sourceActionId,
            @NotBlank @Size(max = 64) String workOrderNo,
            @NotNull @Positive Long operationId,
            @NotNull @Positive Long rateId,
            @NotNull LocalDate businessDate,
            @NotNull @Positive @Digits(integer = 13, fraction = 6) BigDecimal minutes,
            @NotNull @Positive @Digits(integer = 13, fraction = 6) BigDecimal ratePerHour,
            @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal amount,
            @NotBlank @Size(max = 128) String rateApprovalRef) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 过账分录。 */
    @Data
    public static class PostingLine implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 科目编码。 */ @NotBlank @Size(max = 32) private String accountCode;
        /** 借方金额。 */ private BigDecimal debit;
        /** 贷方金额。 */ private BigDecimal credit;
        /** 原币种。 */ @Size(max = 3) private String currencyCode;
        /** 汇率快照。 */ private BigDecimal exchangeRate;
        /** 原币金额。 */ private BigDecimal foreignAmount;
        /** 来源单据 ID。 */ @Size(max = 64) private String sourceDocumentId;
        /** 来源行 ID。 */ @Size(max = 64) private String sourceLineId;
        /** 分录摘要。 */ @Size(max = 500) private String memo;
    }

    /** 冲销请求。 */
    @Data
    public static class ReverseRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 冲销动作 ID。 */ @NotBlank @Size(max = 128) private String actionId;
        /** 冲销原因。 */ @NotBlank @Size(max = 500) private String reason;
        /** 冲销业务日期（可选，缺省使用当前日期）。 */ private LocalDate businessDate;
    }

    /** 凭证查询。 */
    @Data
    public static class VoucherQuery implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Integer page = 1;
        private Integer size = 10;
        @Size(max = 7) private String periodCode;
        @Size(max = 32) private String sourceDomain;
        @Size(max = 16) private String status;
    }

    /** 凭证视图。 */
    @Data
    public static class VoucherView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String voucherNo;
        private String legalEntityCode;
        private String periodCode;
        private String voucherDate;
        private String businessDate;
        private String sourceDomain;
        private String sourceActionId;
        private String postingType;
        private String ruleVersion;
        private String currencyCode;
        private String totalDebit;
        private String totalCredit;
        private String status;
        private Long reversalOf;
        private String memo;
        private List<VoucherLineView> lines;
    }

    /** 凭证分录视图。 */
    @Data
    public static class VoucherLineView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Integer lineNo;
        private String accountCode;
        private String accountName;
        private String debit;
        private String credit;
        private String sourceDocumentId;
        private String sourceLineId;
        private String memo;
    }

    /** 过账异常视图。 */
    @Data
    public static class ExceptionView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long ledgerId;
        private Long inboxEventId;
        private String sourceDomain;
        private String sourceActionId;
        private String postingType;
        private String status;
        private String failureCode;
        private String failureMessage;
        private Integer retryCount;
        private Long resolvedVoucherId;
        private String createTime;
    }

    /** 按来源查询参数。 */
    @Data
    public static class SourceQuery implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank private String ledgerCode;
        @NotBlank private String sourceDomain;
        @NotBlank private String sourceActionId;
        @NotBlank private String postingType;
    }
}
