package com.omni.master.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartner;
import com.omni.master.service.MasterDataService;
import com.omni.master.service.PartnerGovernanceService;
import com.omni.master.service.PartnerGroupService;
import com.omni.master.service.PartnerLegalEntityService;
import com.omni.master.service.PartnerProfileService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 交易伙伴控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/master/partners")
@RequiredArgsConstructor
public class PartnerController {

    private final MasterDataService masterDataService;
    private final PartnerLegalEntityService partnerLegalEntityService;
    private final PartnerProfileService partnerProfileService;
    private final PartnerGroupService partnerGroupService;
    private final PartnerGovernanceService partnerGovernanceService;

    /**
     * 分页查询伙伴。
     *
     * @param query 查询条件
     * @return 伙伴分页
     */
    @GetMapping("/list")
    @PreAuthorize("hasAuthority('master:partner:list')")
    public R<PageResult<MasterViews.PartnerVO>> list(@Valid MasterRequests.PartnerQuery query) {
        return R.ok(masterDataService.pagePartners(query));
    }

    /**
     * 查询伙伴详情。
     *
     * @param id 伙伴 ID
     * @return 伙伴详情
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('master:partner:list')")
    public R<MasterViews.PartnerVO> get(@PathVariable @Positive Long id) {
        return R.ok(masterDataService.getPartner(id));
    }

    /**
     * 客商 360 汇总：主档 + 角色 + 法人绑定 + 默认开票/银行/注册地址 + 信用共享群组。
     *
     * @param id 伙伴 ID
     * @return 汇总视图
     */
    @ServiceDataScope(permissionCode = "master:partner:list")
    @GetMapping("/{id}/overview")
    @PreAuthorize("hasAuthority('master:partner:list')")
    public R<MasterViews.PartnerOverviewVO> overview(@PathVariable @Positive Long id) {
        MasterViews.PartnerVO partner = masterDataService.getPartner(id);
        var bindings = partnerLegalEntityService.listByPartner(id);
        var addresses = partnerProfileService.listAddresses(id);
        MasterViews.PartnerAddressVO registered = addresses.stream()
                .filter(address -> "REGISTERED".equals(address.getAddressType()))
                .filter(address -> Integer.valueOf(1).equals(address.getDefaultFlag()))
                .findFirst()
                .orElseGet(() -> addresses.stream()
                        .filter(address -> "REGISTERED".equals(address.getAddressType()))
                        .findFirst().orElse(null));
        return R.ok(MasterViews.PartnerOverviewVO.builder()
                .partner(partner)
                .legalEntityBindings(bindings)
                .defaultTaxProfile(partnerProfileService.defaultTaxProfile(id))
                .defaultBankAccount(partnerProfileService.defaultBankAccount(id))
                .registeredAddress(registered)
                .creditGroupId(partnerGroupService.resolveCreditGroupRoot(id))
                .build());
    }

    /**
     * 新建伙伴。
     *
     * @param request 新建请求
     * @return 伙伴详情
     */
    @PostMapping
    @PreAuthorize("hasAuthority('master:partner:create')")
    @OperLog(module = "主数据-伙伴", operType = OperType.CREATE,
            entityClass = MdPartner.class, idExpr = "#result.data.id")
    public R<MasterViews.PartnerVO> create(@Valid @RequestBody MasterRequests.PartnerCreateRequest request) {
        return R.ok(masterDataService.createPartner(request));
    }

    /**
     * 修改伙伴。
     *
     * @param id      伙伴 ID
     * @param request 修改请求
     * @return 伙伴详情
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('master:partner:update')")
    @OperLog(module = "主数据-伙伴", operType = OperType.UPDATE,
            entityClass = MdPartner.class, idExpr = "#id")
    public R<MasterViews.PartnerVO> update(@PathVariable @Positive Long id,
                                           @Valid @RequestBody MasterRequests.PartnerUpdateRequest request) {
        return R.ok(masterDataService.updatePartner(id, request));
    }

    /**
     * 增加伙伴角色。
     *
     * @param id      伙伴 ID
     * @param request 角色请求
     * @return 伙伴详情
     */
    @PostMapping("/{id}/roles")
    @PreAuthorize("hasAuthority('master:partner:role')")
    @OperLog(module = "主数据-伙伴", operType = OperType.UPDATE,
            entityClass = MdPartner.class, idExpr = "#id")
    public R<MasterViews.PartnerVO> addRole(@PathVariable @Positive Long id,
                                            @Valid @RequestBody MasterRequests.PartnerRoleRequest request) {
        return R.ok(masterDataService.addPartnerRole(id, request));
    }

    /**
     * 独立拉黑命令：仅操作 blacklisted 开关，不改变经营/审核状态。
     *
     * @param id      伙伴 ID
     * @param request 拉黑请求
     * @return 伙伴详情
     */
    @PostMapping("/{id}/blacklist")
    @PreAuthorize("hasAuthority('master:partner:blacklist')")
    @OperLog(module = "主数据-伙伴黑名单", operType = OperType.UPDATE,
            entityClass = MdPartner.class, idExpr = "#id")
    public R<MasterViews.PartnerVO> blacklist(@PathVariable @Positive Long id,
                                              @Valid @RequestBody MasterRequests.PartnerBlacklistRequest request) {
        return R.ok(partnerGovernanceService.blacklist(id, request));
    }

    /**
     * 独立解禁命令：仅清除 blacklisted，保持原业务状态。
     *
     * @param id      伙伴 ID
     * @param request 版本请求
     * @return 伙伴详情
     */
    @PostMapping("/{id}/restore-blacklist")
    @PreAuthorize("hasAuthority('master:partner:blacklist')")
    @OperLog(module = "主数据-伙伴黑名单", operType = OperType.UPDATE,
            entityClass = MdPartner.class, idExpr = "#id")
    public R<MasterViews.PartnerVO> restoreBlacklist(@PathVariable @Positive Long id,
                                                     @Valid @RequestBody MasterRequests.VersionRequest request) {
        return R.ok(partnerGovernanceService.restoreBlacklist(id, request));
    }
}
