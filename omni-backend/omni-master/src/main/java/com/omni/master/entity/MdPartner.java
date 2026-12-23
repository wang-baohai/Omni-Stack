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

    /** 统一社会信用代码。 */
    private String creditCode;

    /** 境内外标识：DOMESTIC/OVERSEAS。 */
    private String domicileType;

    /** 简称。 */
    private String shortName;

    /** 助记码。 */
    private String mnemonicCode;

    /** 是否内部客商（我方法人同步）。 */
    private Integer isInternal;

    /** 关联我方法人 ID。 */
    private Long linkedLegalEntityId;

    /** 工商存续状态。 */
    private String enterpriseStatus;

    /** 伙伴分类：DIRECT/AGENT/INTERNAL/INDIVIDUAL。 */
    private String partnerCategory;

    /** 审核态：DRAFT/PENDING/APPROVED/REJECTED/SUSPENDED。 */
    private String approvalStatus;

    /** 运行态：ACTIVE/INACTIVE/ARCHIVED。 */
    private String businessStatus;

    /** 风险态：是否黑名单。 */
    private Integer blacklisted;

    /** 黑名单原因。 */
    private String blacklistReason;

    /** 拉黑时间。 */
    private java.time.LocalDateTime blacklistedTime;

    /** 业务板块标识。 */
    private String businessSegment;

    /** 状态：1 启用，0 停用。 */
    private Integer status;

    /** 乐观锁版本。 */
    @Version
    private Integer version;

    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
