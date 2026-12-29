package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 运价分组成员明细实体（按 groupId 外键关联，避免跨类型 groupCode 冲突）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_group_member")
public class PrcGroupMember extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 分组主表 ID */
    private Long groupId;

    /** 成员代码（如机场三字码/代理六字码/特货代码） */
    private String memberCode;

    /** 成员名称 */
    private String memberName;

    /** 成员模式（INCLUDE / EXCLUDE） */
    private String memberMode;

    /** 排序序号 */
    private Integer sortOrder;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
