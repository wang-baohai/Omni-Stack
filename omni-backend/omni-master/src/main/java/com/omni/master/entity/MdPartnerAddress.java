package com.omni.master.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 客商多用途地址簿。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("md_partner_address")
public class MdPartnerAddress extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID。 */
    private Long tenantId;

    /** 伙伴 ID。 */
    private Long partnerId;

    /** 地址用途：REGISTERED/BILLING/SHIPPING/MAILING。 */
    private String addressType;

    /** 国家/地区代码。 */
    private String countryCode;

    /** 省。 */
    private String province;

    /** 市。 */
    private String city;

    /** 区县。 */
    private String district;

    /** 详细地址。 */
    private String detailAddress;

    /** 邮编。 */
    private String postalCode;

    /** 是否默认地址。 */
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
