package com.omni.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 与已入账的 Finance 期初凭证对应的库存导入回执。 */
@Data
@TableName("inv_opening_batch")
public class InvOpeningBatch {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String batchKey;
    private Long financeVoucherId;
    private String legalEntityCode;
    private String currencyCode;
    private String warehouseCode;
    private LocalDate openingDate;
    private String payloadSha256;
    private BigDecimal totalQuantity;
    private BigDecimal totalValue;
}
