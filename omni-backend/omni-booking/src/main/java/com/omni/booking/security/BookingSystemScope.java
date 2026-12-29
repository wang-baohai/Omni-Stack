package com.omni.booking.security;

import com.omni.common.core.internal.InternalDataScopeDTO;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;

import java.util.Collections;
import java.util.function.Supplier;

/**
 * 订舱服务系统级租户与数据权限上下文切换工具（供定时任务、MQ 消费端及门户内部查询使用）。
 *
 * @author Omni-Stack Team
 */
public final class BookingSystemScope {

    private BookingSystemScope() {
    }

    /**
     * 在显式租户 + 系统 ALL 数据权限上下文中执行带返回值操作，并在 finally 恢复/清理上下文。
     *
     * @param tenantId 显式租户 ID
     * @param action   业务动作
     * @param <T>      返回类型
     * @return 执行结果
     */
    public static <T> T runAsSystem(Long tenantId, Supplier<T> action) {
        if (tenantId == null || tenantId <= 0) {
            throw new BusinessException(400, "租户 ID 必须为正整数");
        }
        ServiceRequestIdentity prevIdentity = null;
        try {
            prevIdentity = ServiceIdentityContext.require();
        } catch (BusinessException ignored) {
            // 无前置身份
        }
        ServiceDataScopeContext.ScopeInfo prevScope = ServiceDataScopeContext.get();

        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "system"));
        InternalDataScopeDTO sysScope = new InternalDataScopeDTO();
        sysScope.setUserId(0L);
        sysScope.setTenantId(tenantId);
        sysScope.setPermissionCode("SYSTEM");
        sysScope.setEffectiveScope("ALL");
        sysScope.setAccessibleUnitIds(Collections.emptySet());
        ServiceDataScopeContext.set(sysScope);
        try {
            return action.get();
        } finally {
            if (prevIdentity != null) {
                ServiceIdentityContext.set(prevIdentity);
            } else {
                ServiceIdentityContext.clear();
            }
            if (prevScope != null) {
                ServiceDataScopeContext.set(prevScope);
            } else {
                ServiceDataScopeContext.clear();
            }
        }
    }

    /** 在系统级上下文中执行无返回值操作 */
    public static void runAsSystemVoid(Long tenantId, Runnable action) {
        runAsSystem(tenantId, () -> {
            action.run();
            return null;
        });
    }
}
