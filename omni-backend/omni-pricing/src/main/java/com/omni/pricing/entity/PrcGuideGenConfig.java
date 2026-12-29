package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 指导价分位数自动生成配置实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_guide_gen_config")
public class PrcGuideGenConfig extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String configCode;
    private String di;
    private String origin;
    private String dest;
    private String cargoType;
    private BigDecimal quantilePct;
    private BigDecimal floorRatio;
    private Integer lookbackDays;
    private Integer validityDays;
    private String currencyCode;
    private String status;
    private String remark;

    @TableLogic
    private Integer deleted;
}
