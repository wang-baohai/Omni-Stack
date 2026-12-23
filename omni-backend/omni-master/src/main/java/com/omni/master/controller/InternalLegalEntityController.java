package com.omni.master.controller;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.master.dto.MasterViews;
import com.omni.master.service.LegalEntityService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 主数据内部法人查询接口。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/master/legal-entities")
@RequiredArgsConstructor
public class InternalLegalEntityController {

    private final LegalEntityService legalEntityService;

    /**
     * 查询法人摘要。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户查询参数
     * @param id             法人 ID
     * @return 法人摘要
     */
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    @GetMapping("/{id}/summary")
    public R<MasterViews.LegalEntitySummaryVO> summary(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long id) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(legalEntityService.internalSummary(tenantId, id));
    }

    /**
     * 校验用户对法人的访问范围。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户查询参数
     * @param userId         用户 ID
     * @param id             法人 ID
     * @return 是否可访问
     */
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    @GetMapping("/{id}/access")
    public R<Boolean> access(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @Positive Long userId,
            @PathVariable @Positive Long id) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(legalEntityService.hasAccess(tenantId, userId, id));
    }

    /**
     * 校验指定用户的财务法人权限。
     *
     * @param headerTenantId  租户请求头
     * @param tenantId        租户查询参数
     * @param userId          可信用户 ID
     * @param legalEntityCode 法人编码
     * @return 财务法人身份
     */
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    @GetMapping("/financial-access")
    public R<MasterViews.FinancialEntityIdentity> financialAccess(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @Positive Long userId,
            @RequestParam @NotBlank @Size(max = 64) String legalEntityCode) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(legalEntityService.financialAccess(tenantId, userId, legalEntityCode));
    }

    /**
     * 按法人编码校验用户访问授权（销售/采购下单法人授权）。
     *
     * @param headerTenantId  租户请求头
     * @param tenantId        租户查询参数
     * @param userId          用户 ID
     * @param legalEntityCode 法人编码
     * @return 是否可访问
     */
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    @GetMapping("/access-by-code")
    public R<Boolean> accessByCode(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @Positive Long userId,
            @RequestParam @NotBlank @Size(max = 64) String legalEntityCode) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(legalEntityService.hasAccessByCode(tenantId, userId, legalEntityCode));
    }

    /**
     * 查询指定用户在指定租户下的可用法人编码列表。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户查询参数
     * @param userId         用户 ID
     * @return 法人编码列表
     */
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    @GetMapping("/authorized-codes")
    public R<List<String>> authorizedCodes(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @Positive Long userId) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(legalEntityService.authorizedCodes(tenantId, userId));
    }

    private void requireSameTenant(Long headerTenantId, Long tenantId) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
    }
}
