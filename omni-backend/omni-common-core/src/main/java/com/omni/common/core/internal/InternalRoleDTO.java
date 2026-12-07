package com.omni.common.core.internal;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 内部 API 角色信息 DTO。
 * <p>用于受信任服务读取租户内启用角色，不包含权限明细。</p>
 *
 * @author Omni-Stack Team
 */
@Data
public class InternalRoleDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 角色 ID */
    private Long id;

    /** 租户 ID */
    private Long tenantId;

    /** 角色编码 */
    private String roleCode;

    /** 角色名称 */
    private String roleName;

    /** 数据范围 */
    private String dataScope;
}
