package com.omni.common.core.internal;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 内部审批候选人解析请求。
 * <p>租户由调用方显式传入，范围模式与既有工作流配置保持一致。</p>
 *
 * @author Omni-Stack Team
 */
@Data
public class InternalCandidateRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 角色编码 */
    private String roleCode;

    /** 范围模式：SAME_UNIT、UNIT_AND_BELOW、CHILDREN_ONLY、ABSOLUTE_UNIT */
    private String scopeMode;

    /** 锚点组织单元 ID */
    private Long unitId;

    /** 绝对组织单元 ID 列表 */
    private List<Long> unitIds;
}
