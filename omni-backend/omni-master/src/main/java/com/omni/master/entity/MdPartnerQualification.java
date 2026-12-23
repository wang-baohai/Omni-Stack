package com.omni.master.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * 客商通用资质证照。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("md_partner_qualification")
public class MdPartnerQualification extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID。 */
    private Long tenantId;

    /** 伙伴 ID。 */
    private Long partnerId;

    /** 资质类型。 */
    private String qualificationType;

    /** 资质名称。 */
    private String qualificationName;

    /** 资质编号。 */
    private String qualificationNo;

    /** 发证机关。 */
    private String issuingAuthority;

    /** 发证日期。 */
    private LocalDate issueDate;

    /** 到期日期。 */
    private LocalDate expiryDate;

    /** 状态：1 有效，0 失效。 */
    private Integer status;

    /** 乐观锁版本。 */
    @Version
    private Integer version;

    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
