package com.omni.finance.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 项目费控与盈利 DTO。
 *
 * @author Omni-Stack Team
 */
public final class ProjectFinanceDtos {

    private static final String MONEY = "(?:0|[1-9][0-9]{0,16})(?:\\.[0-9]{1,2})?";

    private ProjectFinanceDtos() {
    }

    /** 费用申请。 */
    @Data
    public static class ExpenseRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotNull
        private Long projectId;
        @NotBlank
        @Size(max = 32)
        private String expenseType;
        @NotBlank
        private String amount;
        @Size(max = 3)
        private String currencyCode;
        @Size(max = 500)
        private String description;
    }

    /** 借支申请。 */
    @Data
    public static class AdvanceRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotNull
        @Positive
        private Long projectId;
        @NotBlank
        @Pattern(regexp = MONEY)
        private String amount;
        @Size(max = 3)
        private String currencyCode;
    }

    /** 项目借支或报销付款的受控出纳确认。 */
    @Data
    public static class AdvancePayRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotBlank
        @Size(max = 128)
        private String paymentRef;
        private LocalDate paymentDate;
        @Size(max = 32)
        private String bankAccountCode;
        @DecimalMin("0.01")
        @Digits(integer = 17, fraction = 2)
        private BigDecimal amount;
    }

    /** 可提交固定付款审批的项目原单类型。 */
    public enum PaymentDocument {
        PROJECT_ADVANCE, PROJECT_REIMBURSEMENT
    }

    /** 以已核准版本冻结项目款项。 */
    @Data
    public static class PaymentSubmitRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}")
        private String actionId;
        @NotNull @Min(0)
        private Integer version;
        @NotBlank @Size(max = 32)
        private String bankAccountCode;
    }

    /** 报销申请。 */
    @Data
    public static class ReimbursementRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotNull
        @Positive
        private Long projectId;
        @Positive
        private Long advanceId;
        @NotBlank
        @Pattern(regexp = MONEY)
        private String amount;
        @NotBlank
        @Pattern(regexp = MONEY)
        private String writeOffAmount;
        @Size(max = 3)
        private String currencyCode;
    }

    /** 项目收入登记。 */
    @Data
    public static class RevenueRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotNull
        private Long projectId;
        @NotBlank
        private String amount;
        @NotBlank
        private String period;
        @Size(max = 500)
        private String memo;
    }

    /** 费用视图。 */
    @Data
    public static class ExpenseView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String expenseNo;
        private Long projectId;
        private String expenseType;
        private String amount;
        private String status;
        private String approvalRef;
        private Long voucherId;
    }

    /** 借支视图。 */
    @Data
    public static class AdvanceView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String advanceNo;
        private Long projectId;
        private String amount;
        private String outstandingAmount;
        private String status;
        private String paymentRef;
        private Long voucherId;
        private Integer version;
        private String approvalRef;
    }

    /** 报销视图。 */
    @Data
    public static class ReimbursementView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String reimbursementNo;
        private Long projectId;
        private Long advanceId;
        private String amount;
        private String writeOffAmount;
        private String payableAmount;
        private String status;
        private Long voucherId;
        private Integer version;
        private String approvalRef;
    }

    /** 独立核准、核销、付款和凭证之间的只读关联。 */
    public record PaymentView(Long id, String documentType, Long documentId, Integer documentVersion,
                              Long projectId, String businessApprovalRef, Long advanceId, String writeOffAmount,
                              Long accrualVoucherId, String currencyCode, String amount, String bankAccountCode,
                              String status, Long applicantUserId, Long cashierUserId, Long cashVoucherId,
                              Long bankOutflowId, String paymentRef, String paymentDate,
                              PaymentDtos.ApprovalView approval) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 项目盈利视图（C-18）。 */
    @Data
    public static class ProfitView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long projectId;
        private String period;
        private String revenue;
        private String timesheetCost;
        private String expenseCost;
        private String procurementCost;
        private String inventoryCost;
        private String totalCost;
        private String profit;
        private String disclosure;
        private String accountingVersion;
        private String reconciliationStatus;
        private List<ProfitLine> lines;
    }

    /** 盈利明细行。 */
    @Data
    public static class ProfitLine implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private String sourceType;
        private String sourceActionId;
        private String amount;
        private Long voucherId;
        private Long sourceLineId;
    }
}
