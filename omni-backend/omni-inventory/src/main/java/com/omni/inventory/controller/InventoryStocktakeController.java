package com.omni.inventory.controller;

import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.inventory.dto.InventoryOperationViews;
import com.omni.inventory.dto.InventoryRequests;
import com.omni.inventory.service.InventoryOperationsService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 库存工作台的盘点确认和已登记盘点查询。 */
@Validated
@RestController
@RequestMapping("/api/inventory/stocktakes")
@RequiredArgsConstructor
public class InventoryStocktakeController {

    private final InventoryOperationsService operations;

    /** 以可信当前用户确认盘点。 */
    @PostMapping
    @PreAuthorize("hasAuthority('inventory:stocktake:confirm')")
    public R<InventoryOperationViews.StocktakeVO> confirm(@Valid @RequestBody InventoryRequests.StocktakeRequest request) {
        return R.ok(operations.stocktake(ServiceIdentityContext.requireTenantId(), request));
    }

    /** 查询本租户仓库下的盘点与调整事实。 */
    @GetMapping
    @PreAuthorize("hasAuthority('inventory:stocktake:list')")
    public R<PageResult<InventoryOperationViews.StocktakeVO>> list(
            @RequestParam @NotBlank @Size(max = 64) String warehouseCode,
            @RequestParam(required = false) @Size(max = 64) String skuCode,
            @RequestParam(defaultValue = "1") @Positive int page,
            @RequestParam(defaultValue = "20") @Positive @Max(100) int size) {
        return R.ok(operations.stocktakes(ServiceIdentityContext.requireTenantId(), warehouseCode, skuCode, page, size));
    }
}
