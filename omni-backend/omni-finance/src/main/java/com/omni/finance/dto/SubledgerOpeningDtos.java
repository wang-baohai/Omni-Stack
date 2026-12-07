package com.omni.finance.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/** 应收应付期初导入契约。 */
public final class SubledgerOpeningDtos {

    private static final String AMOUNT = "[0-9]{1,17}(\\.[0-9]{1,2})?";

    private SubledgerOpeningDtos() {
    }

    /** 同一总账期初批次的一次性未清清单。 */
    public record ImportCmd(@NotBlank @Size(max = 128) String batchKey,
            @NotBlank @Pattern(regexp = "[A-Z0-9][A-Z0-9_.-]{0,31}") String sourceSystem,
            @NotNull @Size(max = 100) List<@NotNull @Valid Line> receivables,
            @NotNull @Size(max = 100) List<@NotNull @Valid Line> payables) {
    }

    /** 原单金额、切换前已核销额及核销依据。未清额为两者之差。 */
    public record Line(@NotBlank @Size(max = 64) String sourceDocumentId,
            @NotBlank @Size(max = 64) String invoiceNo, @NotNull @Positive Long partnerId,
            @NotNull LocalDate invoiceDate, @NotNull LocalDate dueDate,
            @NotBlank @Pattern(regexp = AMOUNT) String originalAmount,
            @NotBlank @Pattern(regexp = AMOUNT) String settledAmount,
            @Size(max = 128) String settlementRef) {
    }

    /** 回执固定保留导入时点的未清额，当前余额由现有应收应付入口查询。 */
    public record Receipt(String status, String batchKey, Long voucherId, LocalDate openingDate, String currencyCode,
                          String arControlAmount, String apControlAmount, String sourceSystem, List<Item> items) {
    }

    /** 旧账单与新账未清项的映射。 */
    public record Item(String side, String sourceDocumentId, String invoiceNo, Long partnerId, LocalDate invoiceDate,
                       LocalDate dueDate, String originalAmount, String settledAmount, String outstandingAmount,
                       String settlementRef, Long invoiceId, Long balanceId) {
    }
}
