package com.omni.finance.dto;

import com.omni.common.core.finance.InventoryOpeningContracts;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 期初、关账与报表 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class OpeningClosingDtos {

    private OpeningClosingDtos() {
    }

    /** 期初导入命令。 */
    @Data
    public static class OpeningCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String batchKey;
        @NotNull private LocalDate openingDate;
        @Size(max = 500) private String memo;
        @NotEmpty @Size(max = 200) private List<@Valid OpeningLine> lines;
    }

    /** 期初分录。 */
    @Data
    public static class OpeningLine implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 32) private String accountCode;
        private BigDecimal debit;
        private BigDecimal credit;
    }

    /** 使用已入账的同批总账期初核准库存导入。 */
    public record InventoryOpeningCmd(@NotBlank @Size(max = 128) String batchKey,
            @NotBlank @Size(max = 64) String warehouseCode,
            @NotEmpty @Size(max = InventoryOpeningContracts.MAX_LINES) List<@NotNull @Valid InventoryOpeningLine> lines) {
    }

    /** 库存期初旧账原行及批准的数量和估值。 */
    public record InventoryOpeningLine(@NotBlank @Size(max = 64) String sourceDocumentId,
            @NotBlank @Size(max = 64) String sourceLineId, @NotBlank @Size(max = 64) String skuCode,
            @NotBlank @Size(max = 32) String baseUnit,
            @NotBlank @Pattern(regexp = "[0-9]{1,13}(\\.[0-9]{1,6})?") String quantity,
            @NotBlank @Pattern(regexp = "[0-9]{1,17}(\\.[0-9]{1,2})?") String value,
            @Size(max = 64) String batchNo, LocalDate expiryDate) {
        /** 转成库存域命令行，保留旧账原始标识。 */
        public InventoryOpeningContracts.Line toCommandLine() {
            return new InventoryOpeningContracts.Line(sourceDocumentId, sourceLineId, skuCode, baseUnit,
                    quantity, value, batchNo, expiryDate);
        }
    }

    /** 同一库存期初和总账凭证的控制额核对。 */
    public record InventoryOpeningView(String status, Long voucherId, String stockControlAmount,
                                       InventoryOpeningContracts.Receipt inventory) {
    }

    /** 关账命令。 */
    @Data
    public static class ClosingCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 7) private String periodCode;
        @NotBlank @Size(max = 128) private String batchKey;
    }

    /** 期间查询。 */
    @Data
    public static class PeriodQuery implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 7) private String periodCode;
    }

    /** 期初批次视图。 */
    @Data
    public static class OpeningBatchView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String batchKey;
        private String status;
        private String totalDebit;
        private String totalCredit;
        private Long voucherId;
    }

    /** 试算平衡视图。 */
    @Data
    public static class TrialBalanceView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String periodCode;
        private List<AccountBalance> lines;
        private String totalDebit;
        private String totalCredit;
        private boolean balanced;
    }

    /** 科目余额。 */
    @Data
    public static class AccountBalance implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String accountCode;
        private String accountName;
        private String accountType;
        private String debit;
        private String credit;
        private String balance;
    }

    /** 关账视图。 */
    @Data
    public static class ClosingView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String batchKey;
        private String periodCode;
        private String status;
        private String checkResult;
        private String watermark;
        private String wipSnapshot;
        private ReconciliationView reconciliationSnapshot;
        private String closedTime;
        private Long closingVoucherId;
    }

    /** 账簿期间及可恢复的关账批次。 */
    @Data
    public static class PeriodClosingView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String periodCode;
        private String periodStatus;
        private String earliestClosingDate;
        private boolean periodEnded;
        private ClosingView batch;
    }

    /** 报表视图。 */
    @Data
    public static class ReportView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String periodCode;
        private String asOfDate;
        private String periodStatus;
        private String ledgerCode;
        private String legalEntityCode;
        private String currencyCode;
        private List<AccountBalance> balanceSheet;
        private List<AccountBalance> incomeStatement;
        private String totalAssets;
        private String totalLiabilitiesEquity;
        private String unclosedProfit;
        private String revenue;
        private String expense;
        private String grossProfit;
    }

    /** 下钻所用的报表口径。 */
    public enum Statement {
        BALANCE_SHEET,
        INCOME_STATEMENT
    }

    /** 报表下钻视图。 */
    @Data
    public static class DrillView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String periodCode;
        private String accountCode;
        private List<DrillLine> lines;
    }

    /** 下钻分录来源。 */
    @Data
    public static class DrillLine implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long voucherId;
        private String voucherNo;
        private String voucherDate;
        private String postingType;
        private String sourceDomain;
        private String sourceActionId;
        private String sourceDocumentId;
        private String sourceLineId;
        private String debit;
        private String credit;
    }

    /** 跨域控制对账视图。 */
    @Data
    public static class ReconciliationView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String periodCode;
        private boolean balanced;
        private String watermark;
        private List<ReconciliationItem> items;
    }

    /** 单项控制对账。 */
    @Data
    public static class ReconciliationItem implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String name;
        private String glAmount;
        private String subledgerAmount;
        private String difference;
        private String status;
        private String detail;
    }
}
