package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 应收账单行。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_ar_invoice_line")
public class FinArInvoiceLine extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long invoiceId;
    private Integer lineNo;
    private Long orderLineId;
    private Long projectId;
    private String skuCode;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal totalAmount;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
