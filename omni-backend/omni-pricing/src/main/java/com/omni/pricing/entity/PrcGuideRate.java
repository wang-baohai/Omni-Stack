package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 销售指导价实体（支持手工维护与分位数自动滚动生成）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_guide_rate")
public class PrcGuideRate extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String guideNo;
    private String di;
    private String origin;
    private String dest;
    private String cargoType;
    private String breakCode;
    private BigDecimal weightBreak;
    private BigDecimal guidePrice;
    private BigDecimal minGuidePrice;
    private String currencyCode;
    private String periodCode;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private String sourceType;
    private String status;
    private String remark;

    @TableLogic
    private Integer deleted;
}
