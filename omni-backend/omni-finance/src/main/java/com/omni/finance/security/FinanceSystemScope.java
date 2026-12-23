package com.omni.finance.security;

import com.omni.common.core.internal.InternalDataScopeDTO;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;

import java.util.Set;
import java.util.function.Supplier;

/**
 * 财务服务内部/定时任务/MQ 消费线程的租户与数据权限上下文切换工具。
 * <p>执行完毕后在 {@code finally} 中严格恢复调用前快照，避免破坏外层请求或泄漏 ThreadLocal。</p>
 *
 * @author Omni-Stack Team
 */
public final class FinanceSystemScope {

    private FinanceSystemScope() {
    }

    /**
     * 在指定租户的系统全量数据范围下执行操作并返回值。
     *
     * @param tenantId 租户 ID
     * @param actor    系统执行者标识
     * @param action   业务动作
     * @param <T>      返回类型
     * @return 动作结果
     */
    public static <T> T runAsSystem(Long tenantId, String actor, Supplier<T> action) {
        ServiceRequestIdentity previousIdentity = currentIdentityOrNull();
        ServiceDataScopeContext.ScopeInfo previousScope = ServiceDataScopeContext.get();
        Set<String> previousEntities = FinanceLegalEntityScopeContext.get();
        try {
            ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, actor));
            InternalDataScopeDTO systemScope = new InternalDataScopeDTO();
            systemScope.setUserId(0L);
            systemScope.setTenantId(tenantId);
            systemScope.setPermissionCode("SYSTEM");
            systemScope.setEffectiveScope("ALL");
            ServiceDataScopeContext.set(systemScope);
            FinanceLegalEntityScopeContext.clear();
            return action.get();
        } finally {
            restore(previousIdentity, previousScope, previousEntities);
        }
    }

    /**
     * 在指定租户的系统全量数据范围下执行无返回值操作。
     *
     * @param tenantId 租户 ID
     * @param actor    系统执行者标识
     * @param action   业务动作
     */
    public static void runAsSystem(Long tenantId, String actor, Runnable action) {
        runAsSystem(tenantId, actor, () -> {
            action.run();
            return null;
        });
    }

    private static void restore(ServiceRequestIdentity previousIdentity,
                                ServiceDataScopeContext.ScopeInfo previousScope,
                                Set<String> previousEntities) {
        if (previousIdentity == null) {
            ServiceIdentityContext.clear();
        } else {
            ServiceIdentityContext.set(previousIdentity);
        }
        if (previousScope == null) {
            ServiceDataScopeContext.clear();
        } else {
            ServiceDataScopeContext.set(previousScope);
        }
        FinanceLegalEntityScopeContext.set(previousEntities);
    }

    private static ServiceRequestIdentity currentIdentityOrNull() {
        try {
            return ServiceIdentityContext.require();
        } catch (BusinessException ignored) {
            return null;
        }
    }
}
