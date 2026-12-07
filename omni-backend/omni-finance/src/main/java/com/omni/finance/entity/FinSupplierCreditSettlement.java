package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 已过账的供应商待收结算及银行回单或目标应付引用。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_supplier_credit_settlement")
public class FinSupplierCreditSettlement extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private Long creditId;
    private String actionId;
    private String method;
    private BigDecimal amount;
    private LocalDate businessDate;
    private String evidenceRef;
    private Long bankLineId;
    private Long offsetInvoiceId;
    private Long offsetApBalanceId;
    private Long voucherId;
}
