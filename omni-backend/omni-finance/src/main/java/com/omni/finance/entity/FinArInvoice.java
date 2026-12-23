package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 应收账单。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_ar_invoice")
public class FinArInvoice extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private String legalEntityCode;
    private String invoiceNo;
    private Long partnerId;
    private Long sourceOrderId;
    private String currencyCode;
    private LocalDate invoiceDate;
    private String status;
    private BigDecimal totalAmount;
    private BigDecimal foreignAmount;
    private BigDecimal exchangeRate;
    private String requestId;
    private Long voucherId;
    private Long taxReceiptId;
    /** 付款条件编码 */
    private String paymentTermCode;
    /** 到期日 */
    private LocalDate dueDate;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
