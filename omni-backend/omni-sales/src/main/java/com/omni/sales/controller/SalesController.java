package com.omni.sales.controller;

import com.omni.common.core.finance.TaxConfigurationContracts;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.erp.OrderOpeningDtos;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.sales.dto.SalesDtos;
import com.omni.sales.entity.SalOrder;
import com.omni.sales.entity.SalQuote;
import com.omni.sales.service.SalesOrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 销售报价与订单控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/sales")
@RequiredArgsConstructor
public class SalesController {

    private final SalesOrderService salesOrderService;

    /** 将已核准的销售待交付量接入正常履约。 */
    @PostMapping("/order/opening")
    @PreAuthorize("hasAuthority('sales:order:opening')")
    @OperLog(module = "未结销售导入", operType = OperType.IMPORT, recordParams = false)
    public R<OrderOpeningDtos.Receipt> importOpening(@Valid @RequestBody OrderOpeningDtos.Batch batch) {
        return R.ok(salesOrderService.importOpeningOrders(batch));
    }

    /** 查询已落地的销售切换回执。 */
    @GetMapping("/order/opening")
    @PreAuthorize("hasAuthority('sales:order:opening')")
    public R<OrderOpeningDtos.Receipt> openingReceipt(@RequestParam @NotBlank @Size(max = 128) String batchKey) {
        return R.ok(salesOrderService.openingReceipt(batchKey));
    }

    /** 查询报价可以选用的已批准配置。 */
    @GetMapping("/tax-configurations")
    @PreAuthorize("hasAuthority('sales:quote:create')")
    public R<List<TaxConfigurationContracts.Version>> taxConfigurations(
            @RequestParam @Pattern(regexp = "[A-Z]{3}") String currencyCode,
            @RequestParam(required = false) @Size(max = 64) String legalEntityCode) {
        return R.ok(salesOrderService.availableTaxConfigurations(
                ServiceIdentityContext.requireTenantId(), currencyCode, legalEntityCode));
    }

    /**
     * 创建报价草稿。
     *
     * @param request 创建请求
     * @return 报价视图
     */
    @PostMapping("/quote")
    @PreAuthorize("hasAuthority('sales:quote:create')")
    @OperLog(module = "销售报价", operType = OperType.CREATE,
            entityClass = SalQuote.class, idExpr = "#result.data.id")
    public R<SalesDtos.QuoteView> createQuote(
            @Valid @RequestBody SalesDtos.CreateQuoteRequest request) {
        return R.ok(salesOrderService.createQuote(
                ServiceIdentityContext.requireTenantId(), request));
    }

    /**
     * 分页查询报价。
     *
     * @param query 查询条件
     * @return 报价分页
     */
    @GetMapping("/quote/list")
    @PreAuthorize("hasAuthority('sales:quote:list')")
    public R<PageResult<SalesDtos.QuoteView>> quoteList(@Valid SalesDtos.Query query) {
        return R.ok(salesOrderService.quotePage(
                ServiceIdentityContext.requireTenantId(), query));
    }

    /**
     * 查询报价详情。
     *
     * @param id 报价 ID
     * @return 报价视图
     */
    @GetMapping("/quote/{id}")
    @PreAuthorize("hasAuthority('sales:quote:list')")
    public R<SalesDtos.QuoteView> quoteGet(@PathVariable @Positive Long id) {
        return R.ok(salesOrderService.quoteGet(
                ServiceIdentityContext.requireTenantId(), id));
    }

    /**
     * 确认报价生成订单。
     *
     * @param id 报价 ID
     * @param request 确认请求
     * @return 订单视图
     */
    @PostMapping("/quote/{id}/confirm")
    @PreAuthorize("hasAuthority('sales:order:confirm')")
    @OperLog(module = "销售订单", operType = OperType.CREATE,
            entityClass = SalOrder.class, idExpr = "#result.data.id")
    public R<SalesDtos.OrderView> confirm(
            @PathVariable @Positive Long id,
            @Valid @RequestBody SalesDtos.ConfirmRequest request) {
        return R.ok(salesOrderService.confirmQuote(
                ServiceIdentityContext.requireTenantId(), id, request));
    }

    /**
     * 分页查询订单。
     *
     * @param query 查询条件
     * @return 订单分页
     */
    @GetMapping("/order/list")
    @PreAuthorize("hasAuthority('sales:order:list')")
    public R<PageResult<SalesDtos.OrderView>> orderList(@Valid SalesDtos.Query query) {
        return R.ok(salesOrderService.orderPage(
                ServiceIdentityContext.requireTenantId(), query));
    }

    /**
     * 查询订单详情。
     *
     * @param id 订单 ID
     * @return 订单视图
     */
    @GetMapping("/order/{id}")
    @PreAuthorize("hasAuthority('sales:order:list')")
    public R<SalesDtos.OrderView> orderGet(@PathVariable @Positive Long id) {
        return R.ok(salesOrderService.orderGet(
                ServiceIdentityContext.requireTenantId(), id));
    }
}
