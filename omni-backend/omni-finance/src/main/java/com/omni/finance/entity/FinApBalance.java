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

/** 未清应付。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_ap_balance")
public class FinApBalance extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private Long supplierId;
    private String currencyCode;
    private Long invoiceId;
    private BigDecimal originalAmount;
    private BigDecimal paidAmount;
    private BigDecimal creditedAmount;
    private BigDecimal outstandingAmount;
    private LocalDate openingDate;
    private String status;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
