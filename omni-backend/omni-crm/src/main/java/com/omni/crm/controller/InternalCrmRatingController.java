package com.omni.crm.controller;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.crm.service.CrmCustomerRatingService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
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
 * CRM 市场部客户评级内部契约控制器（供 omni-booking 异步评级回写调用）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/crm/customer-rating")
@RequiredArgsConstructor
@PreAuthorize("hasRole('INTERNAL_SERVICE')")
public class InternalCrmRatingController {

    private final CrmCustomerRatingService customerRatingService;

    /** 按代理六字码、航站与 DI 查询客户评级 */
    @GetMapping("/query")
    public R<CrmCustomerRatingService.RatingResult> queryRating(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @NotBlank String agentSixCode,
            @RequestParam @NotBlank String stationCode,
            @RequestParam @NotBlank @Pattern(regexp = "^[DI]$") String di) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "内部调用租户上下文不一致");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "system"));
        try {
            return R.ok(customerRatingService.queryRating(agentSixCode, stationCode, di));
        } finally {
            ServiceIdentityContext.clear();
        }
    }
}
