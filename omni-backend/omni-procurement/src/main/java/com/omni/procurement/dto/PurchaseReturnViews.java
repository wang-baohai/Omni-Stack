package com.omni.procurement.dto;

import com.omni.common.core.finance.TaxConfigurationContracts;
import com.omni.common.mqlog.posting.StockPostingProjection;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/**
 * 采购退货与按行数量响应 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class PurchaseReturnViews {

    private PurchaseReturnViews() {
    }

    /** 采购退货单。 */
    @Data
    public static class ReturnVO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 主键。 */ private Long id;
        /** 退货单号。 */ private String returnNo;
        /** 请求及库存来源动作键。 */ private String requestId;
        /** 采购订单 ID。 */ private Long poId;
        /** 原收货单 ID。 */ private Long receiptId;
        /** 收货行 ID。 */ private Long receiptLineId;
        /** 采购订单行 ID。 */ private Long poLineId;
        /** 来源行项目 ID。 */ private Long projectId;
        /** 物料编码。 */ private String materialCode;
        /** 物料名称。 */ private String materialName;
        /** 退货数量。 */ private String quantity;
        /** 退货原因。 */ private String reason;
        /** CREDIT/REPLACEMENT。 */ private String returnType;
        /** 状态。 */ private String status;
        /** 库存退回单位成本。 */ private String unitCost;
        /** 库存退回金额。 */ private String value;
        /** 库存移动 ID。 */ private Long inventoryMovementId;
        /** 被冲回的原库存移动 ID。 */ private Long originalMovementId;
        /** 原入库或质检放行的库存动作。 */ private String originalReceiptActionId;
        /** 确认时间。 */ private String confirmedTime;
        /** 退货的库存与财务结果。 */ private List<StockPostingProjection.View> postingResults;
        /** 已关闭原订单的补货单 ID。 */ private Long replacementPoId;
        /** 已关闭原订单的补货单号。 */ private String replacementPoNo;
    }

    /** 采购订单按行可匹配数量。 */
    @Data
    public static class MatchContextVO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 采购订单 ID。 */ private Long poId;
        /** 采购订单号。 */ private String poNo;
        /** 供应商 ID。 */ private Long supplierId;
        /** 币种。 */ private String currencyCode;
        /** 采购订单法人。 */ private String legalEntityCode;
        /** 未结订单切换日。 */ private LocalDate openingDate;
        /** 订单状态。 */ private String status;
        /** 订单行数量。 */ private List<MatchLineVO> lines;
    }

    /** 原退货动作及同一读取快照内的采购匹配范围。 */
    public record ReturnMatchContext(String requestId, String returnNo, String status, Long receiptLineId,
                                     Long movementId, Long originalMovementId,
                                     String originalReceiptActionId, String quantity, String value,
                                     String legalEntityCode, String warehouseCode, String currencyCode,
                                     MatchLineVO line) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 采购订单行数量构成。 */
    @Data
    public static class MatchLineVO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 订单行 ID。 */ private Long poLineId;
        /** 订单行项目 ID。 */ private Long projectId;
        /** 原订单行税务估算与配置。 */ private TaxConfigurationContracts.Snapshot taxSnapshot;
        /** 行号。 */ private Integer lineNo;
        /** 物料编码。 */ private String materialCode;
        /** 计量单位。 */ private String unit;
        /** 订单单价。 */ private String unitPrice;
        /** 订购数量。 */ private String orderedQty;
        /** 已确认合格收货数量。 */ private String receivedQty;
        /** 已确认退货数量。 */ private String returnedQty;
        /** 已请求且尚未收到库存确认的退货数量。 */ private String requestedReturnQty;
        /** 已确认替换退货数量。 */ private String replacementReturnedQty;
        /** 待交数量。 */ private String remainingQty;
        /** 可匹配开票数量。 */ private String invoiceEligibleQty;
    }
}
