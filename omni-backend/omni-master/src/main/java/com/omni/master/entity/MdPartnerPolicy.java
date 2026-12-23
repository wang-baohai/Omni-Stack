package com.omni.master.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 客商治理策略。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("md_partner_policy")
public class MdPartnerPolicy extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID。 */
    private Long tenantId;
    /** 业务板块。 */
    private String businessSegment;
    /** 角色：CUSTOMER/SUPPLIER/ALL。 */
    private String roleCode;
    /** 客商分类：DIRECT/AGENT/INTERNAL/INDIVIDUAL/ALL。 */
    private String partnerCategory;
    /** 审批模式：EXEMPT/SINGLE_STAGE/TWO_STAGE。 */
    private String approvalMode;
    /** 流程分类。 */
    private String workflowCategory;
    /** 提交前必须具备的资料清单（JSON）。 */
    private String requiredBeforeSubmitJson;
    /** 触发重审的字段清单（JSON）。 */
    private String reapprovalTriggerFieldsJson;
    /** 内部客商是否免审。 */
    private Integer exemptInternalPartner;
    /** 是否启用信控。 */
    private Integer creditControlEnabled;
    /** 状态：1 启用，0 停用。 */
    private Integer status;
    /** 乐观锁版本。 */
    @Version
    private Integer version;
    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
