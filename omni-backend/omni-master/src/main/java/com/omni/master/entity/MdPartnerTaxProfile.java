package com.omni.master.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 客商税务开票档案。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("md_partner_tax_profile")
public class MdPartnerTaxProfile extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID。 */
    private Long tenantId;

    /** 伙伴 ID。 */
    private Long partnerId;

    /** 纳税人识别号。 */
    private String taxNo;

    /** 发票抬头。 */
    private String invoiceTitle;

    /** 纳税人类型：GENERAL/SMALL_SCALE/OVERSEAS。 */
    private String taxpayerType;

    /** 注册地址。 */
    private String registeredAddress;

    /** 注册电话。 */
    private String registeredPhone;

    /** 开户行名称。 */
    private String bankName;

    /** 开户行账号。 */
    private String bankAccountNo;

    /** 发票接收邮箱。 */
    private String invoiceEmail;

    /** 是否默认开票档案。 */
    private Integer defaultFlag;

    /** 状态：1 启用，0 停用。 */
    private Integer status;

    /** 乐观锁版本。 */
    @Version
    private Integer version;

    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
