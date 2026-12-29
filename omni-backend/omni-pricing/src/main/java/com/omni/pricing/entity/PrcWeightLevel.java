package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 重量等级与密度比模板主表实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_weight_level")
public class PrcWeightLevel extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 模板代码 */
    private String levelCode;

    /** 模板名称 */
    private String levelName;

    /** 模板类型（WEIGHT 重量等级 / DENSITY 密度比） */
    private String levelType;

    /** 是否启用 M 最低运费列（1 是 / 0 否） */
    private Integer hasMinCharge;

    /** 国际/国内属性（D / I / ALL） */
    private String di;

    /** 状态（ACTIVE / DISABLED） */
    private String status;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
