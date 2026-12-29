package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 空舱违约金规则实体（固定单价 vs 参考价百分比）。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_penalty_rule")
public class PrcPenaltyRule extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String ruleCode;
    private String ruleName;
    private String di;
    private String origin;
    private String dest;
    private String salesPolicyCode;
    private String calcMode;
    private BigDecimal fixedUnitPrice;
    private BigDecimal refPricePct;
    private BigDecimal graceThresholdPct;
    private String currencyCode;
    private String status;
    private String remark;
    @TableLogic private Integer deleted;
}
