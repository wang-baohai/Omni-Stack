package com.omni.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 库存预留。 */
@Data
@TableName("inv_reservation")
public class InvReservation {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String legalEntityCode;
    private Long warehouseId;
    private String skuCode;
    private BigDecimal quantity;
    private BigDecimal remainingQuantity;
    private String sourceDomain;
    private String sourceActionId;
    private String status;
    private LocalDateTime businessDate;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
