package com.omni.procurement.controller.internal;

import com.omni.common.core.finance.StockClosingContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.erp.OrderOpeningDtos;
import com.omni.common.service.erp.OrderOpeningStore;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.procurement.dto.PurchaseReturnViews;
import com.omni.procurement.service.ProcStockPostingService;
import com.omni.procurement.service.PurchaseOrderService;
import com.omni.procurement.service.PurchaseReturnService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 采购订单内部数量契约控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/procurement/purchase-orders")
@RequiredArgsConstructor
public class InternalPurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;
    private final PurchaseReturnService purchaseReturnService;
    private final OrderOpeningStore openingStore;
    private final ProcStockPostingService stockPostings;

    /** 查询期末已确认收货和已受理退货的回执覆盖。 */
    @GetMapping("/closing-stock-actions")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<StockClosingContracts.Summary> closingStockActions(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId, @RequestParam @NotBlank @Size(max = 64) String legalEntityCode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate) {
        return R.ok(readForTenant(headerTenantId, tenantId,
                () -> stockPostings.closingStockActions(tenantId, legalEntityCode, fromDate, asOfDate)));
    }

    /** 查询同一切换日的全部采购回执控制额。 */
    @GetMapping("/opening-receipts")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<List<OrderOpeningDtos.CutoverReceipt>> openingReceipts(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId, @RequestParam @NotBlank @Size(max = 64) String legalEntityCode,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate openingDate) {
        return R.ok(readForTenant(headerTenantId, tenantId,
                () -> openingStore.cutoverReceipts(tenantId, legalEntityCode, openingDate)));
    }

    /**
     * 按订单行返回可匹配数量（C-10）。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param id 采购订单 ID
     * @return 数量构成
     */
    @GetMapping("/{id}/match-context")
    public R<PurchaseReturnViews.MatchContextVO> matchContext(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long id) {
        return R.ok(readForTenant(headerTenantId, tenantId, () -> purchaseOrderService.matchContext(id)));
    }

    /** 按原动作核对 C-14 与同一采购行的数量。 */
    @GetMapping("/return-match-context")
    public R<PurchaseReturnViews.ReturnMatchContext> returnMatchContext(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @NotBlank @Size(max = 128) String requestId) {
        return R.ok(readForTenant(headerTenantId, tenantId, () -> purchaseReturnService.matchContext(requestId)));
    }

    private <T> T readForTenant(Long headerTenantId, Long tenantId, Supplier<T> read) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "procurement-internal"));
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                0L, tenantId, "internal", tenantId, "ALL", Set.of(), null));
        try {
            return read.get();
        } finally {
            ServiceDataScopeContext.clear();
            ServiceIdentityContext.clear();
        }
    }
}
