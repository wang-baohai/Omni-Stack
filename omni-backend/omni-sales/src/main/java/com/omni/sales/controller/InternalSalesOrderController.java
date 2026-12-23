package com.omni.sales.controller;

import com.omni.common.core.finance.StockClosingContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.erp.OrderOpeningDtos;
import com.omni.common.service.erp.OrderOpeningStore;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.sales.dto.FulfillmentDtos;
import com.omni.sales.dto.SalesInternalDtos;
import com.omni.sales.service.FulfillmentService;
import com.omni.sales.service.SalStockPostingService;
import com.omni.sales.service.SalesOrderService;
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

/**
 * Sales 内部订单/履约只读契约。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/sales/orders")
@RequiredArgsConstructor
public class InternalSalesOrderController {

    private final SalesOrderService salesOrderService;
    private final FulfillmentService fulfillmentService;
    private final OrderOpeningStore openingStore;
    private final SalStockPostingService stockPostings;

    /** 查询期末已交付和已销退动作的回执覆盖。 */
    @GetMapping("/closing-stock-actions")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<StockClosingContracts.Summary> closingStockActions(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId, @RequestParam @NotBlank @Size(max = 64) String legalEntityCode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        return R.ok(stockPostings.closingStockActions(tenantId, legalEntityCode, fromDate, asOfDate));
    }

    /** 查询同一切换日的全部销售回执控制额。 */
    @GetMapping("/opening-receipts")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<List<OrderOpeningDtos.CutoverReceipt>> openingReceipts(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId, @RequestParam @NotBlank @Size(max = 64) String legalEntityCode,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate openingDate) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        return R.ok(openingStore.cutoverReceipts(tenantId, legalEntityCode, openingDate));
    }

    /**
     * 读取订单与履约动作。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param id 订单 ID
     * @return 订单与履约
     */
    @GetMapping("/{id}")
    public R<SalesInternalDtos> get(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long id) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "sales-internal"));
        try {
            SalesInternalDtos view = new SalesInternalDtos();
            view.setOrder(salesOrderService.orderGet(tenantId, id));
            view.setFulfillments(fulfillmentService.list(tenantId, id));
            return R.ok(view);
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    /** 提供 Finance 按项目核对存货出库计入的成本。 */
    @GetMapping("/project-movements")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<List<FulfillmentDtos.FulfillmentView>> projectMovements(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId, @RequestParam @Positive Long tenantId,
            @RequestParam @Positive Long projectId, @RequestParam(required = false) @Positive Long afterId) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "sales-internal"));
        try {
            return R.ok(fulfillmentService.projectMovements(tenantId, projectId, afterId));
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    /**
     * 统计伙伴在途销售引用数量，供主数据停用伙伴前置校验。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param partnerId      伙伴 ID
     * @return 在途报价与订单数量
     */
    @GetMapping("/active-count-by-partner")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<Long> activeCountByPartner(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @Positive Long partnerId) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "sales-internal"));
        try {
            return R.ok(salesOrderService.activeReferenceCountByPartner(tenantId, partnerId));
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    /**
     * 汇总已确认订单扣除销退后的未开票净额，供财务信控对账巡检使用。
     *
     * @param headerTenantId  租户请求头
     * @param tenantId        租户参数
     * @param legalEntityCode 我方法人编码
     * @param partnerId       伙伴 ID
     * @param currencyCode    币种
     * @return 未开票净额汇总
     */
    @GetMapping("/open-unbilled-summary")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<SalesInternalDtos.OpenUnbilledSummary> openUnbilledSummary(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @NotBlank @Size(max = 64) String legalEntityCode,
            @RequestParam @Positive Long partnerId,
            @RequestParam @NotBlank @Size(max = 3) String currencyCode) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "sales-internal"));
        try {
            return R.ok(salesOrderService.openUnbilledSummary(
                    tenantId, legalEntityCode, partnerId, currencyCode));
        } finally {
            ServiceIdentityContext.clear();
        }
    }
}
