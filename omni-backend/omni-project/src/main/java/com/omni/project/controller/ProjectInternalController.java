package com.omni.project.controller;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.internal.ProjectProfitDelegation;
import com.omni.project.dto.ProjectDtos;
import com.omni.project.service.ProjectService;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

/**
 * 项目内部接口控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/project")
@RequiredArgsConstructor
public class ProjectInternalController {

    private final ProjectService projectService;

    @Value("${omni.gateway.assertion-secret:}")
    private String assertionSecret;

    /**
     * 核对委托用户的项目范围并返回权威财务归属。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param projectId 项目 ID
     * @param period 委托查询期间
     * @param delegation 内部用户委托
     * @return 访问校验结果
     */
    @GetMapping("/profit-access")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<ProjectDtos.ProjectScope> profitAccess(@RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId, @RequestParam @Positive Long projectId, @RequestParam String period,
            @RequestHeader(value = ProjectProfitDelegation.HEADER, required = false) String delegation) {
        return delegatedScope(headerTenantId, tenantId, projectId, period, delegation,
                ProjectProfitDelegation.Audience.PROJECT);
    }

    /**
     * 核对付款岗位在源项目中的范围并返回项目财务归属。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param projectId 源项目 ID
     * @param period 委托使用期间
     * @param delegation 已签名的付款用户委托
     * @return 同一项目的法人、币种和状态
     */
    @GetMapping("/payment-access")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<ProjectDtos.ProjectScope> paymentAccess(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId, @RequestParam @Positive Long projectId,
            @RequestParam String period,
            @RequestHeader(value = ProjectProfitDelegation.PAYMENT_HEADER, required = false) String delegation) {
        return delegatedScope(headerTenantId, tenantId, projectId, period, delegation,
                ProjectProfitDelegation.Audience.PROJECT_PAYMENT);
    }

    /** 核对单据经办人的项目范围，只接受用于单据行归属的委托。 */
    @GetMapping("/order-access")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<ProjectDtos.ProjectScope> orderAccess(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId, @RequestParam @Positive Long projectId,
            @RequestParam String period,
            @RequestHeader(value = ProjectProfitDelegation.ORDER_HEADER, required = false) String delegation) {
        return delegatedScope(headerTenantId, tenantId, projectId, period, delegation,
                ProjectProfitDelegation.Audience.PROJECT_ORDER);
    }

    private R<ProjectDtos.ProjectScope> delegatedScope(Long headerTenantId, Long tenantId, Long projectId,
                                                       String period, String delegation,
                                                       ProjectProfitDelegation.Audience audience) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        ServiceRequestIdentity identity = ProjectProfitDelegation.verify(assertionSecret, audience,
                delegation, tenantId, projectId, period);
        ServiceIdentityContext.set(identity);
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                identity.userId(), tenantId, "internal:project:scope", null, "ALL", Set.of(), 0L));
        try {
            return R.ok(projectService.projectScope(projectId));
        } finally {
            ServiceDataScopeContext.clear();
            ServiceIdentityContext.clear();
        }
    }

    /**
     * 查询已确认工时费用（C-17）。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param period 期间 yyyy-MM
     * @param afterId 游标，可空
     * @return 确认工时费用
     */
    @GetMapping("/confirmed-timesheets")
    public R<ProjectDtos.ConfirmedTimesheetList> confirmedTimesheets(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam String period,
            @RequestParam(required = false) Long afterId) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "project-internal"));
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                0L, tenantId, "internal:project:confirmed-timesheets", null, "ALL", Set.of(), 0L));
        try {
            return R.ok(projectService.confirmedTimesheets(tenantId, period, afterId));
        } finally {
            ServiceDataScopeContext.clear();
            ServiceIdentityContext.clear();
        }
    }
}
