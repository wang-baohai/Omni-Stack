package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 用户营销归属与航线权限绑定实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_user_setting")
public class BkgUserSetting extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long userId;
    private String username;
    private Long marketingOfficeId;
    private Long dataPermissionId;
    private String domainCode;
    private String status;
    @TableLogic private Integer deleted;
}
