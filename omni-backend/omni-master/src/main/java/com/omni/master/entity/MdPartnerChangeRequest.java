package com.omni.master.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 客商变更草稿单。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("md_partner_change_request")
public class MdPartnerChangeRequest extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID。 */
    private Long tenantId;
    /** 伙伴 ID。 */
    private Long partnerId;
    /** 变更单号。 */
    private String requestNo;
    /** 客户端幂等请求 ID。 */
    private String clientRequestId;
    /** 变更类型：ONBOARDING/PROFILE_UPDATE/RENAME/FINANCE_SUPPLEMENT。 */
    private String changeType;
    /** 状态：DRAFT/SUBMITTED/APPROVING/APPROVED/REJECTED/CANCELLED。 */
    private String status;
    /** 变更前快照（JSON）。 */
    private String beforeSnapshotJson;
    /** 变更后快照（JSON）。 */
    private String afterSnapshotJson;
    /** 字段级 Diff（JSON）。 */
    private String diffJson;
    /** 财务审补录内容（JSON）。 */
    private String financeSupplementJson;
    /** 审批尝试次数。 */
    private Integer approvalAttempt;
    /** Workflow 请求 ID。 */
    private String workflowRequestId;
    /** Workflow 业务键。 */
    private String workflowBusinessKey;
    /** Workflow 模型版本 ID。 */
    private Long workflowModelVersionId;
    /** Flowable 流程实例 ID。 */
    private String processInstanceId;
    /** Workflow 启动状态。 */
    private String workflowStartStatus;
    /** Workflow 启动失败诊断。 */
    private String workflowStartError;
    /** 提交人用户 ID（数据权限与 SoD）。 */
    private Long submittedUserId;
    /** 提交人主组织 ID（数据权限）。 */
    private Long submittedUnitId;
    /** 关联我方法人编码（数据权限）。 */
    private String legalEntityCode;
    /** 提交人。 */
    private String submittedBy;
    /** 提交时间。 */
    private LocalDateTime submittedTime;
    /** 完成时间。 */
    private LocalDateTime completedTime;
    /** 驳回或撤回原因。 */
    private String rejectReason;
    /** 乐观锁版本。 */
    @Version
    private Integer version;
    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
