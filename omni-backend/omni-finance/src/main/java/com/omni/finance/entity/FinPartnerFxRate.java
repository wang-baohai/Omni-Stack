package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 客商自定义汇率。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_partner_fx_rate")
public class FinPartnerFxRate extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;
    /** 租户 ID。 */
    private Long tenantId;
    /** 我方法人编码。 */
    private String legalEntityCode;
    /** 伙伴 ID。 */
    private Long partnerId;
    /** 源币种。 */
    private String fromCurrency;
    /** 目标币种。 */
    private String toCurrency;
    /** 汇率（十进制字符串）。 */
    private BigDecimal rate;
    /** 生效起始日。 */
    private LocalDate effectiveFrom;
    /** 生效截止日。 */
    private LocalDate effectiveTo;
    /** 状态。 */
    private Integer status;
    /** 乐观锁版本。 */
    @Version
    private Integer version;
    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
