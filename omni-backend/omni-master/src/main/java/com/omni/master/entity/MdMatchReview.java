package com.omni.master.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 同名或冲突映射复核。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("md_match_review")
public class MdMatchReview extends BaseEntity {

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

    /** 来源名称快照。 */
    private String sourceName;

    /** 候选快照 JSON。 */
    private String candidateJson;

    /** 复核原因。 */
    private String reason;


    /** 状态。 */
    private String status;

    /** 乐观锁版本。 */
    @Version
    private Integer version;

    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
}
