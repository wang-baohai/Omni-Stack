package com.omni.finance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 银行对账 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class BankDtos {

    private BankDtos() {
    }

    /** 已批准的试点结算账户。 */
    public record AccountView(String legalEntityCode, String accountCode, String currencyCode,
                              String accountReference, String approvalReference) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 以脱敏账户标识和依据绑定当前账簿。 */
    public record AccountCmd(@NotBlank @Size(max = 32) String accountCode,
                             @NotBlank @Pattern(regexp = "[A-Za-z0-9*_.:-]{3,64}") String accountReference,
                             @NotBlank @Size(max = 128) String approvalReference) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 核对金额、账户和回单号的已记账现金动作。 */
    public record CashCandidate(String matchType, Long matchedId, String referenceNo, String businessDate,
                                Long voucherId) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 依据批准记录撤销待核对的冲突文件。 */
    public record ResolveCmd(@NotBlank @Size(max = 128) String approvalReference) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** CSV 导入命令。 */
    @Data
    public static class ImportCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String batchKey;
        @NotBlank @Size(max = 32) private String accountCode;
        @NotBlank @Size(max = 64) private String legalEntityCode;
        @Size(max = 200) private String fileName;
        @NotBlank private String csv;
        @Size(max = 21) private String openingBalance;
        @Size(max = 21) private String closingBalance;
    }

    /** 匹配命令。 */
    @Data
    public static class MatchCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String actionId;
        @NotBlank @Pattern(regexp = "CUSTOMER_RECEIPT|SUPPLIER_PAYMENT|SUPPLIER_REFUND") private String matchType;
        @NotNull @Positive private Long matchedId;
    }

    /** 批次视图。 */
    @Data
    public static class BatchView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String batchKey;
        private String accountCode;
        private String status;
        private Integer rowCount;
        private Integer duplicateCount;
        private String openingBalance;
        private String closingBalance;
        private String fileSha256;
        private String differenceReason;
        private String resolutionReference;
        private String fromDate;
        private String throughDate;
        private List<LineView> lines;
    }

    /** 回单行视图。 */
    @Data
    public static class LineView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long batchId;
        private Integer lineNo;
        private String externalKey;
        private String direction;
        private String amount;
        private String currencyCode;
        private String txnDate;
        private String counterparty;
        private String accountCode;
        private String legalEntityCode;
        private String status;
        private String matchedType;
        private Long matchedId;
        private String matchActionId;
        private String differenceReason;
    }

    /** 关账阻塞视图。 */
    @Data
    public static class CloseBlockerView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private long unmatched;
        private long differences;
    }
}
