package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 报销单。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_reimbursement")
public class FinReimbursement extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String legalEntityCode;
    private Long projectId;
    private String reimbursementNo;
    private Long applicantUserId;
    private Long advanceId;
    private BigDecimal amount;
    private BigDecimal writeOffAmount;
    private BigDecimal payableAmount;
    private String currencyCode;
    private String status;
    private String approvalRef;
    private String sourceActionId;
    private Long voucherId;
    private String period;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
