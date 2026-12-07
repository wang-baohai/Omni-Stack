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

/**
 * 付款与银行出账 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class PaymentDtos {

    private PaymentDtos() {
    }

    /** 创建付款申请。 */
    @Data
    public static class CreateRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 请求幂等键。 */ @NotBlank @Size(max = 128) private String requestId;
        /** 账单 ID。 */ @NotNull @Positive private Long invoiceId;
        /** 付款金额。 */
        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2)
        private BigDecimal amount;
        /** 历史客户端的工作流引用保留于请求格式，新的审批引用由 Finance 分配。 */
        @Size(max = 128) private String workflowRequestId;
        /** 摘要。 */ @Size(max = 500) private String memo;
    }

    /** 提交或续接冻结的付款审批。 */
    @Data
    public static class SubmitRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 在同一申请的重试中保持不变。 */
        @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}")
        private String actionId;
        /** 提交时读取的付款版本。 */ @NotNull @Min(0) private Integer version;
        /** 冻结的银行科目。 */ @NotBlank @Size(max = 32) private String bankAccountCode;
    }

    /** 确认付款。 */
    @Data
    public static class ConfirmRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 银行账户科目。 */ @NotBlank @Size(max = 32) private String bankAccountCode;
        /** 银行流水号。 */ @NotBlank @Size(max = 64) private String referenceNo;
        /** 付款日期。 */ @NotNull private LocalDate paymentDate;
    }

    /** 付款查询。 */
    @Data
    public static class Query implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Integer page = 1;
        private Integer size = 10;
        @Size(max = 16) private String status;
        @Positive private Long invoiceId;
    }

    /** 付款视图。 */
    @Data
    public static class PaymentView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String paymentNo;
        private Long invoiceId;
        private Long supplierId;
        private String amount;
        private String currencyCode;
        private String status;
        private String bankAccountCode;
        private String referenceNo;
        private String confirmedTime;
        private Long voucherId;
        private Long bankOutflowId;
        private Integer version;
        private Long applicantUserId;
        private Long cashierUserId;
        private ApprovalView approval;
        private String memo;
    }

    /** 当前申请的版本、发起状态和实际审批人。 */
    public record ApprovalView(String requestId, String actionId, Integer documentVersion,
                               Long modelVersionId, String processInstanceId,
                               Long decisionUserId, Integer startErrorCode) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 银行出账视图。 */
    @Data
    public static class OutflowView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long paymentId;
        private String amount;
        private String currencyCode;
        private String outflowDate;
        private String referenceNo;
        private String status;
        private Long voucherId;
    }
}
