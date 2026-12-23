package com.omni.master.controller;

import com.omni.common.core.finance.InventoryOpeningContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.security.MasterSystemScope;
import com.omni.master.service.MasterDataService;
import com.omni.master.service.PartnerCoreService;
import com.omni.master.service.PartnerGroupService;
import com.omni.master.service.PartnerLegalEntityService;
import com.omni.master.service.PartnerProfileService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
    private final PartnerCoreService partnerCoreService;
    private final PartnerLegalEntityService partnerLegalEntityService;
    private final PartnerProfileService partnerProfileService;
    private final PartnerGroupService partnerGroupService;

    /**
     * SKU 摘要。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param id             SKU ID
     * @return SKU 摘要
     */
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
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
     * @param headerTenantId  租户请求头
     * @param tenantId        租户查询参数
     * @param legalEntityCode 法人编码
     * @param skuCode         SKU 编码
     * @return 指定租户的库存主数据标识
     */
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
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
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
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
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    @GetMapping("/partners/{id}/summary")
    public R<MasterViews.PartnerVO> partnerSummary(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long id) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(masterDataService.internalPartnerSummary(tenantId, id));
    }

    /**
     * 查询伙伴在指定我方法人、角色下的绑定与三态/开票/银行快照（下游下单、开票准入校验）。
     *
     * @param headerTenantId  租户请求头
     * @param tenantId        租户参数
     * @param id              伙伴 ID
     * @param legalEntityCode 我方法人编码
     * @param roleCode        角色：CUSTOMER/SUPPLIER
     * @return 绑定与快照视图
     */
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    @GetMapping("/partners/{id}/legal-entity-binding")
    public R<MasterViews.PartnerLegalEntityBindingVO> partnerLegalEntityBinding(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long id,
            @RequestParam @NotBlank @Size(max = 64) String legalEntityCode,
            @RequestParam @NotBlank @Pattern(regexp = "CUSTOMER|SUPPLIER") String roleCode) {
        requireSameTenant(headerTenantId, tenantId);
        return MasterSystemScope.runAsSystem(tenantId, () -> {
            MasterViews.PartnerVO partner = masterDataService.internalPartnerSummary(tenantId, id);
            MasterViews.PartnerLegalEntityVO binding = partnerLegalEntityService.findBinding(
                    tenantId, id, legalEntityCode, roleCode);
            MasterViews.PartnerTaxProfileVO defaultTax = partnerProfileService.defaultTaxProfile(id);
            MasterViews.PartnerBankAccountVO defaultBank = partnerProfileService.defaultBankAccount(id);
            return R.ok(MasterViews.PartnerLegalEntityBindingVO.builder()
                    .partnerId(partner.getId())
                    .partnerCode(partner.getPartnerCode())
                    .partnerName(partner.getPartnerName())
                    .partnerStatus(partner.getStatus())
                    .approvalStatus(partner.getApprovalStatus())
                    .businessStatus(partner.getBusinessStatus())
                    .blacklisted(partner.getBlacklisted())
                    .isInternal(partner.getIsInternal())
                    .legalEntityId(binding == null ? null : binding.getLegalEntityId())
                    .legalEntityCode(legalEntityCode)
                    .roleCode(roleCode)
                    .bound(binding != null)
                    .cooperationStatus(binding == null ? null : binding.getCooperationStatus())
                    .settlementMode(binding == null ? null : binding.getSettlementMode())
                    .paymentTermCode(binding == null ? null : binding.getPaymentTermCode())
                    .creditPoolMode(binding == null ? null : binding.getCreditPoolMode())
                    .creditGroupId(partnerGroupService.resolveCreditGroupRoot(id))
                    .financeAccountCode(binding == null ? null : binding.getFinanceAccountCode())
                    .defaultTaxProfile(defaultTax)
                    .defaultBankAccount(defaultBank)
                    .build());
        });
    }

    /**
     * 批量查询伙伴摘要（最多 100 个）。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param request        批量请求
     * @return 伙伴摘要列表
     */
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    @PostMapping("/partners/batch-summary")
    public R<List<MasterViews.PartnerVO>> partnerBatchSummary(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody MasterRequests.PartnerBatchSummaryRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(partnerCoreService.internalPartnerBatchSummary(tenantId, request.getPartnerIds()));
    }

    /**
     * 统计伙伴在销售与财务侧的在途引用数量。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param id             伙伴 ID
     * @return 引用总数
     */
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    @GetMapping("/partners/{id}/active-reference-count")
    public R<Long> partnerActiveReferenceCount(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long id) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(masterDataService.internalPartnerActiveReferences(tenantId, id));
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
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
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

    /**
     * 查询指定群组根下的所有有效成员伙伴 ID。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param groupId        群组 ID
     * @return 成员伙伴 ID 列表
     */
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    @GetMapping("/partner-groups/{groupId}/member-ids")
    public R<List<Long>> groupMemberIds(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long groupId) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(partnerGroupService.internalGroupMemberIds(tenantId, groupId));
    }

    private void requireSameTenant(Long headerTenantId, Long tenantId) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
    }
}
