package com.omni.inventory.controller;

import com.omni.common.core.finance.InventoryOpeningContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.inventory.dto.InventoryOperationViews;
import com.omni.inventory.dto.InventoryRequests;
import com.omni.inventory.dto.InventoryViews;
import com.omni.inventory.dto.InventoryWarehouseDtos;
import com.omni.inventory.service.InventoryOpeningService;
import com.omni.inventory.service.InventoryOperationsService;
import com.omni.inventory.service.InventoryReceiptService;
import com.omni.inventory.service.InventoryWarehouseService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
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
 * 库存内部查询与命令控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/inventory")
@RequiredArgsConstructor
public class InternalInventoryController {

    private final InventoryReceiptService inventoryReceiptService;
    private final InventoryOperationsService inventoryOperationsService;
    private final InventoryWarehouseService inventoryWarehouseService;
    private final com.omni.inventory.service.InventoryValuationService inventoryValuationService;
    private final InventoryOpeningService inventoryOpeningService;

    /**
     * 查询收货行仓储状态。
     *
     * @param headerTenantId     租户请求头
     * @param tenantId           租户参数
     * @param goodsReceiptLineId 收货行 ID
     * @return 仓储状态
     */
    @GetMapping("/receipt-status")
    public R<InventoryViews.ReceiptStatusVO> receiptStatus(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @Positive Long goodsReceiptLineId) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryReceiptService.receiptStatus(tenantId, goodsReceiptLineId)));
    }

    /**
     * 查询库存余额。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param warehouseCode  仓库编码
     * @param skuCode        SKU 编码
     * @return 余额
     */
    @GetMapping("/balances")
    public R<InventoryViews.BalanceVO> balance(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam String warehouseCode,
            @RequestParam String skuCode) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryReceiptService.balance(tenantId, warehouseCode, skuCode)));
    }

    /**
     * 创建预留。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param request        预留请求
     * @return 预留结果
     */
    @PostMapping("/reservations")
    public R<InventoryOperationViews.ReservationVO> reserve(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody InventoryRequests.ReserveRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryOperationsService.reserve(tenantId, request)));
    }

    /**
     * 释放预留。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param id             预留 ID
     * @return 预留结果
     */
    @PostMapping("/reservations/{id}/release")
    public R<InventoryOperationViews.ReservationVO> releaseReservation(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long id) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryOperationsService.releaseReservation(tenantId, id)));
    }

    /**
     * 出库并结转成本。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param request        出库请求
     * @return 出库结果
     */
    @PostMapping("/issues")
    public R<InventoryOperationViews.IssueVO> issue(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody InventoryRequests.IssueRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryOperationsService.issue(tenantId, request)));
    }

    /**
     * 客户销退入库。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param request        销退请求
     * @return 销退结果
     */
    @PostMapping("/customer-returns")
    public R<InventoryOperationViews.ReturnVO> customerReturn(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody InventoryRequests.CustomerReturnRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryOperationsService.customerReturn(tenantId, request)));
    }

    /**
     * 盘点差异调整。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param request        盘点请求
     * @return 盘点结果
     */
    @PostMapping("/stocktakes")
    public R<InventoryOperationViews.StocktakeVO> stocktake(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody InventoryRequests.StocktakeRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryOperationsService.stocktake(tenantId, request)));
    }

    /**
     * 内部调拨。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param request        调拨请求
     * @return 调拨结果
     */
    @PostMapping("/transfers")
    public R<InventoryOperationViews.TransferVO> transfer(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody InventoryRequests.TransferRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryOperationsService.transfer(tenantId, request)));
    }

    /**
     * 查询移动历史。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param warehouseCode  仓库编码
     * @param skuCode        SKU 编码
     * @return 移动列表
     */
    @GetMapping("/movements")
    public R<List<InventoryViews.MovementVO>> movements(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam String warehouseCode,
            @RequestParam String skuCode) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryOperationsService.movements(tenantId, warehouseCode, skuCode)));
    }

    /**
     * 发出在途调拨。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param request 调拨请求
     * @return 调拨视图
     */
    @PostMapping("/warehouse/transfers/ship")
    public R<InventoryWarehouseDtos.TransferView> shipTransfer(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody InventoryWarehouseDtos.TransferShipRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryWarehouseService.ship(tenantId, request)));
    }

    /**
     * 接收在途调拨。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param id 调拨 ID
     * @return 调拨视图
     */
    @PostMapping("/warehouse/transfers/{id}/receive")
    public R<InventoryWarehouseDtos.TransferView> receiveTransfer(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long id) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryWarehouseService.receive(tenantId, id)));
    }

    /**
     * 批次入库。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param request 批次请求
     * @return 批次视图
     */
    @PostMapping("/warehouse/batches")
    public R<InventoryWarehouseDtos.BatchView> receiveBatch(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody InventoryWarehouseDtos.BatchReceiveRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryWarehouseService.receiveBatch(tenantId, request)));
    }

    /**
     * 释放隔离批次。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param id 批次 ID
     * @return 批次视图
     */
    @PostMapping("/warehouse/batches/{id}/release")
    public R<InventoryWarehouseDtos.BatchView> releaseBatch(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long id) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryWarehouseService.releaseBatch(tenantId, id)));
    }

    /**
     * 查询批次。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param warehouseCode 仓库编码
     * @param skuCode SKU 编码
     * @return 批次列表
     */
    @GetMapping("/warehouse/batches")
    public R<List<InventoryWarehouseDtos.BatchView>> batches(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam String warehouseCode,
            @RequestParam String skuCode) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryWarehouseService.batches(tenantId, warehouseCode, skuCode)));
    }

    /**
     * 保存补货策略。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param request 策略请求
     * @return 补货建议
     */
    @PostMapping("/warehouse/replenishment/policies")
    public R<InventoryWarehouseDtos.ReplenishmentLine> savePolicy(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody InventoryWarehouseDtos.PolicyRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryWarehouseService.savePolicy(tenantId, request)));
    }

    /**
     * 计算补货建议。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param warehouseCode 仓库编码
     * @return 补货建议
     */
    @GetMapping("/warehouse/replenishment")
    public R<InventoryWarehouseDtos.ReplenishmentView> replenishment(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam String warehouseCode) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryWarehouseService.replenishment(tenantId, warehouseCode)));
    }

    /**
     * 生产领料出库（C-15）。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param request        领料请求
     * @return 出库结果
     */
    @PostMapping("/production-issues")
    public R<InventoryOperationViews.IssueVO> productionIssue(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody InventoryRequests.ProductionIssueRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryOperationsService.productionIssue(tenantId, request)));
    }

    /**
     * 生产退料入库（C-15）。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param request        退料请求
     * @return 退料结果
     */
    @PostMapping("/production-returns")
    public R<InventoryOperationViews.ReturnVO> productionReturn(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody InventoryRequests.ProductionReturnRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryOperationsService.productionReturn(tenantId, request)));
    }

    /**
     * 成品入库（C-16）。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param request        成品入库请求
     * @return 入库结果
     */
    @PostMapping("/production-receipts")
    public R<InventoryOperationViews.ProductionReceiptVO> productionReceipt(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody InventoryRequests.ProductionReceiptRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryOperationsService.productionReceipt(tenantId, request)));
    }

    /**
     * 库存估值（C-11）。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param warehouseCode 仓库编码
     * @param asOfDate 截止日期，可空
     * @return 估值
     */
    @GetMapping("/valuation")
    public R<InventoryViews.ValuationVO> valuation(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam String warehouseCode,
            @RequestParam(required = false)
            @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM-dd")
            java.time.LocalDate asOfDate) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId,
                () -> R.ok(inventoryValuationService.valuation(tenantId, warehouseCode, asOfDate)));
    }

    /** 接收 Finance 已核对总账和期间的库存期初。 */
    @PostMapping("/openings")
    public R<InventoryOpeningContracts.Receipt> importOpening(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId, @RequestBody InventoryOpeningContracts.Command command) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId, () -> R.ok(inventoryOpeningService.importOpening(tenantId, command)));
    }

    /** 查询库存期初的不可变批次回执。 */
    @GetMapping("/openings")
    public R<InventoryOpeningContracts.Receipt> openingReceipt(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId, @RequestParam @NotBlank @Size(max = 128) String batchKey) {
        requireSameTenant(headerTenantId, tenantId);
        return asInternalTenant(tenantId, () -> R.ok(inventoryOpeningService.receipt(tenantId, batchKey)));
    }

    private <T> T asInternalTenant(Long tenantId, java.util.function.Supplier<T> supplier) {
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "inventory-internal"));
        try {
            return supplier.get();
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    private void requireSameTenant(Long headerTenantId, Long tenantId) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
    }
}
