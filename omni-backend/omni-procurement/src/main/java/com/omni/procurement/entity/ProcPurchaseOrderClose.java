package com.omni.procurement.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 采购订单关单记录。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("proc_purchase_order_close")
public class ProcPurchaseOrderClose extends ProcOwnedEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 采购订单 ID。 */
    private Long poId;

    /** 租户内关单号。 */
    private String closeNo;

    /** 关单原因。 */
    private String reason;

    /** 是否核销未交余量。 */
    private Boolean waivedRemaining;

    /** 关单时间。 */
    private LocalDateTime closedTime;

    /** 实际确认核销及关单的用户。旧快照保留原审计字段。 */
    private Long closedByUserId;
}
