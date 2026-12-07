package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 已批准的账簿试点结算账户绑定。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_bank_statement_account")
public class FinBankStatementAccount extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private String accountCode;
    private String accountReference;
    private String approvalReference;
}
