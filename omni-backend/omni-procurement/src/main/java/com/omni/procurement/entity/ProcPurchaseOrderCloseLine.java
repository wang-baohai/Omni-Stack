package com.omni.procurement.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 采购关单行数量快照。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("proc_purchase_order_close_line")
public class ProcPurchaseOrderCloseLine extends ProcTenantEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 关单记录 ID。 */
    private Long closeId;

    /** 采购订单行 ID。 */
    private Long poLineId;

    /** 订购数量。 */
    private BigDecimal orderedQty;

    /** 合格实收数量。 */
    private BigDecimal receivedQty;

    /** 已确认退货数量。 */
    private BigDecimal returnedQty;

    /** 关单时待交数量。 */
    private BigDecimal remainingQty;

    /** 可匹配开票数量。 */
    private BigDecimal invoiceEligibleQty;

    /** 乐观锁版本。 */
    @Version
    private Integer version;

    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
