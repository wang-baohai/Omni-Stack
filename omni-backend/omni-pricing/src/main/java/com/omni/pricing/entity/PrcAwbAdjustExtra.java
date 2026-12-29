package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 运单调整关联杂费明细实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_awb_adjust_extra")
public class PrcAwbAdjustExtra extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long adjustId;
    private String extraCode;
    private String chargeUnit;
    private BigDecimal amount;
    private String currencyCode;
    private String remark;

    @TableLogic
    private Integer deleted;
}
