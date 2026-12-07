package com.omni.hr.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 员工与账号映射。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("hr_account_mapping")
public class HrAccountMapping extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long employeeId;
    private Long userId;
    private String status;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
