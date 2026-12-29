package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 算价匹配优先级配置实体（1-20）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_rule_match_priority")
public class PrcRuleMatchPriority extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String ruleCode;
    private String ruleName;
    private String di;
    private String policyType;
    private Integer priorityOrder;
    private String agmRuleMode;
    private String status;
    private String remark;

    @TableLogic
    private Integer deleted;
}
