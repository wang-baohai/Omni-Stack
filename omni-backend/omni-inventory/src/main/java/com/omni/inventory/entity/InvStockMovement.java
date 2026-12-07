package com.omni.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 库存移动流水。 */
@Data
@TableName("inv_stock_movement")
public class InvStockMovement {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String legalEntityCode;
    private Long legalEntityId;
    private Long warehouseId;
    private String warehouseCode;
    private String skuCode;
    private Long skuId;
    private String currencyCode;
    private String batchNo;
    private String movementType;
    private BigDecimal quantity;
    private String movementStatus;
    private BigDecimal unitCost;
    private BigDecimal value;
    private String sourceDomain;
    private String sourceActionId;
    private String sourceDocumentId;
    private String sourceLineId;
    private Long reservationId;
    private Long openingBatchId;
    private String openingBaseUnit;
    private LocalDate openingExpiryDate;
    private Long reversalOfMovementId;
    private String reversalOfSourceActionId;
    private LocalDateTime businessDate;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
