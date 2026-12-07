package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 供应商账单差异的不可变更正记录。 */
@Data
@TableName("fin_invoice_correction")
public class FinInvoiceCorrection {
    @TableId private Long id;
    private Long tenantId;
    private Long invoiceId;
    private Integer matchRevisionNo;
    private String requestId;
    private String requestHash;
    private Long operatorUserId;
    private String approvalRef;
    private String reason;
    private String proposedLines;
    private String priorDifference;
    private String matchResult;
    private LocalDateTime createTime;
}
