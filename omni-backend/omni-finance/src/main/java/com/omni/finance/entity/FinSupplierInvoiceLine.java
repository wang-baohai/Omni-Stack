package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 供应商账单明细。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_supplier_invoice_line")
public class FinSupplierInvoiceLine extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long invoiceId;
    private Integer matchRevisionNo;
    private Integer lineNo;
    private Long poLineId;
    private Long projectId;
    private String materialCode;
    private String unit;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal totalAmount;
    private BigDecimal matchedQty;
    private String status;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
