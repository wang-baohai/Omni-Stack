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

/** 财务凭证。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_voucher")
public class FinVoucher extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private String legalEntityCode;
    private Long periodId;
    private String periodCode;
    private String voucherNo;
    private LocalDate voucherDate;
    private LocalDate businessDate;
    private String sourceDomain;
    private String sourceActionId;
    private String postingType;
    private String ruleVersion;
    private String currencyCode;
    private BigDecimal totalDebit;
    private BigDecimal totalCredit;
    private String status;
    private Long reversalOf;
    private String memo;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
