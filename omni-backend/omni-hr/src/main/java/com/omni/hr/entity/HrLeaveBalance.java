package com.omni.hr.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 休假余额。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("hr_leave_balance")
public class HrLeaveBalance extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long employeeId;
    private String leaveType;
    private Integer balanceYear;
    private BigDecimal totalDays;
    private BigDecimal usedDays;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
