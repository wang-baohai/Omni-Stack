package com.omni.finance.controller;

import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.FixedAssetDtos;
import com.omni.finance.dto.FixedAssetOpeningDtos;
import com.omni.finance.service.FixedAssetOpeningService;
import com.omni.finance.service.FixedAssetService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 固定资产控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/finance/fixed-assets")
@RequiredArgsConstructor
public class FixedAssetController {

    private final FixedAssetService fixedAssetService;
    private final FixedAssetOpeningService fixedAssetOpeningService;

    /** 核对原总账凭证并导入固定资产期初及剩余折旧计划。 */
    @PostMapping("/opening")
    @PreAuthorize("hasAuthority('finance:opening:asset')")
    public R<FixedAssetOpeningDtos.Receipt> importOpening(@Valid @RequestBody FixedAssetOpeningDtos.ImportCmd command) {
        return R.ok(fixedAssetOpeningService.importOpening(command));
    }

    /** 查询原总账批次的固定资产期初状态和冻结回执。 */
    @GetMapping("/opening")
    @PreAuthorize("hasAuthority('finance:opening:asset')")
    public R<FixedAssetOpeningDtos.Receipt> opening(@RequestParam @NotBlank @Size(max = 128) String batchKey) {
        return R.ok(fixedAssetOpeningService.receipt(batchKey));
    }

    /**
     * 查询固定资产。
     *
     * @return 资产列表
     */
    @GetMapping
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<List<FixedAssetDtos.AssetView>> assets() {
        return R.ok(fixedAssetService.assets(
                ServiceIdentityContext.requireTenantId()));
    }

    /**
     * 资本化资产。
     *
     * @param command 资本化命令
     * @return 资产视图
     */
    @PostMapping("/capitalize")
    @PreAuthorize("hasAuthority('finance:closing:execute')")
    public R<FixedAssetDtos.AssetView> capitalize(
            @Valid @RequestBody FixedAssetDtos.CapitalizeCmd command) {
        return R.ok(fixedAssetService.capitalize(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 查询折旧计划。
     *
     * @param periodCode 期间，可空
     * @return 计划列表
     */
    @GetMapping("/depreciation/plans")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<List<FixedAssetDtos.PlanView>> plans(
            @RequestParam(required = false) String periodCode) {
        return R.ok(fixedAssetService.plans(
                ServiceIdentityContext.requireTenantId(), periodCode));
    }

    /**
     * 过账期间折旧。
     *
     * @param command 折旧命令
     * @return 过账结果
     */
    @PostMapping("/depreciation/post")
    @PreAuthorize("hasAuthority('finance:closing:execute')")
    public R<FixedAssetDtos.DepreciationResult> depreciate(
            @Valid @RequestBody FixedAssetDtos.DepreciationCmd command) {
        return R.ok(fixedAssetService.depreciate(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 处置资产。
     *
     * @param command 处置命令
     * @return 处置视图
     */
    @PostMapping("/disposals")
    @PreAuthorize("hasAuthority('finance:closing:execute')")
    public R<FixedAssetDtos.DisposalView> dispose(
            @Valid @RequestBody FixedAssetDtos.DisposalCmd command) {
        return R.ok(fixedAssetService.dispose(
                ServiceIdentityContext.requireTenantId(), command));
    }

    /**
     * 资产子账与总账对账。
     *
     * @return 对账结果
     */
    @GetMapping("/reconciliation")
    @PreAuthorize("hasAuthority('finance:report:read')")
    public R<FixedAssetDtos.AssetReconciliation> reconciliation() {
        return R.ok(fixedAssetService.reconciliation(
                ServiceIdentityContext.requireTenantId()));
    }
}
