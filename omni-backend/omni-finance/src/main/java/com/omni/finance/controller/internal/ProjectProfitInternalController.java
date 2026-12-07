package com.omni.finance.controller.internal;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.internal.ProjectProfitDelegation;
import com.omni.finance.dto.ProjectFinanceDtos;
import com.omni.finance.service.ProjectFinanceService;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目盈利内部接口（C-18）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/finance")
@RequiredArgsConstructor
public class ProjectProfitInternalController {

    private final ProjectFinanceService projectFinanceService;

    /**
     * 查询项目盈利。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param projectId 项目 ID
     * @param period 期间 yyyy-MM
     * @param delegation 绑定本次查询的用户委托
     * @return 盈利视图
     */
    @GetMapping("/project-profit")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<ProjectFinanceDtos.ProfitView> profit(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @Positive Long projectId,
            @RequestParam String period,
            @RequestHeader(value = ProjectProfitDelegation.HEADER, required = false) String delegation) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        return R.ok(projectFinanceService.delegatedProfit(tenantId, projectId, period, delegation));
    }
}
