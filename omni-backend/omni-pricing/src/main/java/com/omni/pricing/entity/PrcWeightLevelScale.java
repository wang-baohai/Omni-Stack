package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 密度比（泡重比）分档明细实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_weight_level_scale")
public class PrcWeightLevelScale extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 模板主表 ID */
    private Long levelId;

    /** 密度比代码（如 1:167 / 1:200 / 1:300 / 1:500） */
    private String scaleCode;

    /** 最小密度（kg/m3） */
    private BigDecimal minDensity;

    /** 最大密度（kg/m3，空为无上限） */
    private BigDecimal maxDensity;

    /** 排序序号 */
    private Integer sortOrder;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
