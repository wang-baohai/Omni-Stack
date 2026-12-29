package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 营销域航线数据权限模板实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_data_permission")
public class BkgDataPermission extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String permissionName;
    private String scopeType;
    private String applyDi;
    private String customizedDepts;
    private String customizedOffices;
    private String customizedCities;
    private String status;
    @TableLogic private Integer deleted;
}
