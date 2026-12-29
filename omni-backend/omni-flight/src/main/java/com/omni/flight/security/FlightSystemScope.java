package com.omni.flight.security;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;

import java.util.function.Supplier;

/**
 * 运力服务系统级租户上下文切换工具。
 * <p>
 * 供内部接口与定时任务在脱离网关用户身份时显式设置租户上下文，并在结束时恢复原上下文。
 * </p>
 *
 * @author Omni-Stack Team
 */
public final class FlightSystemScope {

    private FlightSystemScope() {
    }

    /**
     * 在指定租户上下文中执行有返回值的操作。
     *
     * @param tenantId 显式租户 ID
     * @param action   业务动作
     * @param <T>      返回类型
     * @return 执行结果
     */
    public static <T> T runAsTenant(Long tenantId, Supplier<T> action) {
        if (tenantId == null || tenantId <= 0) {
            throw new BusinessException(400, "租户 ID 必须为正整数");
        }
        ServiceRequestIdentity previous = null;
        try {
            previous = ServiceIdentityContext.require();
        } catch (BusinessException ignored) {
            // 无前置身份上下文
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "system"));
        try {
            return action.get();
        } finally {
            if (previous != null) {
                ServiceIdentityContext.set(previous);
            } else {
                ServiceIdentityContext.clear();
            }
        }
    }

    /**
     * 在指定租户上下文中执行无返回值的操作。
     *
     * @param tenantId 显式租户 ID
     * @param action   业务动作
     */
    public static void runAsTenantVoid(Long tenantId, Runnable action) {
        runAsTenant(tenantId, () -> {
            action.run();
            return null;
        });
    }
}
