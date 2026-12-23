package com.omni.finance.controller.internal;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.finance.dto.PartnerFinanceDtos;
import com.omni.finance.security.FinanceSystemScope;
import com.omni.finance.service.ArService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 财务应收内部只读契约，供主数据停用伙伴前置校验引用。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/finance/ar")
@RequiredArgsConstructor
public class InternalArController {

    private static final String ACTOR = "finance-internal";

    private final ArService arService;

    /**
     * 统计伙伴未清应收数量。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param partnerId      伙伴 ID
     * @return 未清应收数量
     */
    @GetMapping("/open-count-by-partner")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<Long> openCountByPartner(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @Positive Long partnerId) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        return FinanceSystemScope.runAsSystem(tenantId, ACTOR,
                () -> R.ok(arService.openBalanceCountByPartner(tenantId, partnerId)));
    }

    /**
     * 汇总伙伴在指定法人的逾期未清应收并判断是否触发下单拦截。
     *
     * @param headerTenantId  租户请求头
     * @param tenantId        租户参数
     * @param legalEntityCode 我方法人编码
     * @param partnerId       伙伴 ID
     * @return 逾期摘要
     */
    @GetMapping("/overdue-summary")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<PartnerFinanceDtos.OverdueSummaryVO> overdueSummary(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @NotBlank @Size(max = 64) String legalEntityCode,
            @RequestParam @Positive Long partnerId) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        return FinanceSystemScope.runAsSystem(tenantId, ACTOR,
                () -> R.ok(arService.overdueSummary(tenantId, legalEntityCode, partnerId)));
    }
}
