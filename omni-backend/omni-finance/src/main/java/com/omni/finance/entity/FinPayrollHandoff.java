package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 财务受理的工资交接快照。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_payroll_handoff")
public class FinPayrollHandoff extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String batchKey;
    private String handoffActionId;
    private Long ledgerId;
    private String ledgerCode;
    private String legalEntityCode;
    private String periodCode;
    private String currencyCode;
    private BigDecimal totalAmount;
    private BigDecimal approvedNetAmount;
    private String payrollApprovalRef;
    private String payrollContentSha256;
    private String payloadSha256;
    private Long voucherId;
    private String paymentStatus;
    @Version private Integer paymentVersion;
    private String workflowRequestId;
    private Long cashierUserId;
    private String executionActionId;
    private Long bankOutflowId;
    private Long paymentVoucherId;
    private String settlementReference;
}
