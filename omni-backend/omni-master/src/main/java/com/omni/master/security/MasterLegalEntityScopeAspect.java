package com.omni.master.security;

import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.master.dto.MasterViews;
import com.omni.master.service.LegalEntityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 在 {@code ServiceDataScopeAspect}（Order 300）之后执行，为非全量/非租户级数据范围用户
 * 绑定已授权的我方法人 ID 与编码快照，并在 {@code finally} 中严格恢复/清理。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Aspect
@Order(310)
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omni.service.data-scope", name = "enabled", havingValue = "true")
public class MasterLegalEntityScopeAspect {

    private final LegalEntityService legalEntityService;

    /**
     * 绑定当前用户的法人范围快照。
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
        MasterLegalEntityScopeContext.ScopeSnapshot previous = MasterLegalEntityScopeContext.get();
        try {
            List<MasterViews.AuthorizedEntityVO> authorized = legalEntityService.authorized();
            Set<Long> ids = new LinkedHashSet<>();
            Set<String> codes = new LinkedHashSet<>();
            if (authorized != null) {
                for (MasterViews.AuthorizedEntityVO entity : authorized) {
                    if (entity.getId() != null) {
                        ids.add(entity.getId());
                    }
                    if (entity.getEntityCode() != null) {
                        codes.add(entity.getEntityCode());
                    }
                }
            }
            MasterLegalEntityScopeContext.set(new MasterLegalEntityScopeContext.ScopeSnapshot(ids, codes));
            return joinPoint.proceed();
        } finally {
            MasterLegalEntityScopeContext.set(previous);
        }
    }
}
