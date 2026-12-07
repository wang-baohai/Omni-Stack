package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.service.InventoryFinanceService;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.PayrollHandoffService;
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
 * 财务凭证查询与冲销控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/finance")
@RequiredArgsConstructor
public class LedgerController {

    private final LedgerPostingService ledgerPostingService;
    private final InventoryFinanceService inventoryFinanceService;
    private final PayrollHandoffService payrollHandoffService;

    /**
     * 分页查询凭证。
     *
     * @param query 查询条件
     * @return 凭证分页
     */
    @GetMapping("/voucher/list")
    @PreAuthorize("hasAuthority('finance:voucher:list')")
    public R<PageResult<LedgerDtos.VoucherView>> list(
            @Valid LedgerDtos.VoucherQuery query) {
        return R.ok(ledgerPostingService.page(
                ServiceIdentityContext.requireTenantId(), query));
    }

    /**
     * 查询凭证详情。
     *
     * @param id 凭证 ID
     * @return 凭证详情
     */
    @GetMapping("/voucher/{id}")
    @PreAuthorize("hasAuthority('finance:voucher:list')")
    public R<LedgerDtos.VoucherView> get(@PathVariable @Positive Long id) {
        return R.ok(ledgerPostingService.get(
                ServiceIdentityContext.requireTenantId(), id));
    }

    /**
     * 冲销已过账凭证。
     *
     * @param id 凭证 ID
     * @param request 冲销请求
     * @return 反向凭证
     */
    @PostMapping("/voucher/{id}/reverse")
    @PreAuthorize("hasAuthority('finance:voucher:reverse')")
    @OperLog(module = "财务凭证", operType = OperType.UPDATE,
            entityClass = FinVoucher.class, idExpr = "#id")
    public R<LedgerDtos.VoucherView> reverse(
            @PathVariable @Positive Long id,
            @Valid @RequestBody LedgerDtos.ReverseRequest request) {
        return R.ok(ledgerPostingService.reverse(
                ServiceIdentityContext.requireTenantId(), id, request));
    }

    /**
     * 重放一条过账异常。
     *
     * @param id 异常 ID
     * @return 重放后的凭证
     */
    @PostMapping("/posting-exception/{id}/retry")
    @PreAuthorize("hasAuthority('finance:exception:retry')")
    @OperLog(module = "财务过账异常", operType = OperType.UPDATE,
            entityClass = com.omni.finance.entity.FinPostingException.class, idExpr = "#id")
    public R<LedgerDtos.VoucherView> retry(@PathVariable @Positive Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return R.ok(payrollHandoffService.retryIfPayroll(tenantId, id)
                .orElseGet(() -> inventoryFinanceService.retryException(tenantId, id)));
    }

    /**
     * 查询过账异常。
     *
     * @param status 状态，可空
     * @return 异常列表
     */
    @GetMapping("/posting-exception/list")
    @PreAuthorize("hasAuthority('finance:exception:list')")
    public R<List<LedgerDtos.ExceptionView>> exceptions(
            @RequestParam(required = false) String status) {
        return R.ok(ledgerPostingService.exceptions(
                ServiceIdentityContext.requireTenantId(), status));
    }
}
