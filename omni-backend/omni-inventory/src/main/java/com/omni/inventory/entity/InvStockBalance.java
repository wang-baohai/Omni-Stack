package com.omni.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 库存余额。 */
@Data
@TableName("inv_stock_balance")
public class InvStockBalance {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String legalEntityCode;
    private Long warehouseId;
    private String skuCode;
    private BigDecimal pendingQty;
    private BigDecimal availableQty;
    private BigDecimal rejectedQty;
    private BigDecimal reservedQty;
    private BigDecimal value;
    private BigDecimal avgCost;
    @Version
    private Integer version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
