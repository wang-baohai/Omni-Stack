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

/** 供应商付款。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_payment")
public class FinPayment extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private String legalEntityCode;
    private String paymentNo;
    private Long supplierId;
    private Long invoiceId;
    private BigDecimal amount;
    private String currencyCode;
    private String status;
    private String requestId;
    private String workflowRequestId;
    private Long applicantUserId;
    private String bankAccountCode;
    private String referenceNo;
    private LocalDateTime confirmedTime;
    private Long cashierUserId;
    private Long voucherId;
    private Long bankOutflowId;
    private String memo;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
