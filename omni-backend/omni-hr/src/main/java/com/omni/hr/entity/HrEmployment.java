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

/** 雇佣关系。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("hr_employment")
public class HrEmployment extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long employeeId;
    private String legalEntityCode;
    private Long departmentId;
    private String positionName;
    private Long managerUserId;
    private LocalDate hireDate;
    private LocalDate leaveDate;
    private String employmentStatus;
    private BigDecimal baseSalary;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
