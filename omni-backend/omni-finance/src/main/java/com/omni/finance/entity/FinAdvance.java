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
 * 项目借支。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_advance")
public class FinAdvance extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String legalEntityCode;
    private Long projectId;
    private String advanceNo;
    private Long applicantUserId;
    private BigDecimal amount;
    private BigDecimal outstandingAmount;
    private String currencyCode;
    private String status;
    private String approvalRef;
    private String paymentRef;
    private String sourceActionId;
    private Long voucherId;
    private String period;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
