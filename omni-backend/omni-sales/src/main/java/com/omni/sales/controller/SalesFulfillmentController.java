package com.omni.sales.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.sales.dto.FulfillmentDtos;
import com.omni.sales.entity.SalFulfillment;
import com.omni.sales.service.FulfillmentService;
import com.omni.sales.service.SalStockPostingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 销售履约控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/sales")
@RequiredArgsConstructor
public class SalesFulfillmentController {

    private final FulfillmentService fulfillmentService;
    private final SalStockPostingService postingService;

    /**
     * 预留库存。
     *
     * @param id 订单 ID
     * @param command 预留命令
     * @return 履约视图
     */
    @PostMapping("/order/{id}/reserve")
    @PreAuthorize("hasAuthority('sales:fulfillment:create')")
    @OperLog(module = "销售履约", operType = OperType.CREATE,
            entityClass = SalFulfillment.class, idExpr = "#result.data.id")
    public R<FulfillmentDtos.FulfillmentView> reserve(
            @PathVariable @Positive Long id,
            @Valid @RequestBody FulfillmentDtos.ReserveCmd command) {
        return R.ok(fulfillmentService.reserve(
                ServiceIdentityContext.requireTenantId(), id, command));
    }

    /**
     * 出库交付。
     *
     * @param id 订单 ID
     * @param command 出库命令
     * @return 履约视图
     */
    @PostMapping("/order/{id}/deliver")
    @PreAuthorize("hasAuthority('sales:fulfillment:create')")
    @OperLog(module = "销售履约", operType = OperType.CREATE,
            entityClass = SalFulfillment.class, idExpr = "#result.data.id")
    public R<FulfillmentDtos.FulfillmentView> deliver(
            @PathVariable @Positive Long id,
            @Valid @RequestBody FulfillmentDtos.DeliverCmd command) {
        return R.ok(fulfillmentService.deliver(
                ServiceIdentityContext.requireTenantId(), id, command));
    }

    /**
     * 客户销退。
     *
     * @param id 订单 ID
     * @param command 销退命令
     * @return 履约视图
     */
    @PostMapping("/order/{id}/return")
    @PreAuthorize("hasAuthority('sales:fulfillment:create')")
    @OperLog(module = "销售履约", operType = OperType.CREATE,
            entityClass = SalFulfillment.class, idExpr = "#result.data.id")
    public R<FulfillmentDtos.FulfillmentView> returnGoods(
            @PathVariable @Positive Long id,
            @Valid @RequestBody FulfillmentDtos.ReturnCmd command) {
        return R.ok(fulfillmentService.returnGoods(
                ServiceIdentityContext.requireTenantId(), id, command));
    }

    /**
     * 释放预留。
     *
     * @param actionId 预留动作 ID
     * @return 履约视图
     */
    @PostMapping("/fulfillment/{actionId}/release")
    @PreAuthorize("hasAuthority('sales:fulfillment:create')")
    public R<FulfillmentDtos.FulfillmentView> release(
            @PathVariable @NotBlank String actionId) {
        return R.ok(fulfillmentService.release(
                ServiceIdentityContext.requireTenantId(), actionId));
    }

    /**
     * 查询订单履约动作。
     *
     * @param id 订单 ID
     * @return 履约列表
     */
    @GetMapping("/order/{id}/fulfillments")
    @PreAuthorize("hasAuthority('sales:order:list')")
    public R<List<FulfillmentDtos.FulfillmentView>> list(@PathVariable @Positive Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        var rows = fulfillmentService.list(tenantId, id);
        var results = postingService.byFulfillments(tenantId,
                rows.stream().map(FulfillmentDtos.FulfillmentView::getId).toList());
        rows.forEach(row -> row.setPostingResults(results.getOrDefault(row.getId(), List.of())));
        return R.ok(rows);
    }
}
