package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 兜底匹配与互斥协议类型规则实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_rule_bottom_match")
public class PrcRuleBottomMatch extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String ruleCode;
    private String ruleName;
    private String di;
    private String salesPolicyCode;
    private String exclusionAgmTypes;
    private Integer fallbackOrder;
    private String status;
    private String remark;

    @TableLogic
    private Integer deleted;
}
