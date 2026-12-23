package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 信控 Append-Only 不可变流水账本。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_credit_ledger")
public class FinCreditLedger extends BaseEntity {

    @Serial private static final long serialVersionUID = 1L;
    /** 租户 ID。 */
    private Long tenantId;
    /** 资金池 ID。 */
    private Long poolId;
    /** 伙伴 ID。 */
    private Long partnerId;
    /** 法人编码。 */
    private String legalEntityCode;
    /** 动作类型。 */
    private String actionType;
    /** 来源类型。 */
    private String sourceType;
    /** 来源 ID。 */
    private Long sourceId;
    /** 来源编号。 */
    private String sourceNo;
    /** 关联应收发票 ID（核销释放与取消回滚精准溯源）。 */
    private Long refInvoiceId;
    /** 来源动作幂等键。 */
    private String sourceActionId;
    /** 动作金额。 */
    private BigDecimal amount;
    /** 授信占用变化。 */
    private BigDecimal creditDelta;
    /** 预收变化。 */
    private BigDecimal prepaidDelta;
    /** 冻结变化。 */
    private BigDecimal frozenDelta;
    /** 占用变化。 */
    private BigDecimal occupiedDelta;
    /** 前后快照 JSON。 */
    private String beforeSnapshotJson;
    /** 后快照 JSON。 */
    private String afterSnapshotJson;
    /** 备注。 */
    private String remark;
}
