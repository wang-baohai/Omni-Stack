package com.omni.finance.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 外部平台票据清单及申报交接摘要与 ERP 的批次核对契约。 */
public final class TaxReconciliationDtos {
    private static final String MONEY = "-?[0-9]{1,17}(?:\\.[0-9]{1,2})?";
    private static final String SHA256 = "[a-fA-F0-9]{64}";
    private static final String PERIOD = "[0-9]{4}-(?:0[1-9]|1[0-2])";

    private TaxReconciliationDtos() {
    }

    /** 试点对账的票据范围及来源证据。 */
    public record Scope(@NotBlank @Size(max = 128) String batchKey,
                        @NotBlank @Size(max = 64) String legalEntityCode,
                        @NotBlank @Size(max = 64) String providerCode,
                        @NotBlank @Pattern(regexp = "[A-Z]{3}") String currencyCode,
                        @NotBlank @Pattern(regexp = PERIOD) String accountingPeriod,
                        @NotNull LocalDate invoiceFrom, @NotNull LocalDate invoiceThrough,
                        @NotEmpty @Size(max = 20) List<@NotBlank @Size(max = 64) String> invoiceTypes,
                        @Pattern(regexp = "PURCHASE|SALE") String direction,
                        @NotNull @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime exportedAt,
                        @NotBlank @Size(max = 128) String evidenceRef,
                        @NotBlank @Pattern(regexp = SHA256) String sourceSha256) {
    }

    /** 每个票号的有效版本及可从外部清单核对的金额。 */
    public record Receipt(@NotBlank @Size(max = 64) String externalReceiptNo,
                          @NotBlank @Size(max = 64) String receiptVersion,
                          @NotBlank @Pattern(regexp = "PURCHASE|SALE") String direction,
                          @NotBlank @Pattern(regexp = "INVOICE|CREDIT") String kind,
                          @NotBlank @Size(max = 64) String invoiceType,
                          @NotNull LocalDate invoiceDate,
                          @Size(max = 64) String originalReceiptNo,
                          @Pattern(regexp = SHA256) String originalSha256,
                          @NotBlank @Pattern(regexp = MONEY) String netAmount,
                          @NotBlank @Pattern(regexp = MONEY) String taxAmount,
                          @NotBlank @Pattern(regexp = MONEY) String grossAmount) {
    }

    /** 采购、销售、红字及票种保持独立。 */
    public record Group(@NotBlank @Pattern(regexp = "PURCHASE|SALE") String direction,
                        @NotBlank @Pattern(regexp = "INVOICE|CREDIT") String kind,
                        @NotBlank @Size(max = 64) String invoiceType) {
    }

    /** 外部交接回执所覆盖的票据汇总。 */
    public record HandoffGroup(@NotNull @Valid Group group, @Positive int count,
                               @NotBlank @Pattern(regexp = MONEY) String netAmount,
                               @NotBlank @Pattern(regexp = MONEY) String taxAmount,
                               @NotBlank @Pattern(regexp = MONEY) String grossAmount) {
    }

    /** 引用受控外部接收记录及该记录所列票据金额。 */
    public record Handoff(@NotBlank @Size(max = 128) String reference,
                          @NotBlank @Size(max = 128) String evidenceRef,
                          @NotBlank @Pattern(regexp = "ACCEPTED|PENDING|REJECTED") String status,
                          @NotNull @Size(max = 80) List<@NotNull @Valid HandoffGroup> groups) {
    }

    /** 同批外部清单与获批回执。缺少回执时可先核对内部账。 */
    public record Preview(@NotNull @Valid Scope scope,
                          @NotNull @Size(max = 1000) List<@NotNull @Valid Receipt> receipts,
                          @Valid Handoff handoff) {
    }

    /** 同一票号保存的版本及核对状态。 */
    public record Version(Long receiptId, String receiptVersion, String status) {
    }

    /** 从票号可回到核对状态、订单及实际财务凭证。 */
    public record BookReceipt(Long receiptId, Receipt receipt, String status, String reason, String contentSha256,
                              List<Long> orderIds, Long voucherId, String voucherNo, String voucherPeriod) {
    }

    /** 逐笔核对结果及涉及的 ERP 版本。 */
    public record Row(String externalReceiptNo, Receipt external, BookReceipt erp,
                      List<Version> versions, List<String> issues) {
    }

    /** 票据张数和带方向的精确金额。 */
    public record Totals(int count, String netAmount, String taxAmount, String grossAmount) {
    }

    /** 同口径的外部清单、ERP 入账与外部交接回执。 */
    public record Summary(Group group, Totals external, Totals erpPosted, Totals handoff) {
    }

    /** ERP 只读核对时点、规范清单摘要和留证内容。 */
    public record Report(Scope scope, String ledgerCode, String checkedAt, String inputSha256,
                         String status, Handoff handoff, List<String> issues, List<Summary> summary, List<Row> rows) {
    }
}
