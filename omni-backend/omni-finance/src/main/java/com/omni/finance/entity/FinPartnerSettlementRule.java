package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 三层继承账期配置。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_partner_settlement_rule")
public class FinPartnerSettlementRule extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;
    /** 租户 ID。 */
    private Long tenantId;
    /** 层级：ENTITY_DEFAULT/PARTNER_DEFAULT/PARTNER_ENTITY。 */
    private String scopeLevel;
    /** 我方法人编码（PARTNER_DEFAULT 为空串）。 */
    private String legalEntityCode;
    /** 伙伴 ID（0 表示全局）。 */
    private Long partnerId;
    /** 付款条件编码。 */
    private String paymentTermCode;
    /** 结算模式。 */
    private String settlementMode;
    /** 账单复核人用户 ID。 */
    private Long statementReviewerUserId;
    /** 是否要求有效合同。 */
    private Integer requireActiveContract;
    /** 是否开启逾期硬拦截。 */
    private Integer overdueBlockEnabled;
    /** 状态。 */
    private Integer status;
    /** 乐观锁版本。 */
    @Version
    private Integer version;
    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
