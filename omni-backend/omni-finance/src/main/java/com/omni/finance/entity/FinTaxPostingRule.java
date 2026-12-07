package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 外部票据专用会计规则明细，主键为财务规则版本 ID。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_tax_posting_rule")
public class FinTaxPostingRule extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private String providerCode;
    private String inputAccountCode;
    private String outputAccountCode;
    private String approvalRef;
}
