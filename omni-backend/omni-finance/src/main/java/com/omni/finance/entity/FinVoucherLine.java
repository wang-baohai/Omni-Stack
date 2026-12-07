package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 财务凭证分录。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_voucher_line")
public class FinVoucherLine extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long voucherId;
    private Integer lineNo;
    private String accountCode;
    private String accountName;
    private String currencyCode;
    private BigDecimal exchangeRate;
    private BigDecimal foreignAmount;
    private BigDecimal debitAmount;
    private BigDecimal creditAmount;
    private String sourceDocumentId;
    private String sourceLineId;
    private String memo;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
