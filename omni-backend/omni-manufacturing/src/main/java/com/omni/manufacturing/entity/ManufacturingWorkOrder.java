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
 * 制造工单。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_work_order")
public class ManufacturingWorkOrder extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String legalEntityCode;
    private String workOrderNo;
    private Long sourcePlanLineId;
    private Long productSkuId;
    private String productSkuCode;
    private String productSkuName;
    private Long bomVersionId;
    private BigDecimal quantity;
    private LocalDate dueDate;
    private String status;
    private String confirmedActionId;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
