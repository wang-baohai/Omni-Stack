package com.omni.manufacturing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * BOM 组成件。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_bom_line")
public class ManufacturingBomLine extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long bomId;
    private Integer lineNo;
    private Long componentSkuId;
    private String componentSkuCode;
    private String componentSkuName;
    private BigDecimal quantity;
    private BigDecimal lossRate;
    private String unit;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
