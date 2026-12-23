package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 统一信控资金池。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_credit_pool")
public class FinCreditPool extends BaseEntity {

    @Serial private static final long serialVersionUID = 1L;
    /** 租户 ID。 */
    private Long tenantId;
    /** 资金池编码。 */
    private String poolCode;
    /** 池作用域：ENTITY_SINGLE/ENTITY_SHARED/GROUP_SHARED。 */
    private String poolScope;
    /** 法人编码（共享池为 *）。 */
    private String legalEntityCode;
    /** 伙伴 ID（群组池为 0 或主体伙伴）。 */
    private Long partnerId;
    /** 客商群组 ID。 */
    private Long partnerGroupId;
    /** 币种。 */
    private String currencyCode;
    /** 固定授信额度。 */
    private BigDecimal creditLimit;
    /** 押金额度。 */
    private BigDecimal depositAmount;
    /** 担保额度。 */
    private BigDecimal guaranteeAmount;
    /** 临时额度。 */
    private BigDecimal tempLimit;
    /** 临时额度到期时间。 */
    private LocalDateTime tempLimitExpireTime;
    /** 预收充值余额。 */
    private BigDecimal prepaidBalance;
    /** 在途冻结金额。 */
    private BigDecimal frozenAmount;
    /** 已占用金额。 */
    private BigDecimal occupiedAmount;
    /** 一级预警比例。 */
    private BigDecimal warningRatioL1;
    /** 二级预警比例。 */
    private BigDecimal warningRatioL2;
    /** 信控冻结标志。 */
    private Integer frozenFlag;
    /** 状态。 */
    private Integer status;
    /** 乐观锁版本。 */
    @Version private Integer version;
    /** 逻辑删除标记。 */
    @TableLogic private Integer deleted;
}
