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

/** 银行回单行。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_bank_line")
public class FinBankLine extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private Long batchId;
    private Integer lineNo;
    private String externalKey;
    private String direction;
    private BigDecimal amount;
    private String currencyCode;
    private LocalDate txnDate;
    private String counterparty;
    private String accountCode;
    private String legalEntityCode;
    private String status;
    private String matchedType;
    private Long matchedId;
    private String matchActionId;
    private String differenceReason;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
