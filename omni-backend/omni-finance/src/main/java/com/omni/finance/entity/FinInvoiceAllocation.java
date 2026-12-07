package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 账单验收分摊。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_invoice_allocation")
public class FinInvoiceAllocation extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long invoiceId;
    private Long invoiceLineId;
    private Long poLineId;
    private BigDecimal quantity;
    private BigDecimal amount;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
