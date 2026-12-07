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
 * 工艺工序。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_routing_operation")
public class ManufacturingRoutingOperation extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long routingId;
    private Integer operationNo;
    private String operationName;
    private Long workCenterId;
    private BigDecimal setupMinutes;
    private BigDecimal runMinutesPerUnit;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
