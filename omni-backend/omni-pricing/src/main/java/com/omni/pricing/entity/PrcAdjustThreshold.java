package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 航线运单调整阈值风控实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_adjust_threshold")
public class PrcAdjustThreshold extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String di;
    private String origin;
    private String dest;
    private BigDecimal maxDiscountPct;
    private BigDecimal minUnitPrice;
    private BigDecimal maxAdjustAmount;
    private String currencyCode;
    private String status;
    private String remark;

    @TableLogic
    private Integer deleted;
}
