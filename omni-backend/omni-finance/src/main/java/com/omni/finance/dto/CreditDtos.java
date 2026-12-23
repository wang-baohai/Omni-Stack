package com.omni.finance.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 信控资金池、临时额度审批与内部信控命令 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class CreditDtos {

    /** 工具类禁止实例化。 */
    private CreditDtos() {
    }

    /** 建池请求。 */
    @Data
    public static class PoolCreateRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 伙伴 ID。 */ @NotNull @Positive private Long partnerId;
        /** 我方法人编码。 */ @NotBlank @Size(max = 64) private String legalEntityCode;
        /** 币种。 */ @NotBlank @Size(max = 3) private String currencyCode;
        /** 角色编码，缺省 CUSTOMER。 */ @Size(max = 16) private String roleCode;
        /** 固定授信额度。 */ @DecimalMin("0") private BigDecimal creditLimit;
        /** 押金额度。 */ @DecimalMin("0") private BigDecimal depositAmount;
        /** 担保额度。 */ @DecimalMin("0") private BigDecimal guaranteeAmount;
        /** 临时额度。 */ @DecimalMin("0") private BigDecimal tempLimit;
        /** 临时额度到期时间。 */ private LocalDateTime tempLimitExpireTime;
        /** 一级预警比例。 */ @DecimalMin("0") @DecimalMax("1") private BigDecimal warningRatioL1;
        /** 二级预警比例。 */ @DecimalMin("0") @DecimalMax("1") private BigDecimal warningRatioL2;
    }

    /** 资金池视图。 */
    @Data
    @Builder
    public static class PoolView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String poolCode;
        private String poolScope;
        private String legalEntityCode;
        private Long partnerId;
        private Long partnerGroupId;
        private String currencyCode;
        private String creditLimit;
        private String depositAmount;
        private String guaranteeAmount;
        private String tempLimit;
        private LocalDateTime tempLimitExpireTime;
        private String prepaidBalance;
        private String frozenAmount;
        private String occupiedAmount;
        private String effectiveLimit;
        private String availableAmount;
        private String warningRatioL1;
        private String warningRatioL2;
        private Integer frozenFlag;
        private Integer status;
        private Integer version;
    }

    /** 下单前信控预检命令。 */
    @Data
    public static class PrecheckCommand implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 伙伴 ID。 */ @NotNull @Positive private Long partnerId;
        /** 可选租户 ID（非空时必须与 X-Tenant-Id 一致）。 */ private Long tenantId;
        /** 我方法人编码。 */ @NotBlank @Size(max = 64) private String legalEntityCode;
        /** 币种。 */ @NotBlank @Size(max = 3) private String currencyCode;
        /** 角色编码，缺省 CUSTOMER。 */ @Size(max = 16) private String roleCode;
        /** 本次需占用金额。 */ @NotNull @DecimalMin("0") private BigDecimal amount;
    }

    /** 信控预检结果。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PrecheckResult implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private boolean allowed;
        /** 是否纳入了信控管理（未建池返回 false 以兼容存量）。 */
        private boolean managed;
        private String reason;
        private Long poolId;
        private String availableAmount;
        private String effectiveLimit;
    }

    /** 冻结/解冻命令。 */
    @Data
    public static class FreezeCommand implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 伙伴 ID。 */ @NotNull @Positive private Long partnerId;
        /** 可选租户 ID（非空时必须与 X-Tenant-Id 一致）。 */ private Long tenantId;
        /** 我方法人编码。 */ @NotBlank @Size(max = 64) private String legalEntityCode;
        /** 币种。 */ @NotBlank @Size(max = 3) private String currencyCode;
        /** 角色编码，缺省 CUSTOMER。 */ @Size(max = 16) private String roleCode;
        /** 金额（正数）。 */ @NotNull private BigDecimal amount;
        /** 来源类型，缺省 SALES_ORDER。 */ @Size(max = 32) private String sourceType;
        /** 来源 ID。 */ private Long sourceId;
        /** 关联销售订单 ID（销退解冻时用于按订单上限校验）。 */ private Long orderId;
        /** 来源编号。 */ @Size(max = 128) private String sourceNo;
        /** 幂等键。 */ @NotBlank @Size(max = 160) private String actionId;
        /** 备注。 */ @Size(max = 500) private String remark;
    }

    /** 冻结/解冻结果。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FreezeResult implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private boolean allowed;
        private boolean managed;
        private String reason;
        private Long poolId;
        private Long ledgerId;
        private String actionId;
        private boolean replayed;
        private String availableAmount;
        private String frozenAmount;
    }

    /** 信控流水视图。 */
    @Data
    @Builder
    public static class LedgerView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String actionType;
        private String sourceType;
        private Long sourceId;
        /** 来源编号。 */
        private String sourceNo;
        /** 关联发票 ID。 */
        private Long refInvoiceId;
        private String sourceActionId;
        private String amount;
        private String creditDelta;
        private String prepaidDelta;
        private String frozenDelta;
        private String occupiedDelta;
        private String beforeSnapshotJson;
        private String afterSnapshotJson;
        private String remark;
        private LocalDateTime createTime;
    }

    /** 预收充值请求。 */
    @Data
    public static class RechargeRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 资金池 ID。 */ @NotNull @Positive private Long poolId;
        /** 充值金额。 */ @NotNull @DecimalMin("0.01") private BigDecimal amount;
        /** 幂等请求号。 */ @NotBlank @Size(max = 64) private String requestNo;
    }

    /** 额度/临时额度调整申请请求。 */
    @Data
    public static class LimitAdjustRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 资金池 ID。 */ @NotNull @Positive private Long poolId;
        /** 调整类型。 */ @NotBlank @Pattern(regexp = "CREDIT_LIMIT|TEMP_LIMIT|DEPOSIT|GUARANTEE|RECHARGE") private String adjustType;
        /** 增量（与 targetAmount 二选一）。 */ @DecimalMin("0") private BigDecimal deltaAmount;
        /** 目标金额（与 deltaAmount 二选一）。 */ @DecimalMin("0") private BigDecimal targetAmount;
        /** 临时额度到期时间。 */ private LocalDateTime expireTime;
        /** 申请原因。 */ @Size(max = 500) private String reason;
        /** 幂等申请号，可空。 */ @Size(max = 64) private String requestNo;
    }

    /** 额度调整申请单视图。 */
    @Data
    @Builder
    public static class LimitRequestView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String requestNo;
        private Long poolId;
        private String adjustType;
        private String deltaAmount;
        private String targetAmount;
        private LocalDateTime expireTime;
        private String reason;
        private String status;
        private String processInstanceId;
        private Integer version;
    }

    /** 信控冻结开关请求。 */
    @Data
    public static class FreezeToggleRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 0 解除冻结，1 冻结。 */ @NotNull @Min(0) @Max(1) private Integer frozenFlag;
    }

    /** 信控池列表筛选。 */
    @Data
    public static class PoolQuery implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long partnerId;
        private String legalEntityCode;
    }

    /** 信控对账巡检日志视图（金额字段一律为十进制字符串，不暴露 tenantId）。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReconciliationLogView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String runId;
        private Long poolId;
        private String expectedFrozen;
        private String actualFrozen;
        private String frozenDiff;
        private String expectedOccupied;
        private String actualOccupied;
        private String occupiedDiff;
        private String alertLevel;
        private String detailJson;
        private LocalDateTime checkedTime;
    }
}
