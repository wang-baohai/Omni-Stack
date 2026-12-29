package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 货舱舱门尺寸约束实体（每个货舱强约束至少 1 个舱门）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_actype_cabin_door")
public class FltActypeCabinDoor extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 关联货舱 ID */
    private Long cabinId;

    /** 舱门编码 */
    private String doorCode;

    /** 舱门名称 */
    private String doorName;

    /** 舱门宽度（cm） */
    private Integer doorWidthCm;

    /** 舱门高度（cm） */
    private Integer doorHeightCm;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
