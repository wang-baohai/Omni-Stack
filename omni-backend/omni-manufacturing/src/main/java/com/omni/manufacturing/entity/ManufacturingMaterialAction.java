package com.omni.manufacturing.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 工单物料动作。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_material_action")
public class ManufacturingMaterialAction extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long workOrderId;
    private String actionType;
    private Long componentSkuId;
    private String componentSkuCode;
    private String componentSkuName;
    private BigDecimal plannedQty;
    private BigDecimal actualQty;
    private String batchNo;
    private String warehouseCode;
    private LocalDateTime businessDate;
    private Long movementId;
    private BigDecimal unitCost;
    private BigDecimal value;
    private String status;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String failureMessage;
    private String sourceActionId;
    private String sourceDocumentId;
    private String sourceBusinessDate;
    private String originalIssueActionId;
    private String batchAllocations;
    private Long appliedByUserId;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
