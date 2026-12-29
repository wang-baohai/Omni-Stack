package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 重量等级分界点明细实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_weight_level_item")
public class PrcWeightLevelItem extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 模板主表 ID */
    private Long levelId;

    /** 分界点代码（M / N / Q45 / Q100 / Q300 / Q500 / Q1000） */
    private String breakCode;

    /** 最小重量（kg） */
    private BigDecimal minWeight;

    /** 最大重量（kg，空为无上限） */
    private BigDecimal maxWeight;

    /** 排序序号 */
    private Integer sortOrder;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
