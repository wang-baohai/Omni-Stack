package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 包舱公司人员归属实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_charter_company_user")
public class BkgCharterCompanyUser extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long companyId;
    private Long userId;
    private String username;
    @TableLogic private Integer deleted;
}
