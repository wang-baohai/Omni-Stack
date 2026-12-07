package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 账单匹配差异。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_invoice_exception")
public class FinInvoiceException extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long invoiceId;
    private String status;
    private String reason;
    private String detail;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
