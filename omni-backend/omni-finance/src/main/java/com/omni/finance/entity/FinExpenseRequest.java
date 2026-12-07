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
 * 项目费用申请。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_expense_request")
public class FinExpenseRequest extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String legalEntityCode;
    private Long projectId;
    private String expenseNo;
    private Long applicantUserId;
    private String expenseType;
    private BigDecimal amount;
    private String currencyCode;
    private String description;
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
