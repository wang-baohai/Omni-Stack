package com.omni.hr.security;

import com.omni.common.core.internal.InternalDataScopeDTO;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.datascope.DataScopeResolver;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * 为 {@code hasAnyAuthority} 的 HR 控制器入口绑定权威数据范围，并在 {@code finally} 中清理。
 *
 * @author Omni-Stack Team
 */
@Aspect
@Order(300)
@Component
@RequiredArgsConstructor
public class HrAnyDataScopeAspect {

    private final DataScopeResolver dataScopeResolver;

    /**
     * 解析当前用户命中的首个权限码数据范围并绑定线程上下文。
     *
     * @param joinPoint 连接点
     * @param annotation 候选权限码注解
     * @return 方法结果
     * @throws Throwable 业务异常
     */
    @Around("@annotation(annotation)")
    public Object bindScope(ProceedingJoinPoint joinPoint, HrAnyDataScope annotation) throws Throwable {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        String permissionCode = resolveGrantedPermission(annotation.value());
        try {
            InternalDataScopeDTO scope = dataScopeResolver.resolve(identity, permissionCode);
            if (scope == null
                    || !identity.userId().equals(scope.getUserId())
                    || !identity.tenantId().equals(scope.getTenantId())
                    || !permissionCode.equals(scope.getPermissionCode())
                    || scope.getEffectiveScope() == null) {
                throw new BusinessException(403, "权限服务返回了不一致的数据范围");
            }
            ServiceDataScopeContext.set(scope);
            return joinPoint.proceed();
        } finally {
            ServiceDataScopeContext.clear();
        }
    }

    private String resolveGrantedPermission(String[] candidates) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        Set<String> granted = authentication == null ? Set.of()
                : authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .collect(Collectors.toSet());
        for (String candidate : candidates) {
            if (granted.contains(candidate)) {
                return candidate;
            }
        }
        if (candidates.length > 0) {
            return candidates[candidates.length - 1];
        }
        throw new BusinessException(403, "缺少有效的数据权限声明");
    }
}
