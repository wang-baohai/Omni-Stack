package com.omni.master.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 客商×我方法人×角色核算绑定。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("md_partner_legal_entity")
public class MdPartnerLegalEntity extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID。 */
    private Long tenantId;

    /** 伙伴 ID。 */
    private Long partnerId;

    /** 我方法人 ID。 */
    private Long legalEntityId;

    /** 我方法人编码。 */
    private String legalEntityCode;

    /** 角色：CUSTOMER/SUPPLIER。 */
    private String roleCode;

    /** 合作状态：ACTIVE/SUSPENDED/TERMINATED。 */
    private String cooperationStatus;

    /** 结算模式：PREPAID/CREDIT。 */
    private String settlementMode;

    /** 付款条件编码。 */
    private String paymentTermCode;

    /** 默认币种。 */
    private String defaultCurrency;

    /** 关键客户核算码。 */
    private String keyAccountCode;

    /** 财务往来核算码。 */
    private String financeAccountCode;

    /** 专属销售/采购归口用户 ID。 */
    private Long ownerUserId;

    /** 专属销售/采购归口组织 ID。 */
    private Long ownerUnitId;

    /** 信控资金池共享模式：ENTITY_SINGLE/ENTITY_SHARED/GROUP_SHARED。 */
    private String creditPoolMode;

    /** 乐观锁版本。 */
    @Version
    private Integer version;

    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
