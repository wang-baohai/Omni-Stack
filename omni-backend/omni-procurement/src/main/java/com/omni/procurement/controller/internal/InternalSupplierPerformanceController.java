package com.omni.procurement.controller.internal;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.procurement.dto.ContractDtos;
import com.omni.procurement.service.SupplierPerformanceService;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Set;

/**
 * 供应商履约内部查询控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/procurement")
@RequiredArgsConstructor
public class InternalSupplierPerformanceController {

    private final SupplierPerformanceService performanceService;

    /**
     * 查询供应商履约摘要。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param supplierId 供应商 ID
     * @param from 起始日期
     * @param to 截止日期
     * @return 履约摘要
     */
    @GetMapping("/suppliers/{supplierId}/performance")
    public R<ContractDtos.PerformanceView> performance(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long supplierId,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate from,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate to) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "procurement-internal"));
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                0L, tenantId, "internal", tenantId, "ALL", Set.of(), null));
        try {
            return R.ok(performanceService.performance(tenantId, supplierId, from, to));
        } finally {
            ServiceDataScopeContext.clear();
            ServiceIdentityContext.clear();
        }
    }
}
