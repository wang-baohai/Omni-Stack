package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/** 票据身份及第一次提交的原规范内容。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_tax_receipt")
public class FinTaxReceipt extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private String providerCode;
    private String externalReceiptNo;
    private String receiptVersion;
    private String status;
    private String reason;
    private String contentSha256;
    private String contentJson;
    private Long postingVoucherId;
    private String postingRuleVersion;
    private String postingApprovalRef;
    private String postingEvidenceRef;
    private String postingOperator;
    private LocalDateTime postedAt;
    private String postingFailure;
}
