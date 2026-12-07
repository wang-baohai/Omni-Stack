package com.omni.workflow.security;

import com.omni.common.core.internal.InternalRoleDTO;
import com.omni.common.workflow.identity.UserGroupLookup;
import com.omni.common.workflow.tenant.TenantInfoHolder;
import com.omni.workflow.client.AuthInternalClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * 基于 RBAC 角色的 Flowable 用户组查询实现。
 * <p>候选组使用 Auth 内部契约读取，可信租户缺失时失败关闭，不扩大查询范围。</p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RbacUserGroupLookup implements UserGroupLookup {

    private final AuthInternalClient authInternalClient;

    /** {@inheritDoc} */
    @Override
    public List<String> getGroupsForUser(String userId) {
        Long tenantId = currentTenantId();
        if (tenantId == null) {
            log.warn("查询 Flowable 候选组缺少可信租户: userId={}", userId);
            return Collections.emptyList();
        }
        try {
            Long id = Long.valueOf(userId);
            List<String> roles = authInternalClient.userRoles(id, tenantId).getData();
            return roles == null ? Collections.emptyList() : roles;
        } catch (RuntimeException e) {
            log.warn("查询 Flowable 候选组失败: userId={}, message={}", userId, e.getMessage());
            return Collections.emptyList();
        }
    }

    /** {@inheritDoc} */
    @Override
    public List<String> getAllGroups() {
        Long tenantId = currentTenantId();
        if (tenantId == null) {
            log.warn("查询 Flowable 候选组列表缺少可信租户");
            return Collections.emptyList();
        }
        try {
            List<InternalRoleDTO> roles = authInternalClient.listRoles(tenantId).getData();
            if (roles == null) {
                return Collections.emptyList();
            }
            return roles.stream().map(InternalRoleDTO::getRoleCode).toList();
        } catch (RuntimeException e) {
            log.warn("查询 Flowable 候选组列表失败: message={}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private Long currentTenantId() {
        String tenantId = TenantInfoHolder.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(tenantId);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
