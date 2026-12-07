package com.omni.hr.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 考勤。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("hr_attendance")
public class HrAttendance extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long employeeId;
    private LocalDate workDate;
    private String clockIn;
    private String clockOut;
    private BigDecimal hours;
    private String status;
    private String source;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
