package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 财务期初导入时的原单和未清金额快照。 */
@Data
@TableName("fin_opening_subledger_item")
public class FinOpeningSubledgerItem {
    @TableId private Long id;
    private Long tenantId;
    private Long ledgerId;
    private Long openingBatchId;
    private String sourceSystem;
    private String side;
    private String sourceDocumentId;
    private String invoiceNo;
    private Long partnerId;
    private LocalDate invoiceDate;
    private LocalDate dueDate;
    private BigDecimal originalAmount;
    private BigDecimal settledAmount;
    private BigDecimal outstandingAmount;
    private String settlementRef;
    private Long invoiceId;
    private Long balanceId;
    private String createBy;
}
