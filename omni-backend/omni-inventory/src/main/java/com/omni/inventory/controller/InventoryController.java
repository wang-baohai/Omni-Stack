package com.omni.inventory.controller;

import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.inventory.dto.InventoryViews;
import com.omni.inventory.service.InventoryReceiptService;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 库存查询控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryReceiptService inventoryReceiptService;

    /**
     * 查询收货行仓储状态。
     *
     * @param goodsReceiptLineId 收货行 ID
     * @return 仓储状态
     */
    @GetMapping("/receipt-status")
    @PreAuthorize("hasAuthority('inventory:receipt:status')")
    public R<InventoryViews.ReceiptStatusVO> receiptStatus(
            @RequestParam @Positive Long goodsReceiptLineId) {
        return R.ok(inventoryReceiptService.receiptStatus(
                ServiceIdentityContext.requireTenantId(), goodsReceiptLineId));
    }

    /**
     * 查询库存余额。
     *
     * @param warehouseCode 仓库编码
     * @param skuCode       SKU 编码
     * @return 余额
     */
    @GetMapping("/balances")
    @PreAuthorize("hasAuthority('inventory:balance:list')")
    public R<InventoryViews.BalanceVO> balance(
            @RequestParam String warehouseCode,
            @RequestParam String skuCode) {
        return R.ok(inventoryReceiptService.balance(
                ServiceIdentityContext.requireTenantId(), warehouseCode, skuCode));
    }
}
