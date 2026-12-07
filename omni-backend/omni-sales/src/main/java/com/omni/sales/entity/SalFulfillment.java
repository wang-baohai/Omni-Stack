package com.omni.sales.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 销售履约动作。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sal_fulfillment")
public class SalFulfillment extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long orderId;
    private Long orderLineId;
    private Long projectId;
    private String actionType;
    private String actionId;
    private BigDecimal quantity;
    private BigDecimal remainingQuantity;
    private LocalDate businessDate;
    private String status;
    private Long inventoryRefId;
    private String originalActionId;
    private BigDecimal unitCost;
    private BigDecimal value;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
