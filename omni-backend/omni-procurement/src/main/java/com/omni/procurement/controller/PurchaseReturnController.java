package com.omni.procurement.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.common.mqlog.posting.StockPostingEvent.SourceKind;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.procurement.dto.PurchaseReturnRequests;
import com.omni.procurement.dto.PurchaseReturnViews;
import com.omni.procurement.entity.ProcPurchaseReturn;
import com.omni.procurement.service.PurchaseReturnService;
import com.omni.procurement.service.ProcStockPostingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 采购退货控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/procurement/purchase-return")
@RequiredArgsConstructor
public class PurchaseReturnController {

    private final PurchaseReturnService purchaseReturnService;
    private final ProcStockPostingService postingService;

    /**
     * 创建采购退货。
     *
     * @param request 退货请求
     * @return 退货单
     */
    @PostMapping
    @PreAuthorize("hasAuthority('procurement:purchase-return:create')")
    @ServiceDataScope(permissionCode = "procurement:goods-receipt:create")
    @OperLog(module = "采购退货", operType = OperType.CREATE,
            entityClass = ProcPurchaseReturn.class, idExpr = "#result.data.id")
    public R<PurchaseReturnViews.ReturnVO> create(
            @Valid @RequestBody PurchaseReturnRequests.CreateRequest request) {
        return R.ok(purchaseReturnService.create(request));
    }

    /**
     * 查询采购订单的退货单。
     *
     * @param poId 采购订单 ID
     * @return 退货单列表
     */
    @GetMapping("/list")
    @PreAuthorize("hasAuthority('procurement:purchase-return:list')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:list")
    public R<List<PurchaseReturnViews.ReturnVO>> list(@RequestParam @Positive Long poId) {
        var rows = purchaseReturnService.listByPo(poId);
        var results = postingService.bySources(ServiceIdentityContext.requireTenantId(), SourceKind.PURCHASE_RETURN,
                rows.stream().map(PurchaseReturnViews.ReturnVO::getId).toList());
        rows.forEach(row -> row.setPostingResults(results.getOrDefault(row.getId(), List.of())));
        return R.ok(rows);
    }
}
