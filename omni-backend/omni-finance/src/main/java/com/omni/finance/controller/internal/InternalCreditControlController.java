package com.omni.finance.controller.internal;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.finance.dto.CreditDtos;
import com.omni.finance.metrics.CreditMetrics;
import com.omni.finance.security.FinanceSystemScope;
import com.omni.finance.service.CreditControlService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 信控内部接口（供 omni-sales 下单预检与冻结/解冻调用）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/finance/credit")
@RequiredArgsConstructor
public class InternalCreditControlController {

    private static final String ACTOR = "sales-internal";

    private final CreditControlService creditControlService;
    private final CreditMetrics creditMetrics;

    /** 下单前信控预检。 */
    @PostMapping("/precheck")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<CreditDtos.PrecheckResult> precheck(
            @RequestHeader("X-Tenant-Id") @Positive Long tenantId,
            @Valid @RequestBody CreditDtos.PrecheckCommand command) {
        assertTenantMatches(tenantId, command.getTenantId());
        return FinanceSystemScope.runAsSystem(tenantId, ACTOR, () -> {
            CreditDtos.PrecheckResult result = creditControlService.precheck(command);
            creditMetrics.operation("precheck", result.isAllowed() ? "success" : "rejected");
            return R.ok(result);
        });
    }

    /** 预检并冻结订单净额。 */
    @PostMapping("/precheck-and-freeze")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<CreditDtos.FreezeResult> precheckAndFreeze(
            @RequestHeader("X-Tenant-Id") @Positive Long tenantId,
            @Valid @RequestBody CreditDtos.FreezeCommand command) {
        assertTenantMatches(tenantId, command.getTenantId());
        return FinanceSystemScope.runAsSystem(tenantId, ACTOR, () -> {
            CreditDtos.FreezeResult result = creditControlService.precheckAndFreeze(command);
            creditMetrics.operation("freeze", result.isAllowed() ? "success" : "rejected");
            return R.ok(result);
        });
    }

    /** 冻结订单净额。 */
    @PostMapping("/freeze")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<CreditDtos.FreezeResult> freeze(
            @RequestHeader("X-Tenant-Id") @Positive Long tenantId,
            @Valid @RequestBody CreditDtos.FreezeCommand command) {
        assertTenantMatches(tenantId, command.getTenantId());
        return FinanceSystemScope.runAsSystem(tenantId, ACTOR, () -> {
            CreditDtos.FreezeResult result = creditControlService.freeze(command);
            creditMetrics.operation("freeze", result.isAllowed() ? "success" : "rejected");
            return R.ok(result);
        });
    }

    /** 解冻订单净额。 */
    @PostMapping("/unfreeze")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<CreditDtos.FreezeResult> unfreeze(
            @RequestHeader("X-Tenant-Id") @Positive Long tenantId,
            @Valid @RequestBody CreditDtos.FreezeCommand command) {
        assertTenantMatches(tenantId, command.getTenantId());
        return FinanceSystemScope.runAsSystem(tenantId, ACTOR, () -> {
            CreditDtos.FreezeResult result = creditControlService.unfreeze(command);
            creditMetrics.operation("unfreeze", result.isAllowed() ? "success" : "rejected");
            return R.ok(result);
        });
    }

    private void assertTenantMatches(Long headerTenantId, Long bodyTenantId) {
        if (bodyTenantId != null && !headerTenantId.equals(bodyTenantId)) {
            throw new BusinessException(403, "请求头与请求体的租户 ID 不一致");
        }
    }
}
