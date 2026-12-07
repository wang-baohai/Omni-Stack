package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 项目借支或报销的一笔净额付款。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_project_payment")
public class FinProjectPayment extends BaseEntity {

    @Serial private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String documentType;
    private Long documentId;
    private Integer documentVersion;
    private Long projectId;
    private String businessApprovalRef;
    private Long accrualVoucherId;
    private Long advanceId;
    private BigDecimal writeOffAmount;
    private String legalEntityCode;
    private Long ledgerId;
    private Long applicantUserId;
    private String currencyCode;
    private BigDecimal amount;
    private String bankAccountCode;
    private String workflowRequestId;
    private String status;
    private String executionActionId;
    private Long cashierUserId;
    private Long bankOutflowId;
    private Long cashVoucherId;
}
