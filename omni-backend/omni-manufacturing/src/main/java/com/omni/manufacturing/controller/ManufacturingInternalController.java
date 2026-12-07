package com.omni.manufacturing.controller;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.manufacturing.dto.ManufacturingExecutionDtos;
import com.omni.manufacturing.service.ManufacturingExecutionService;
import com.omni.manufacturing.service.ManufacturingWipService;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 制造内部接口控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/manufacturing")
@RequiredArgsConstructor
public class ManufacturingInternalController {

    private final ManufacturingExecutionService executionService;
    private final ManufacturingWipService wipService;

    /**
     * 在制材料成本汇总（C-20）。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param period 期间，yyyy-MM
     * @param legalEntityCode 法人编码，缺省为历史租户汇总
     * @param asOfDate 含当日的业务截止，法人模式缺省为月末
     * @return 在制汇总
     */
    @GetMapping("/wip-summary")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<ManufacturingExecutionDtos.WipSummaryView> wipSummary(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam String period,
            @RequestParam(required = false) String legalEntityCode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        if (legalEntityCode == null && asOfDate != null) {
            throw new BusinessException(400, "指定在制截止日期时需要法人编码");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "manufacturing-internal"));
        try {
            return R.ok(legalEntityCode == null ? executionService.wipSummary(tenantId, period)
                    : wipService.summary(tenantId, legalEntityCode, period, asOfDate));
        } finally {
            ServiceIdentityContext.clear();
        }
    }
}
