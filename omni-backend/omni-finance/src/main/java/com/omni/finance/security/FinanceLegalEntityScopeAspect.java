package com.omni.finance.security;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.client.MasterFinancialAccessClient;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 在 {@code ServiceDataScopeAspect}（Order 300）之后执行，为非全量/非租户级数据范围用户
 * 绑定已授权的我方法人编码集合，并在 {@code finally} 中严格恢复/清理。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Aspect
@Order(310)
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omni.service.data-scope", name = "enabled", havingValue = "true")
public class FinanceLegalEntityScopeAspect {

    private final MasterFinancialAccessClient masterFinancialAccessClient;

    /**
     * 绑定当前用户的法人编码范围。
     *
     * @param joinPoint  连接点
     * @param annotation 数据范围注解
     * @return 方法返回值
     * @throws Throwable 业务异常
     */
    @Around("@annotation(annotation)")
    public Object bindLegalEntities(ProceedingJoinPoint joinPoint, ServiceDataScope annotation) throws Throwable {
        ServiceDataScopeContext.ScopeInfo scope = ServiceDataScopeContext.get();
        if (scope == null || "ALL".equals(scope.effectiveScope()) || "TENANT".equals(scope.effectiveScope())) {
            return joinPoint.proceed();
        }
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Set<String> previous = FinanceLegalEntityScopeContext.get();
        try {
            Set<String> codes = loadAuthorizedCodes(identity.tenantId(), identity.userId());
            FinanceLegalEntityScopeContext.set(codes);
            return joinPoint.proceed();
        } finally {
            FinanceLegalEntityScopeContext.set(previous);
        }
    }

    private Set<String> loadAuthorizedCodes(Long tenantId, Long userId) {
        try {
            R<List<String>> response = masterFinancialAccessClient.authorizedCodes(tenantId, tenantId, userId);
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                log.warn("查询用户授权法人编码返回异常，按空集合失败关闭: tenantId={}, userId={}", tenantId, userId);
                return Collections.emptySet();
            }
            return new LinkedHashSet<>(response.getData());
        } catch (FeignException exception) {
            log.warn("查询用户授权法人编码失败: tenantId={}, userId={}, status={}",
                    tenantId, userId, exception.status());
            throw new BusinessException(503, "主数据法人授权服务暂时不可用");
        }
    }
}
