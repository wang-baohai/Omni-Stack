package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 信控定时对账巡检账本。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_credit_reconciliation_log")
public class FinCreditReconciliationLog extends BaseEntity {

    @Serial private static final long serialVersionUID = 1L;
    /** 租户 ID。 */
    private Long tenantId;
    /** 巡检批次号。 */
    private String runId;
    /** 资金池 ID。 */
    private Long poolId;
    /** 应有冻结金额。 */
    private BigDecimal expectedFrozen;
    /** 实际冻结金额。 */
    private BigDecimal actualFrozen;
    /** 冻结差额。 */
    private BigDecimal frozenDiff;
    /** 应有占用金额。 */
    private BigDecimal expectedOccupied;
    /** 实际占用金额。 */
    private BigDecimal actualOccupied;
    /** 占用差额。 */
    private BigDecimal occupiedDiff;
    /** 告警级别：OK/WARN/CRITICAL。 */
    private String alertLevel;
    /** 详情 JSON。 */
    private String detailJson;
    /** 巡检时间。 */
    private LocalDateTime checkedTime;
}
