package com.omni.procurement.controller;

import com.omni.common.core.finance.TaxConfigurationContracts;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.erp.OrderOpeningDtos;
import com.omni.procurement.dto.PurchaseOrderRequests;
import com.omni.procurement.dto.PurchaseOrderViews;
import com.omni.procurement.entity.ProcPurchaseOrder;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.procurement.service.PurchaseOrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 采购订单控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/procurement/purchase-order")
@RequiredArgsConstructor
public class PurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;

    /** 将已核准的采购未结量接入正常收货。 */
    @PostMapping("/opening")
    @PreAuthorize("hasAuthority('procurement:purchase-order:opening')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:opening")
    @OperLog(module = "未结采购导入", operType = OperType.IMPORT, recordParams = false)
    public R<OrderOpeningDtos.Receipt> importOpening(@Valid @RequestBody OrderOpeningDtos.Batch batch) {
        return R.ok(purchaseOrderService.importOpeningOrders(batch));
    }

    /** 查询已落地的采购切换回执。 */
    @GetMapping("/opening")
    @PreAuthorize("hasAuthority('procurement:purchase-order:opening')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:opening")
    public R<OrderOpeningDtos.Receipt> openingReceipt(@RequestParam @NotBlank @Size(max = 128) String batchKey) {
        return R.ok(purchaseOrderService.openingReceipt(batchKey));
    }

    /** 查询采购草稿可以选择的已批准配置。 */
    @GetMapping("/tax-configurations")
    @PreAuthorize("hasAnyAuthority('procurement:purchase-order:create','procurement:purchase-order:update')")
    public R<List<TaxConfigurationContracts.Version>> taxConfigurations(
            @RequestParam @Pattern(regexp = "[A-Z]{3}") String currencyCode) {
        return R.ok(purchaseOrderService.availableTaxConfigurations(currencyCode));
    }

    /**
     * 分页查询采购订单。
     *
     * @param query 查询条件
     * @return 采购订单分页
     */
    @GetMapping("/list")
    @PreAuthorize("hasAuthority('procurement:purchase-order:list')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:list")
    public R<PageResult<PurchaseOrderViews.Summary>> list(
            @Valid PurchaseOrderRequests.Query query) {
        return R.ok(purchaseOrderService.page(query));
    }

    /**
     * 查询采购订单详情。
     *
     * @param id 采购订单 ID
     * @return 采购订单详情
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('procurement:purchase-order:list')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:list")
    public R<PurchaseOrderViews.Detail> get(@PathVariable @Positive Long id) {
        return R.ok(purchaseOrderService.get(id));
    }

    /**
     * 更新草稿采购订单交付信息。
     *
     * @param id 采购订单 ID
     * @param request 更新请求
     * @return 更新后详情
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('procurement:purchase-order:update')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:update")
    @OperLog(module = "采购订单", operType = OperType.UPDATE,
            entityClass = ProcPurchaseOrder.class, idExpr = "#id")
    public R<PurchaseOrderViews.Detail> update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PurchaseOrderRequests.UpdateRequest request) {
        return R.ok(purchaseOrderService.update(id, request));
    }

    /**
     * 删除草稿采购订单。
     *
     * @param id 采购订单 ID
     * @param version 乐观锁版本
     * @return 空成功响应
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('procurement:purchase-order:delete')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:delete")
    @OperLog(module = "采购订单", operType = OperType.DELETE,
            entityClass = ProcPurchaseOrder.class, idExpr = "#id")
    public R<Void> delete(
            @PathVariable @Positive Long id,
            @RequestParam @Min(0) Integer version) {
        purchaseOrderService.delete(id, version);
        return R.ok();
    }

    /**
     * 直接创建采购订单。
     *
     * @param request 直接采购请求
     * @return 新建或幂等重放的采购订单
     */
    @PostMapping("/direct")
    @PreAuthorize("hasAuthority('procurement:purchase-order:create')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:create")
    @OperLog(module = "采购订单", operType = OperType.CREATE,
            entityClass = ProcPurchaseOrder.class, idExpr = "#result.data.id")
    public R<PurchaseOrderViews.Detail> createDirect(
            @Valid @RequestBody PurchaseOrderRequests.DirectCreateRequest request) {
        return R.ok(purchaseOrderService.createDirect(request));
    }

    /**
     * 发送采购订单。
     *
     * @param id 采购订单 ID
     * @param command 乐观锁命令
     * @return 更新后详情
     */
    @PostMapping("/{id}/send")
    @PreAuthorize("hasAuthority('procurement:purchase-order:send')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:send")
    @OperLog(module = "采购订单", operType = OperType.UPDATE,
            entityClass = ProcPurchaseOrder.class, idExpr = "#id")
    public R<PurchaseOrderViews.Detail> send(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PurchaseOrderRequests.VersionCommand command) {
        return R.ok(purchaseOrderService.send(id, command.getVersion()));
    }

    /**
     * 确认采购订单。
     *
     * @param id 采购订单 ID
     * @param command 乐观锁命令
     * @return 更新后详情
     */
    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('procurement:purchase-order:confirm')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:confirm")
    @OperLog(module = "采购订单", operType = OperType.UPDATE,
            entityClass = ProcPurchaseOrder.class, idExpr = "#id")
    public R<PurchaseOrderViews.Detail> confirm(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PurchaseOrderRequests.VersionCommand command) {
        return R.ok(purchaseOrderService.confirm(id, command.getVersion()));
    }

    /**
     * 关闭采购订单。
     *
     * @param id 采购订单 ID
     * @param request 关单请求
     * @return 关单后详情
     */
    @PostMapping("/{id}/close")
    @PreAuthorize("hasAuthority('procurement:purchase-order:close')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:update")
    @OperLog(module = "采购订单", operType = OperType.UPDATE,
            entityClass = ProcPurchaseOrder.class, idExpr = "#id")
    public R<PurchaseOrderViews.Detail> close(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PurchaseOrderRequests.CloseRequest request) {
        return R.ok(purchaseOrderService.close(id, request));
    }

    /**
     * 查询按行可匹配数量。
     *
     * @param id 采购订单 ID
     * @return 数量构成
     */
    @GetMapping("/{id}/quantities")
    @PreAuthorize("hasAuthority('procurement:purchase-order:list')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:list")
    public R<com.omni.procurement.dto.PurchaseReturnViews.MatchContextVO> quantities(
            @PathVariable @Positive Long id) {
        return R.ok(purchaseOrderService.matchContext(id));
    }

    /**
     * 取消尚未收货的采购订单。
     *
     * @param id 采购订单 ID
     * @param command 乐观锁命令
     * @return 更新后详情
     */
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('procurement:purchase-order:cancel')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:cancel")
    @OperLog(module = "采购订单", operType = OperType.UPDATE,
            entityClass = ProcPurchaseOrder.class, idExpr = "#id")
    public R<PurchaseOrderViews.Detail> cancel(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PurchaseOrderRequests.VersionCommand command) {
        return R.ok(purchaseOrderService.cancel(id, command.getVersion()));
    }
}
