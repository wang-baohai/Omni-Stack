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
 * 工单领料计划。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_issue_plan")
public class ManufacturingIssuePlan extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long workOrderId;
    private Long bomVersionId;
    private Long componentSkuId;
    private String componentSkuCode;
    private String componentSkuName;
    private BigDecimal plannedQty;
    private String unit;
    private String actionKey;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
