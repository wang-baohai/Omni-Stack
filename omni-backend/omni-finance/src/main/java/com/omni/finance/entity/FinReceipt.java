package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 收款。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_receipt")
public class FinReceipt extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private String legalEntityCode;
    private String receiptNo;
    private Long partnerId;
    private BigDecimal amount;
    private BigDecimal foreignAmount;
    private BigDecimal exchangeRate;
    private BigDecimal baseAmount;
    private BigDecimal fxDifference;
    private String currencyCode;
    private String status;
    private String requestId;
    private String bankAccountCode;
    private String referenceNo;
    private LocalDateTime confirmedTime;
    private Long voucherId;
    private Long reversalVoucherId;
    private String cancelRequestId;
    private String cancelReason;
    private LocalDateTime cancelledTime;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
