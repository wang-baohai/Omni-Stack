package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 盘点第一阶段凭证及待处理子账。 */
@Data
@TableName("fin_stocktake_pending")
public class FinStocktakePending {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long ledgerId;
    private String legalEntityCode;
    private String currencyCode;
    private Long stocktakeId;
    private Long movementId;
    private String warehouseCode;
    private String skuCode;
    private String batchNo;
    private String sourceActionId;
    private String sourceDocumentId;
    private LocalDate businessDate;
    private String periodCode;
    private String direction;
    private BigDecimal bookQty;
    private BigDecimal actualQty;
    private String reason;
    private Long confirmedByUserId;
    private String confirmedBy;
    private LocalDateTime confirmedAt;
    private String inventoryAccountCode;
    private String pendingAccountCode;
    private String ruleVersion;
    private String approvalRef;
    private BigDecimal amount;
    private BigDecimal pendingAmount;
    private Long voucherId;
    private String status;
    private Long activeResolutionId;
    private LocalDate resolutionDate;
    private Long resolutionVoucherId;
    @Version private Integer version;
}
