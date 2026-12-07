package com.omni.finance.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 多法人、外币与内部往来 DTO。
 *
 * @author Omni-Stack Team
 */
public final class MultiLedgerDtos {

    private MultiLedgerDtos() {
    }

    /** 汇率快照命令。 */
    @Data
    public static class RateCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @Size(max = 64) private String ledgerCode;
        @NotBlank @Pattern(regexp = "[A-Z]{3}") private String fromCurrency;
        @NotBlank @Pattern(regexp = "[A-Z]{3}") private String toCurrency;
        @NotNull private LocalDate rateDate;
        @NotNull @DecimalMin("0.000001") private BigDecimal rateValue;
    }

    /** 汇率视图。 */
    @Data
    public static class RateView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String ledgerCode;
        private String fromCurrency;
        private String toCurrency;
        private String rateDate;
        private String rateValue;
    }

    /** 多账簿期初行。 */
    @Data
    public static class BookLine implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 32) private String accountCode;
        private BigDecimal debit;
        private BigDecimal credit;
    }

    /** 多账簿期初命令。 */
    @Data
    public static class BookOpeningCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 64) private String ledgerCode;
        @NotBlank @Size(max = 128) private String batchKey;
        @NotNull private LocalDate openingDate;
        @Size(max = 500) private String memo;
        @NotEmpty @Size(max = 200) private List<@Valid BookLine> lines;
    }

    /** 外币应收账单命令。 */
    @Data
    public static class FxInvoiceCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String requestId;
        @Size(max = 64) private String ledgerCode;
        @NotNull @Positive private Long partnerId;
        @NotBlank @Size(max = 64) private String invoiceNo;
        @NotNull private LocalDate invoiceDate;
        @NotBlank @Pattern(regexp = "[A-Z]{3}") private String currencyCode;
        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2)
        private BigDecimal foreignAmount;
        @DecimalMin("0.000001") @Digits(integer = 13, fraction = 6)
        private BigDecimal exchangeRate;
    }

    /** 外币收款命令。 */
    @Data
    public static class FxReceiptCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String requestId;
        @Size(max = 64) private String ledgerCode;
        @NotNull @Positive private Long partnerId;
        @Positive private Long invoiceId;
        @NotBlank @Pattern(regexp = "[A-Z]{3}") private String currencyCode;
        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2)
        private BigDecimal foreignAmount;
        @DecimalMin("0.000001") @Digits(integer = 13, fraction = 6)
        private BigDecimal exchangeRate;
        @Size(max = 32) private String bankAccountCode;
        @Size(max = 64) private String referenceNo;
        @NotNull private LocalDate receiptDate;
    }

    /** 外币账单视图。 */
    @Data
    public static class FxInvoiceView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String ledgerCode;
        private String invoiceNo;
        private String currencyCode;
        private String foreignAmount;
        private String exchangeRate;
        private String baseAmount;
        private Long voucherId;
    }

    /** 外币收款视图。 */
    @Data
    public static class FxReceiptView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String ledgerCode;
        private String receiptNo;
        private String currencyCode;
        private String foreignAmount;
        private String exchangeRate;
        private String baseAmount;
        private String fxDifference;
        private Long voucherId;
    }

    /** 内部往来命令。 */
    @Data
    public static class IntercompanyCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String sourceActionId;
        @NotBlank @Size(max = 64) private String fromLedgerCode;
        @NotBlank @Size(max = 64) private String toLedgerCode;
        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2)
        private BigDecimal amount;
        @NotBlank @Pattern(regexp = "[A-Z]{3}") private String currencyCode;
        @NotNull private LocalDate businessDate;
        @Size(max = 500) private String memo;
    }

    /** 内部往来视图。 */
    @Data
    public static class IntercompanyView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String sourceActionId;
        private String fromLedgerCode;
        private String toLedgerCode;
        private String amount;
        private String status;
        private Long fromVoucherId;
        private Long toVoucherId;
    }

    /** 现金流分类。 */
    @Data
    public static class CashFlowLine implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String category;
        private String inflow;
        private String outflow;
        private String net;
    }

    /** 现金流量表视图。 */
    @Data
    public static class CashFlowView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String ledgerCode;
        private String periodCode;
        private String openingCash;
        private String closingCash;
        private String netChange;
        private String matchedAdjustment;
        private String bankBlockers;
        private List<CashFlowLine> lines;
    }

    /** 账簿状态。 */
    @Data
    public static class BookView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String ledgerCode;
        private String ledgerName;
        private String legalEntityCode;
        private String baseCurrency;
        private String status;
        private String generatedAt;
    }

    /** 内部往来重放结果。 */
    @Data
    public static class IntercompanyReplay implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long linkId;
        private String status;
        private String message;
        private LocalDateTime replayedAt;
    }
}
