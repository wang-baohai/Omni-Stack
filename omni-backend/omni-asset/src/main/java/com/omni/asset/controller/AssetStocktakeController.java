package com.omni.asset.controller;

import com.omni.asset.dto.AssetStocktakeDtos;
import com.omni.asset.service.AssetStocktakeService;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 资产盘点控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/asset/stocktake")
@RequiredArgsConstructor
public class AssetStocktakeController {

    private final AssetStocktakeService stocktakeService;

    /**
     * 查询盘点记录。
     *
     * @return 盘点列表
     */
    @GetMapping("/list")
    @PreAuthorize("hasAuthority('asset:asset:list')")
    @ServiceDataScope(permissionCode = "asset:asset:list")
    public R<List<AssetStocktakeDtos.StocktakeView>> list() {
        return R.ok(stocktakeService.list());
    }

    /**
     * 创建盘点记录。
     *
     * @param request 创建请求
     * @return 盘点视图
     */
    @PostMapping
    @PreAuthorize("hasAuthority('asset:asset:update')")
    @ServiceDataScope(permissionCode = "asset:asset:update")
    public R<AssetStocktakeDtos.StocktakeView> create(
            @Valid @RequestBody AssetStocktakeDtos.CreateRequest request) {
        return R.ok(stocktakeService.create(request));
    }

    /**
     * 审批盘点记录。
     *
     * @param id 盘点 ID
     * @return 盘点视图
     */
    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('asset:disposal:approve')")
    @ServiceDataScope(permissionCode = "asset:disposal:approve")
    public R<AssetStocktakeDtos.StocktakeView> approve(@PathVariable @Positive Long id) {
        return R.ok(stocktakeService.approve(id));
    }

    /**
     * 确认盘点。
     *
     * @param id 盘点 ID
     * @param request 确认请求
     * @return 盘点视图
     */
    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('asset:asset:update')")
    @ServiceDataScope(permissionCode = "asset:asset:update")
    public R<AssetStocktakeDtos.StocktakeView> confirm(
            @PathVariable @Positive Long id,
            @Valid @RequestBody AssetStocktakeDtos.ConfirmRequest request) {
        return R.ok(stocktakeService.confirm(id, request));
    }
}
