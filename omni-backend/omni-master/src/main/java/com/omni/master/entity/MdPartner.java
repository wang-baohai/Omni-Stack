package com.omni.master.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * ERP 交易伙伴。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("md_partner")
public class MdPartner extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID。 */
    private Long tenantId;

    /** 租户内唯一伙伴编码。 */
    private String partnerCode;

    /** 伙伴名称。 */
    private String partnerName;

    /** 归一化名称。 */
    private String normalizedName;

    /** 伙伴类型：COMPANY/PERSON。 */
    private String partnerType;


    /** 状态：1 启用，0 停用。 */
    private Integer status;

    /** 乐观锁版本。 */
    @Version
    private Integer version;

    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
