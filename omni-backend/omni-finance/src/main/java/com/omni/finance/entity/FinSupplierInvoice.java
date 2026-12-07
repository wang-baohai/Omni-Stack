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

/** 供应商账单。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_supplier_invoice")
public class FinSupplierInvoice extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private String legalEntityCode;
    private String invoiceNo;
    private Long supplierId;
    private Long poId;
    private String currencyCode;
    private LocalDate invoiceDate;
    private String status;
    private BigDecimal totalAmount;
    private String requestId;
    private String sourceActionId;
    private Long voucherId;
    private Long taxReceiptId;
    private String memo;
    private Integer matchRevisionNo;
    private String originalRequestHash;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
