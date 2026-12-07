package com.omni.hr.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/** 员工主数据。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("hr_employee")
public class HrEmployee extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String employeeNo;
    private String employeeName;
    private String gender;
    private LocalDate birthDate;
    private String idType;
    private String idNumber;
    private String phone;
    private String email;
    private String bankAccount;
    private String status;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
