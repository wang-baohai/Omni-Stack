package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 订舱变更审批申请单实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_change_request")
public class BkgChangeRequest extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String changeNo;
    private Long resId;
    private Long segmentId;
    private String ownParticipantCode;
    private String changeType;
    private String changeSource;
    private String changeReason;
    private String changeReply;
    private String status;
    private Integer approvalAttempt;
    private Long workflowModelVersionId;
    private String workflowRequestId;
    private String workflowBusinessKey;
    private String workflowStartStatus;
    private String processInstanceId;
    private String requestSnapshotJson;
    private Integer executeSuccess;
    private String executeRemark;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
