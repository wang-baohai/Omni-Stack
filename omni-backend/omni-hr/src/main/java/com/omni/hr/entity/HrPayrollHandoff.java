package com.omni.hr.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 工资交接。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("hr_payroll_handoff")
public class HrPayrollHandoff extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long batchId;
    private String handoffActionId;
    private String requestSha256;
    private BigDecimal totalAmount;
    private String status;
    private Long voucherId;
    private String failureMessage;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
