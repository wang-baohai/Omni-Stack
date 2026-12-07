package com.omni.finance.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/** 外部平台映射为 ERP 的受控票据输入及核对结果。 */
public final class TaxReceiptDtos {
    private static final String MONEY = "-?[0-9]{1,16}(?:\\.[0-9]{1,2})?";
    private static final String QUANTITY = "[0-9]{1,13}(?:\\.[0-9]{1,6})?";
    private static final String SETTLEMENT_ACTION = "[A-Za-z0-9][A-Za-z0-9._:-]{0,95}";

    private TaxReceiptDtos() {
    }

    /** 原票据按 ERP 来源行归并后的明细。退款和退货的数量为正，金额带原业务方向。 */
    public record Line(@NotNull @Positive Long sourceOrderId, @NotNull @Positive Long sourceLineId,
                       @NotBlank @Pattern(regexp = QUANTITY) String quantity,
                       @NotBlank @Size(max = 64) String taxCode,
                       @NotBlank @Pattern(regexp = MONEY) String netAmount,
                       @NotBlank @Pattern(regexp = MONEY) String taxAmount,
                       @NotBlank @Pattern(regexp = MONEY) String grossAmount) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 受权原件的引用、来源行和平台金额。 */
    public record Import(@NotBlank @Size(max = 64) String legalEntityCode,
                         @NotBlank @Pattern(regexp = "[A-Z]{3}") String currencyCode,
                         @NotBlank @Pattern(regexp = "PURCHASE|SALE") String direction,
                         @NotBlank @Pattern(regexp = "INVOICE|CREDIT") String kind,
                         @NotBlank @Size(max = 64) String providerCode,
                         @NotBlank @Size(max = 64) String externalReceiptNo,
                         @NotBlank @Size(max = 64) String receiptVersion,
                         @NotBlank @Size(max = 64) String invoiceType,
                         @NotNull LocalDate invoiceDate,
                         @NotNull @Positive Long partnerId,
                         @Size(max = 64) String originalReceiptNo,
                         @Size(max = 128) String returnActionId,
                         @NotBlank @Size(max = 128) String originalEvidenceRef,
                         @NotBlank @Pattern(regexp = "[a-fA-F0-9]{64}") String originalSha256,
                         @NotBlank @Pattern(regexp = MONEY) String netAmount,
                         @NotBlank @Pattern(regexp = MONEY) String taxAmount,
                         @NotBlank @Pattern(regexp = MONEY) String grossAmount,
                         @NotNull @Size(min = 1, max = 100) List<@NotNull @Valid Line> lines) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 过账时确认原核对版本和本次涉税处理的已批准依据。 */
    public record Post(@NotBlank @Pattern(regexp = "[a-f0-9]{64}") String contentSha256,
                       @NotBlank @Size(max = 128) String evidenceRef,
                       @Pattern(regexp = "UNCLAIMED_INPUT_VAT") String creditTaxTreatment,
                       @Valid CreditRecoveryDecision creditRecovery) {
    }

    /** 财务对已付款部分的处理方式、往来资产科目及批准引用。 */
    public record CreditRecoveryDecision(@NotBlank @Pattern(regexp = "REFUND|OFFSET") String method,
                                         @NotBlank @Size(max = 32) String accountCode,
                                         @NotBlank @Size(max = 128) String approvalRef) {
    }

    /** 已生效凭证及批准规则的快照。 */
    public record Posted(Long voucherId, String ruleVersion, String approvalRef, String evidenceRef,
                         String operator, String postedAt) {
    }

    /** 红字从原账单和实物退货到贷项的引用。 */
    public record SupplierCredit(Long invoiceId, Long originalReceiptId, Long inventoryMovementId,
                                 String creditTaxTreatment, String apAppliedAmount, CreditRecovery recovery) {
    }

    /** 原已确认付款的分摊及关联凭证。 */
    public record OriginalPayment(Long paymentId, Long voucherId, String amount) {
    }

    /** 以获批的回单归属确认银行退款，金额和日期从回单读取。 */
    public record RefundSettlement(@NotBlank @Pattern(regexp = SETTLEMENT_ACTION) String actionId,
                                   @NotNull @Positive Long bankLineId,
                                   @NotBlank @Size(max = 128) String evidenceRef) {
    }

    /** 核对已生效的抵扣，允许每笔结算部分待收金额。 */
    public record OffsetSettlement(@NotBlank @Pattern(regexp = SETTLEMENT_ACTION) String actionId,
                                   @NotNull @Positive Long invoiceId,
                                   @NotBlank @Pattern(regexp = MONEY) String amount,
                                   @NotNull LocalDate businessDate,
                                   @NotBlank @Size(max = 128) String evidenceRef) {
    }

    /** 已入账的结算及对应的权威来源。 */
    public record CreditSettlement(Long id, String method, String amount, String businessDate, String actionId,
                                   String evidenceRef, Long voucherId, Long bankLineId, Long offsetInvoiceId) {
    }

    /** 已付款贷项形成的待处理债权及原付款快照。 */
    public record CreditRecovery(String method, String status, String accountCode, String approvalRef,
                                 String amount, List<OriginalPayment> originalPayments,
                                 String outstandingAmount, List<CreditSettlement> settlements) {
    }

    /** 原核对记录。冲突输入保留原核对 ID 及独立差异 ID。 */
    public record View(Long id, Long conflictId, String status, String reason, String contentSha256, Import receipt,
                       Posted posting, String postingFailure, SupplierCredit supplierCredit)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}
