package com.omni.inventory.dto;

import lombok.Builder;
import lombok.Data;

/**
 * C-04 库存移动确认事件。
 * <p>保留原编码与金额字段，附带库存写入时核实的身份和原动作。</p>
 *
 * @author Omni-Stack Team
 */
@Data
@Builder
public class InventoryStockMovementEvent {
    private String eventId;
    private String eventType;
    private Long tenantId;
    private Long legalEntityId;
    private String legalEntityCode;
    private Long warehouseId;
    private String warehouseCode;
    private Long skuId;
    private String skuCode;
    private String batchNo;
    private Long movementId;
    private String movementType;
    private String quantity;
    private String unitCost;
    private String value;
    private String currencyCode;
    private String sourceDomain;
    private String sourceActionId;
    private String sourceDocumentId;
    private String sourceLineId;
    private Long reversalOfMovementId;
    private String reversalOfSourceActionId;
    private String postingContract;
    private String businessDate;
    private Long stocktakeId;
    private String bookQty;
    private String actualQty;
    private String confirmationReason;
    private String confirmedAt;
    private Long confirmedByUserId;
    private String confirmedBy;
}
