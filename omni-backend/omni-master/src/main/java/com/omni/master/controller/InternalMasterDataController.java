package com.omni.master.controller;

import com.omni.common.core.finance.InventoryOpeningContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.master.dto.MasterViews;
import com.omni.master.service.MasterDataService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 主数据内部摘要接口。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/master")
@RequiredArgsConstructor
public class InternalMasterDataController {

    private final MasterDataService masterDataService;

    /**
     * SKU 摘要。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param id             SKU ID
     * @return SKU 摘要
     */
    @GetMapping("/skus/{id}/summary")
    public R<MasterViews.SkuVO> skuSummary(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long id) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(masterDataService.internalSkuSummary(tenantId, id));
    }

    /**
     * 解析库存移动使用的法人、SKU 及本位币。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户查询参数
     * @param legalEntityCode 法人编码
     * @param skuCode SKU 编码
     * @return 指定租户的库存主数据标识
     */
    @GetMapping("/inventory-identity")
    public R<MasterViews.InventoryIdentityVO> inventoryIdentity(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @NotBlank @Size(max = 64) String legalEntityCode,
            @RequestParam @NotBlank @Size(max = 64) String skuCode) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(masterDataService.internalInventoryIdentity(tenantId, legalEntityCode, skuCode));
    }

    /** 批量核对同一法人下的库存期初 SKU 与基本单位。 */
    @GetMapping("/inventory-opening-scope")
    public R<InventoryOpeningContracts.MasterScope> inventoryOpeningScope(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @NotBlank @Size(max = 64) String legalEntityCode,
            @RequestParam @Size(min = 1, max = InventoryOpeningContracts.MAX_LINES)
            List<@NotBlank @Size(max = 64) String> skuCodes) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(masterDataService.internalInventoryOpeningScope(tenantId, legalEntityCode, skuCodes));
    }

    /**
     * 伙伴摘要。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param id             伙伴 ID
     * @return 伙伴摘要
     */
    @GetMapping("/partners/{id}/summary")
    public R<MasterViews.PartnerVO> partnerSummary(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long id) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(masterDataService.internalPartnerSummary(tenantId, id));
    }

    /**
     * 按来源键解析映射。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param domain         来源域
     * @param type           来源类型
     * @param sourceId       来源 ID
     * @return 映射
     */
    @GetMapping("/source-mappings/resolve")
    public R<MasterViews.SourceMappingVO> resolveSource(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam String domain,
            @RequestParam String type,
            @RequestParam String sourceId) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(masterDataService.internalResolveSource(tenantId, domain, type, sourceId));
    }

    private void requireSameTenant(Long headerTenantId, Long tenantId) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
    }
}
