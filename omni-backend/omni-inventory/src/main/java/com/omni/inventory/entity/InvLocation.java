package com.omni.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 仓库库位。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_location")
public class InvLocation extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long warehouseId;
    private String locationCode;
    private String locationName;
    private Integer status;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
