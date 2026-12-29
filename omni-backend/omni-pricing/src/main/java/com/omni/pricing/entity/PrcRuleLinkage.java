package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 多线联动与 Add-on 绑定规则实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_rule_linkage")
public class PrcRuleLinkage extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String ruleCode;
    private String ruleName;
    private String di;
    private String mainOrigin;
    private String mainDest;
    private String addonOrigin;
    private String addonDest;
    private String linkageMode;
    private BigDecimal discountRate;
    private String status;
    private String remark;

    @TableLogic
    private Integer deleted;
}
