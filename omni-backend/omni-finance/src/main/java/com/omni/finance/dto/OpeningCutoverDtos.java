package com.omni.finance.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 期初切换冻结、核对与启用契约。 */
public final class OpeningCutoverDtos {

    public static final String CUTOVER_KEY = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}";

    private OpeningCutoverDtos() {
    }

    /** 由授权岗位登记已获准开始的静默窗口。 */
    public record BeginCmd(@NotBlank @Pattern(regexp = CUTOVER_KEY) String cutoverKey, @NotNull LocalDate openingDate,
                           @NotBlank @Size(max = 180) String freezeRef) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 账套负责人批准的范围、来源清单和分域控制总额。 */
    public record Manifest(@NotBlank @Size(max = 128) String approvalRef,
                           @NotEmpty @Size(max = 30) List<@NotBlank @Size(max = 128) String> ledgerBatchKeys,
                           @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) BigDecimal totalDebit,
                           @Valid @NotNull InventoryControl inventory, @Valid @NotNull SubledgerControl subledger,
                           @Valid @NotNull AssetControl assets, @Valid @NotNull OrderControl procurement,
                           @Valid @NotNull OrderControl sales) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 受控仓库的期初回执键、行数、数量和账面价值。 */
    public record InventoryControl(@Size(max = 128) String batchKey, @NotNull @PositiveOrZero Integer lineCount,
                                   @NotNull @PositiveOrZero @Digits(integer = 17, fraction = 6) BigDecimal quantity,
                                   @NotNull @PositiveOrZero @Digits(integer = 17, fraction = 2) BigDecimal value)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 同期初批次中批准的应收应付行数和控制值。 */
    public record SubledgerControl(@Size(max = 128) String batchKey,
                                   @NotNull @PositiveOrZero Integer receivableCount,
                                   @NotNull @PositiveOrZero @Digits(integer = 17, fraction = 2) BigDecimal receivable,
                                   @NotNull @PositiveOrZero Integer payableCount,
                                   @NotNull @PositiveOrZero @Digits(integer = 17, fraction = 2) BigDecimal payable)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 同期初批次中批准的固定资产卡数量和控制值。 */
    public record AssetControl(@Size(max = 128) String batchKey, @NotNull @PositiveOrZero Integer assetCount,
                               @NotNull @PositiveOrZero @Digits(integer = 17, fraction = 2) BigDecimal originalCost,
                               @NotNull @PositiveOrZero @Digits(integer = 17, fraction = 2) BigDecimal accumulated)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 同法人、同日期、同一批准清单的未结订单控制值。 */
    public record OrderControl(@NotNull @PositiveOrZero Integer orderCount,
                               @NotNull @PositiveOrZero Integer openLineCount,
                               @NotNull @PositiveOrZero @Digits(integer = 17, fraction = 4) BigDecimal netAmount)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 单域核对结果和按批准清单可追溯的回执引用。 */
    public record Check(String domain, String status, String detail, List<String> evidence) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 最近一次核对的可复查结果，启用时随实际责任人一起冻结。 */
    public record Review(String status, Manifest manifest, List<Check> checks,
                         String reviewedBy, LocalDateTime reviewedAt, String voucherWatermark) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 账套切换状态与最新核对结果。 */
    public record View(String cutoverKey, String status, String ledgerCode, String legalEntityCode, String currencyCode,
                       LocalDate openingDate, String freezeRef, String registeredBy, LocalDateTime registeredAt,
                       String activatedBy, LocalDateTime activatedAt, Review review) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}
