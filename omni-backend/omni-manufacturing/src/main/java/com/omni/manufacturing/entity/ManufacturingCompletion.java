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
 * 完工入库记录。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_completion")
public class ManufacturingCompletion extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long workOrderId;
    private Long qcResultId;
    private BigDecimal completedQty;
    private Long completedByUserId;
    private String fgBatchNo;
    private BigDecimal unitCost;
    private BigDecimal value;
    private Long movementId;
    private String status;
    private String sourceActionId;
    private LocalDate businessDate;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
