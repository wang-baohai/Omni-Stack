package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.InvoiceDtos;
import com.omni.finance.entity.FinSupplierInvoice;
import com.omni.finance.service.SupplierInvoiceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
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
 * 供应商账单与未清应付控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/finance")
@RequiredArgsConstructor
public class SupplierInvoiceController {

    private final SupplierInvoiceService supplierInvoiceService;

    /**
     * 创建并匹配供应商账单。
     *
     * @param request 创建请求
     * @return 账单视图
     */
    @PostMapping("/supplier-invoice")
    @PreAuthorize("hasAuthority('finance:invoice:create')")
    @OperLog(module = "供应商账单", operType = OperType.CREATE,
            entityClass = FinSupplierInvoice.class, idExpr = "#result.data.id")
    public R<InvoiceDtos.InvoiceView> create(
            @Valid @RequestBody InvoiceDtos.CreateRequest request) {
        return R.ok(supplierInvoiceService.create(
                ServiceIdentityContext.requireTenantId(), request));
    }

    /**
     * 按已复核的更正内容对原未入账账单重新执行三单匹配。
     *
     * @param id 原账单 ID
     * @param request 更正与重匹配命令
     * @return 原账单最新匹配结果
     */
    @PostMapping("/supplier-invoice/{id}/rematch")
    @PreAuthorize("hasAuthority('finance:invoice:rematch')")
    @OperLog(module = "供应商账单", operType = OperType.UPDATE,
            entityClass = FinSupplierInvoice.class, idExpr = "#id")
    public R<InvoiceDtos.InvoiceView> rematch(@PathVariable @Positive Long id,
                                              @Valid @RequestBody InvoiceDtos.RematchRequest request) {
        var identity = ServiceIdentityContext.require();
        return R.ok(supplierInvoiceService.rematch(identity.tenantId(), id, identity.userId(), request));
    }

    /**
     * 分页查询供应商账单。
     *
     * @param query 查询条件
     * @return 账单分页
     */
    @GetMapping("/supplier-invoice/list")
    @PreAuthorize("hasAuthority('finance:invoice:list')")
    public R<PageResult<InvoiceDtos.InvoiceView>> list(@Valid InvoiceDtos.Query query) {
        return R.ok(supplierInvoiceService.page(
                ServiceIdentityContext.requireTenantId(), query));
    }

    /**
     * 查询账单详情。
     *
     * @param id 账单 ID
     * @return 账单视图
     */
    @GetMapping("/supplier-invoice/{id}")
    @PreAuthorize("hasAuthority('finance:invoice:list')")
    public R<InvoiceDtos.InvoiceView> get(@PathVariable @Positive Long id) {
        return R.ok(supplierInvoiceService.get(
                ServiceIdentityContext.requireTenantId(), id));
    }

    /**
     * 查询账单匹配差异。
     *
     * @return 差异列表
     */
    @GetMapping("/supplier-invoice/exceptions")
    @PreAuthorize("hasAuthority('finance:invoice:list')")
    public R<List<InvoiceDtos.ExceptionView>> exceptions() {
        return R.ok(supplierInvoiceService.exceptions(
                ServiceIdentityContext.requireTenantId()));
    }

    /**
     * 查询未清应付。
     *
     * @param supplierId 供应商 ID，可空
     * @return 未清应付
     */
    @GetMapping("/ap/list")
    @PreAuthorize("hasAuthority('finance:invoice:list')")
    public R<List<InvoiceDtos.ApView>> apBalances(
            @RequestParam(required = false) @Positive Long supplierId) {
        return R.ok(supplierInvoiceService.apBalances(
                ServiceIdentityContext.requireTenantId(), supplierId));
    }
}
