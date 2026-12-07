package com.omni.common.core.internal;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 内部身份选择用户 DTO。
 * <p>仅包含审批身份选择所需字段，并附带主组织名称。</p>
 *
 * @author Omni-Stack Team
 */
@Data
public class InternalIdentityUserDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 用户 ID */
    private Long userId;

    /** 用户名 */
    private String username;

    /** 用户昵称 */
    private String nickname;

    /** 主组织单元 ID */
    private Long unitId;

    /** 主组织单元名称 */
    private String unitName;
}
