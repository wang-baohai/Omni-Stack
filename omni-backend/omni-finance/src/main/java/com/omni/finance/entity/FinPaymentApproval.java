package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** Finance 持久化的付款版本快照、启动状态和完成回执。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_payment_approval")
public class FinPaymentApproval extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String documentType;
    private Long documentId;
    private Integer documentVersion;
    private String actionId;
    private String requestId;
    private Long modelVersionId;
    private Long applicantUserId;
    private String applicantName;
    private Long legalEntityId;
    private String legalEntityCode;
    private Long ledgerId;
    private String currencyCode;
    private BigDecimal amount;
    private Long invoiceId;
    private Long supplierId;
    private String bankAccountCode;
    private String snapshotHash;
    private String processInstanceId;
    private String result;
    private String decisionEventId;
    private Long decisionUserId;
    private Integer lastStartErrorCode;
}
