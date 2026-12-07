package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 应收贷项。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_credit_note")
public class FinCreditNote extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private Long invoiceId;
    private Long invoiceLineId;
    private Long arBalanceId;
    private String creditNo;
    private BigDecimal amount;
    private String reason;
    private String status;
    private String requestId;
    private Long voucherId;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
