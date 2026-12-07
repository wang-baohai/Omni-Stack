package com.omni.manufacturing.entity;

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
 * 工单工序快照。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_wo_operation")
public class ManufacturingWoOperation extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long workOrderId;
    private Integer operationNo;
    private String operationName;
    private Long workCenterId;
    private BigDecimal setupMinutes;
    private BigDecimal runMinutesPerUnit;
    private String status;
    private BigDecimal confirmedQty;
    private BigDecimal confirmedMinutes;
    private String confirmedActionId;
    private LocalDateTime confirmedAt;
    private Long confirmedByUserId;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
