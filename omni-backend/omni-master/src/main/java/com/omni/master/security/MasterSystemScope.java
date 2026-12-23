package com.omni.master.security;

import com.omni.common.core.internal.InternalDataScopeDTO;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;

import java.util.Collections;
import java.util.function.Supplier;

/**
 * 主数据服务系统操作上下文工具。
 * <p>
 * 供内部定时任务、MQ 消费者等脱离 HTTP 请求的场景使用，或内部查询绕过数据权限拦截。
 * </p>
 *
 * @author Omni-Stack Team
 */
public final class MasterSystemScope {

    private MasterSystemScope() {
    }

    /**
     * 在系统级数据权限上下文中执行带返回值的操作。
     *
     * @param tenantId 租户 ID
     * @param action 执行操作
     * @param <T> 返回值类型
     * @return 操作结果
     */
    public static <T> T runAsSystem(Long tenantId, Supplier<T> action) {
        ServiceRequestIdentity previousIdentity = null;
        try {
            previousIdentity = ServiceIdentityContext.require();
        } catch (BusinessException ignored) {
            // 没有先前的上下文
        }
        ServiceDataScopeContext.ScopeInfo previousScope = ServiceDataScopeContext.get();
        MasterLegalEntityScopeContext.ScopeSnapshot previousEntityScope = MasterLegalEntityScopeContext.get();

        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "system"));
        
        InternalDataScopeDTO systemScope = new InternalDataScopeDTO();
        systemScope.setUserId(0L);
        systemScope.setTenantId(tenantId);
        systemScope.setPermissionCode("SYSTEM");
        systemScope.setEffectiveScope("ALL");
        systemScope.setAccessibleUnitIds(Collections.emptySet());
        ServiceDataScopeContext.set(systemScope);

        MasterLegalEntityScopeContext.clear();

        try {
            return action.get();
        } finally {
            if (previousIdentity != null) {
                ServiceIdentityContext.set(previousIdentity);
            } else {
                ServiceIdentityContext.clear();
            }
            if (previousScope != null) {
                ServiceDataScopeContext.set(previousScope);
            } else {
                ServiceDataScopeContext.clear();
            }
            if (previousEntityScope != null) {
                MasterLegalEntityScopeContext.set(previousEntityScope);
            } else {
                MasterLegalEntityScopeContext.clear();
            }
        }
    }

    /**
     * 在系统级数据权限上下文中执行无返回值的操作。
     *
     * @param tenantId 租户 ID
     * @param action 执行操作
     */
    public static void runAsSystem(Long tenantId, Runnable action) {
        runAsSystem(tenantId, () -> {
            action.run();
            return null;
        });
    }
}