package com.omni.hr.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 休假申请。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("hr_leave_request")
public class HrLeaveRequest extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long employeeId;
    private String leaveType;
    private LocalDate startDate;
    private LocalDate endDate;
    private BigDecimal days;
    private String reason;
    private String status;
    private String approvalRef;
    private Long approvalModelVersionId;
    private Long approvalApplicantUserId;
    private Long approvalOrganizationId;
    private Long approvalEmployeeUserId;
    private Long approvalManagerUserId;
    private String approvalLegalEntityCode;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer approvalStartErrorCode;
    private Long approvalDecisionUserId;
    private String approvalDecisionEventId;
    private String sourceActionId;
    private String period;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
