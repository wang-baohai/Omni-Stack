package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 特货代码分组实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_spl_group")
public class BkgSplGroup extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String groupCode;
    private String groupName;
    private String splCodes;
    private Integer sort;
    private String status;
    @TableLogic private Integer deleted;
}
