package com.omni.finance.service;

import com.omni.common.core.internal.InternalDataScopeDTO;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.client.AuthSecuritySettingsClient;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.internal.ProjectProfitDelegation;
import com.omni.finance.client.ProjectInternalClient;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Objects;

/** 以 Auth 实际权限和 Project 成员范围共同约束 C-18 查询。 */
@Component
@RequiredArgsConstructor
public class ProjectProfitAccess {

    /** 查询项目盈利摘要的既有权限。 */
    public static final String READ = "finance:project-profit:read";

    private final ObjectProvider<AuthSecuritySettingsClient> authClients;
    private final ProjectInternalClient projectClient;

    @Value("${omni.gateway.assertion-secret:}")
    private String assertionSecret;

    /**
     * 从 Gateway 预认证后的请求取当前用户。
     *
     * @param tenantId 当前查询租户
     * @return 已认证的请求身份
     */
    public ServiceRequestIdentity gatewayUser(Long tenantId) {
        ServiceRequestIdentity user = ServiceIdentityContext.require();
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!Objects.equals(tenantId, user.tenantId()) || user.userId() <= 0
                || authentication == null || !authentication.isAuthenticated()
                || !Objects.equals(user.username(), authentication.getName())
                || authentication.getAuthorities().stream().noneMatch(authority -> READ.equals(authority.getAuthority()))) {
            throw denied();
        }
        return user;
    }

    /**
     * 从已通过内部认证的请求取本次委托用户。
     *
     * @param assertion 用户委托签名
     * @param tenantId 当前租户
     * @param projectId 当前项目
     * @param period 当前期间
     * @return 验证后的委托用户
     */
    public ServiceRequestIdentity delegatedUser(String assertion, Long tenantId, Long projectId, String period) {
        return ProjectProfitDelegation.verify(assertionSecret, ProjectProfitDelegation.Audience.FINANCE,
                assertion, tenantId, projectId, period);
    }

    /**
     * 在聚合金额和读取来源之前同时确认权限与项目范围。
     *
     * @param user 已认证的请求用户
     * @param projectId 当前项目
     * @param period 当前期间
     */
    public ProjectInternalClient.PaymentScope requireScope(ServiceRequestIdentity user, Long projectId, String period) {
        if (!granted(user, READ)) {
            throw denied();
        }
        String assertion = ProjectProfitDelegation.issue(assertionSecret,
                ProjectProfitDelegation.Audience.PROJECT, user, projectId, period);
        R<ProjectInternalClient.PaymentScope> result;
        try {
            result = projectClient.profitAccess(user.tenantId(), user.tenantId(), projectId, period, assertion);
        } catch (FeignException exception) {
            if (deniedStatus(exception.status())) {
                throw denied();
            }
            throw projectUnavailable();
        }
        if (result == null || result.getCode() != 200) {
            if (result != null && deniedStatus(result.getCode())) {
                throw denied();
            }
            throw projectUnavailable();
        }
        var scope = result.getData();
        if (scope != null && (!Objects.equals(user.tenantId(), scope.tenantId())
                || !Objects.equals(projectId, scope.projectId()))) {
            throw projectUnavailable();
        }
        return scope;
    }

    /**
     * 通过 Auth 的权限码解析接口查用户的实际授予。
     *
     * @param user 已认证的请求用户
     * @param permission 完整权限码
     * @return 已实际授予该权限
     */
    public boolean granted(ServiceRequestIdentity user, String permission) {
        AuthSecuritySettingsClient client = authClients.getIfAvailable();
        if (client == null) {
            throw authUnavailable();
        }
        R<InternalDataScopeDTO> result;
        try {
            result = client.resolveDataScope(user.userId(), user.tenantId(), permission);
        } catch (FeignException exception) {
            if (deniedStatus(exception.status())) {
                return false;
            }
            throw authUnavailable();
        }
        if (result != null && deniedStatus(result.getCode())) {
            return false;
        }
        if (result == null || result.getCode() != 200 || result.getData() == null) {
            throw authUnavailable();
        }
        InternalDataScopeDTO resolved = result.getData();
        if (!Objects.equals(user.userId(), resolved.getUserId())
                || !Objects.equals(user.tenantId(), resolved.getTenantId())
                || !permission.equals(resolved.getPermissionCode())) {
            throw authUnavailable();
        }
        return true;
    }

    private boolean deniedStatus(int code) {
        return code == 403 || code == 404;
    }

    private BusinessException denied() {
        return new BusinessException(403, "无权查看项目盈利");
    }

    private BusinessException projectUnavailable() {
        return new BusinessException(503, "项目访问范围暂时不可用");
    }

    private BusinessException authUnavailable() {
        return new BusinessException(503, "项目盈利权限暂时不可用");
    }
}
