package com.omni.master.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 旧来源 ID 映射。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("md_source_mapping")
public class MdSourceMapping extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID。 */
    private Long tenantId;

    /** 来源域。 */
    private String sourceDomain;

    /** 来源类型。 */
    private String sourceType;

    /** 来源 ID。 */
    private String sourceId;

    /** 目标类型：SKU/PARTNER。 */
    private String targetType;

    /** 目标 ID。 */
    private Long targetId;


    /** 状态。 */
    private String status;

    /** 乐观锁版本。 */
    @Version
    private Integer version;

    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
