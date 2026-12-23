package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 标准付款条件与账期模板。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_payment_term")
public class FinPaymentTerm extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;
    /** 租户 ID。 */
    private Long tenantId;
    /** 条款编码。 */
    private String termCode;
    /** 条款名称。 */
    private String termName;
    /** 结算模式：PREPAID/CREDIT。 */
    private String settlementMode;
    /** 计算基准：INVOICE_DATE/MONTH_END/STATEMENT_DATE。 */
    private String calcBasis;
    /** 净账期天数。 */
    private Integer netDays;
    /** 宽限天数。 */
    private Integer graceDays;
    /** 是否默认模板。 */
    private Integer isDefault;
    /** 状态。 */
    private Integer status;
    /** 乐观锁版本。 */
    @Version
    private Integer version;
    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
