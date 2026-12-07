package com.omni.manufacturing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 在制成本分配。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_cost_allocation")
public class ManufacturingCostAllocation extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long workOrderId;
    private Long completionId;
    private String sourceActionId;
    private String allocationType;
    private BigDecimal allocatedAmount;
    private BigDecimal residualWip;
    private String period;
    private LocalDate businessDate;
    private Long voucherId;
    private String status;
    private String failureMessage;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
