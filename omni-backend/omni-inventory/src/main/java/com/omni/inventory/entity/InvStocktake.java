package com.omni.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 库存盘点差异。 */
@Data
@TableName("inv_stocktake")
public class InvStocktake {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String legalEntityCode;
    private Long warehouseId;
    private String skuCode;
    private BigDecimal bookQty;
    private BigDecimal actualQty;
    private BigDecimal differenceQty;
    private String reason;
    private String status;
    private String sourceDocumentId;
    private String confirmationActionId;
    private Long batchId;
    private String batchNo;
    private Long confirmedByUserId;
    private String confirmedBy;
    private LocalDateTime confirmedAt;
    private BigDecimal bookValue;
    private BigDecimal unitCost;
    private BigDecimal adjustmentValue;
    private String currencyCode;
    private Long movementId;
    private LocalDateTime businessDate;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
