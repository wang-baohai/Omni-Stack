package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 代理人门户账号映射实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_agent_portal_user")
public class BkgAgentPortalUser extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long userId;
    private Long agentPartnerId;
    private String agentCode;
    private String accAgentCode;
    private String vipCode;
    private String status;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
