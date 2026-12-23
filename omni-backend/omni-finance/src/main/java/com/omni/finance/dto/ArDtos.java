package com.omni.finance.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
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
 * 应收/回款/贷项 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class ArDtos {

    private ArDtos() {
    }

    /** 确认应收账单。 */
    @Data
    public static class CreateInvoiceCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String requestId;
        @NotNull @Positive private Long orderId;
        @NotBlank @Size(max = 64) private String invoiceNo;
        @NotNull private LocalDate invoiceDate;
    }

    /** 收款确认。 */
    @Data
    public static class ReceiveCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String requestId;
        @NotNull @Positive private Long partnerId;
        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2)
        private BigDecimal amount;
        @Size(max = 32) private String bankAccountCode;
        @Size(max = 64) private String referenceNo;
        @NotNull private LocalDate receiptDate;
    }

    /** 收款取消。 */
    @Data
    public static class CancelReceiptCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String requestId;
        @NotBlank @Size(max = 500) private String reason;
        /** 冲销业务日期（可选，缺省使用当前日期）。 */ private LocalDate cancelDate;
    }

    /** 贷项。 */
    @Data
    public static class CreditCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String requestId;
        @NotNull @Positive private Long invoiceId;
        @Positive private Long invoiceLineId;
        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2)
        private BigDecimal amount;
        @NotBlank @Size(max = 500) private String reason;
        /** 贷项业务日期（可选，缺省使用当前日期）。 */ private LocalDate creditDate;
    }

    /** 应收账单视图。 */
    @Data
    public static class InvoiceView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String invoiceNo;
        private Long partnerId;
        private Long sourceOrderId;
        private String currencyCode;
        private String invoiceDate;
        private String status;
        private String totalAmount;
        private Long voucherId;
        private List<InvoiceLineView> lines;
    }

    /** 应收账单行视图。 */
    @Data
    public static class InvoiceLineView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Integer lineNo;
        private Long orderLineId;
        private Long projectId;
        private String skuCode;
        private String quantity;
        private String unitPrice;
        private String totalAmount;
    }

    /** 未清应收视图。 */
    @Data
    public static class BalanceView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long invoiceId;
        private Long partnerId;
        private String currencyCode;
        private String originalAmount;
        private String receivedAmount;
        private String creditedAmount;
        private String outstandingAmount;
        private String status;
        private String paymentTermCode;
        private String dueDate;
    }

    /** 收款视图。 */
    @Data
    public static class ReceiptView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String receiptNo;
        private Long partnerId;
        private String amount;
        private String currencyCode;
        private String status;
        private String referenceNo;
        private String ledgerCode;
        private String receiveDate;
        private Long voucherId;
        private Long reversalVoucherId;
        private String cancelReason;
    }
}
