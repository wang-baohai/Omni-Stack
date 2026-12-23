package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 开票 FIFO 占用与精准红冲分摊。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_credit_invoice_alloc")
public class FinCreditInvoiceAlloc extends BaseEntity {

    @Serial private static final long serialVersionUID = 1L;
    /** 租户 ID。 */
    private Long tenantId;
    /** 资金池 ID。 */
    private Long poolId;
    /** 发票 ID。 */
    private Long invoiceId;
    /** 订单 ID。 */
    private Long orderId;
    /** 订单冻结流水 ID。 */
    private Long orderFreezeLedgerId;
    /** 授信占用额。 */
    private BigDecimal creditOccupied;
    /** 预收占用额。 */
    private BigDecimal prepaidOccupied;
    /** 已红冲授信额。 */
    private BigDecimal reversedCredit;
    /** 已红冲预收额。 */
    private BigDecimal reversedPrepaid;
    /** 已核销释放授信额。 */
    private BigDecimal releasedCredit;
    /** 已核销释放预收额。 */
    private BigDecimal releasedPrepaid;
    /** 状态：OPEN/PARTIAL/SETTLED。 */
    private String status;
    /** 乐观锁版本。 */
    @Version private Integer version;
}
