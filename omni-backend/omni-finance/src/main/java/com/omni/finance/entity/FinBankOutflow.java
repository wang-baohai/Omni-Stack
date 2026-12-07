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

/** 银行出账。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_bank_outflow")
public class FinBankOutflow extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    /** 供应商付款的出账来源。 */
    public static final String SUPPLIER_PAYMENT = "SUPPLIER_PAYMENT";
    /** 项目借支和报销出款的来源。 */
    public static final String PROJECT_PAYMENT = "PROJECT_PAYMENT";
    /** 工资批次已批准净额的出账来源。 */
    public static final String PAYROLL_PAYMENT = "PAYROLL_PAYMENT";

    private Long tenantId;
    private Long ledgerId;
    private Long paymentId;
    private String paymentSource;
    private BigDecimal amount;
    private String currencyCode;
    private LocalDate outflowDate;
    private String referenceNo;
    private String status;
    private Long voucherId;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
