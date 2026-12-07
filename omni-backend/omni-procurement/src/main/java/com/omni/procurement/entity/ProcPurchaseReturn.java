package com.omni.procurement.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 采购退货单。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("proc_purchase_return")
public class ProcPurchaseReturn extends ProcOwnedEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户内退货单号。 */
    private String returnNo;

    /** 采购订单 ID。 */
    private Long poId;

    /** 来源收货单 ID。 */
    private Long receiptId;

    /** 来源收货行 ID。 */
    private Long receiptLineId;

    /** 采购订单行 ID。 */
    private Long poLineId;

    /** 来源收货行的项目快照。 */
    private Long projectId;

    /** 物料 ID。 */
    private Long materialId;

    /** 物料编码快照。 */
    private String materialCode;

    /** 物料名称快照。 */
    private String materialName;

    /** 计量单位快照。 */
    private String unit;

    /** 法人编码快照。 */
    private String legalEntityCode;

    /** 仓库编码快照。 */
    private String warehouseCode;

    /** 退货数量。 */
    private BigDecimal quantity;

    /** 退货原因。 */
    private String reason;

    /** CREDIT/REPLACEMENT。 */
    private String returnType;

    /** REQUESTED/CONFIRMED/REJECTED/CANCELLED。 */
    private String status;

    /** 请求幂等键。 */
    private String requestId;

    /** 库存退回单位成本。 */
    private BigDecimal unitCost;

    /** 库存退回金额。 */
    private BigDecimal value;

    /** 库存退回移动 ID。 */
    private Long inventoryMovementId;

    /** Inventory 确认的原入库或放行移动。 */
    private Long originalMovementId;

    /** Inventory 确认的原收货动作。 */
    private String originalReceiptActionId;

    /** 库存退回确认时间。 */
    private LocalDateTime confirmedTime;
}
