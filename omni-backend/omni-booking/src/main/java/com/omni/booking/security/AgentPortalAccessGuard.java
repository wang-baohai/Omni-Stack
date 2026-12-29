package com.omni.booking.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.entity.BkgAgentPortalUser;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.mapper.BkgAgentPortalUserMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Objects;

/**
 * 代理人门户访问守卫（对齐 omni-srm 门户守卫）：
 * 1) 强制要求当前认证主体具备 {@code CARGO_AGENT} 角色（或 {@code ROLE_CARGO_AGENT}）；
 * 2) 强制校验 {@code bkg_agent_portal_user} 存在 {@code ACTIVE} 映射，并提取权威 agentCode/accAgentCode/vipCode；
 * 3) 校验订舱归属权，防止代理人/大客户越权访问他人数据。
 *
 * @author Omni-Stack Team
 */
@Component
@RequiredArgsConstructor
public class AgentPortalAccessGuard {

    private final BkgAgentPortalUserMapper portalUserMapper;

    /** 解析并验证当前代理人门户权威身份 */
    public BookingDownstreamDtos.AgentPortalProfileVO requireActiveAgent() {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        assertHasCargoAgentRole();

        BkgAgentPortalUser mapping = portalUserMapper.selectOne(new LambdaQueryWrapper<BkgAgentPortalUser>()
                .eq(BkgAgentPortalUser::getUserId, identity.userId())
                .last("LIMIT 1"));
        if (mapping == null || !"ACTIVE".equalsIgnoreCase(mapping.getStatus())) {
            throw new BusinessException(403, "当前账号未绑定有效的代理人门户资格，禁止访问");
        }
        return new BookingDownstreamDtos.AgentPortalProfileVO(
                identity.userId(),
                identity.tenantId(),
                mapping.getAgentPartnerId(),
                mapping.getAgentCode(),
                mapping.getAccAgentCode(),
                mapping.getVipCode(),
                mapping.getStatus());
    }

    /** 校验指定订舱记录归属当前门户代理人（大客户账号同时校验 vipParticipantCode） */
    public void assertOwnsReservation(BookingDownstreamDtos.AgentPortalProfileVO profile, BkgReservation res) {
        if (res == null) {
            throw new BusinessException(404, "订舱记录不存在");
        }
        if (!Objects.equals(profile.agentCode(), res.getOwnParticipantCode())) {
            throw new BusinessException(403, "无权访问其他代理人的订舱记录");
        }
        if (StringUtils.hasText(profile.vipCode())
                && !Objects.equals(profile.vipCode(), res.getVipParticipantCode())) {
            throw new BusinessException(403, "大客户账号无权访问其他大客户的订舱记录");
        }
    }

    private void assertHasCargoAgentRole() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities() == null) {
            throw new BusinessException(403, "缺少代理人门户角色权限");
        }
        boolean hasRole = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(a -> "ROLE_CARGO_AGENT".equalsIgnoreCase(a) || "CARGO_AGENT".equalsIgnoreCase(a));
        if (!hasRole) {
            throw new BusinessException(403, "仅 CARGO_AGENT 角色允许访问代理人门户");
        }
    }
}
