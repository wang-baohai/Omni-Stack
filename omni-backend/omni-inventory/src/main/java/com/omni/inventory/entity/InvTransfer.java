package com.omni.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 库存内部调拨。 */
@Data
@TableName("inv_transfer")
public class InvTransfer {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String legalEntityCode;
    private Long fromWarehouseId;
    private Long toWarehouseId;
    private String skuCode;
    private BigDecimal quantity;
    private BigDecimal unitCost;
    private BigDecimal value;
    private String sourceActionId;
    private String status;
    private BigDecimal receivedQuantity;
    private LocalDateTime businessDate;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
