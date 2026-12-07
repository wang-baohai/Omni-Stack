package com.omni.finance.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 工资批次的付款申请、实际出账和最小状态视图。 */
public final class PayrollPaymentDtos {
    private PayrollPaymentDtos() { }

    /** 冻结批次版本及试点付款银行科目。 */
    public record Submit(@NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}") String actionId,
                         @NotNull @PositiveOrZero Integer version,
                         @NotBlank @Size(max = 32) String bankAccountCode) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 出纳确认已发生的实际金额及支付凭据。 */
    public record Confirm(@NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}") String actionId,
                          @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal amount,
                          @NotBlank @Size(max = 32) String bankAccountCode,
                          @NotNull LocalDate paymentDate,
                          @NotBlank @Size(max = 128) String referenceNo) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 财务授权范围内的批次和付款审计来源。 */
    public record View(Long id, String batchKey, String legalEntityCode, String period, String currencyCode,
                       String accruedAmount, String approvedNetAmount, String retainedAmount, Integer version, String status,
                       Long accrualVoucherId, Long paymentVoucherId, Long bankOutflowId, String bankAccountCode,
                       String requestId, String processInstanceId, String applicationActionId, Integer applicationVersion,
                       Long approverUserId, Long cashierUserId,
                       String referenceNo, LocalDate paymentDate, Integer lastStartErrorCode) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 返回 HR 所拥有的批次的最小财务状态。 */
    public record HandoffStatus(String batchKey, String status, String approvedNetAmount,
                                Long accrualVoucherId, Long paymentVoucherId) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}
