package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * TACT 杂费排除规则实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_rule_tact_extra")
public class PrcRuleTactExtra extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String ruleCode;
    private String di;
    private String origin;
    private String dest;
    private String carrierCode;
    private String excludedExtraCodes;
    private String status;
    private String remark;

    @TableLogic
    private Integer deleted;
}
