package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.PaymentDtos;
import com.omni.finance.entity.FinPayment;
import com.omni.finance.service.SupplierPaymentService;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 供应商付款与银行出账控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/finance")
@RequiredArgsConstructor
public class SupplierPaymentController {

    private final SupplierPaymentService supplierPaymentService;

    /**
     * 创建付款申请。
     *
     * @param request 创建请求
     * @return 付款视图
     */
    @PostMapping("/payment")
    @PreAuthorize("hasAuthority('finance:payment:create')")
    @OperLog(module = "供应商付款", operType = OperType.CREATE,
            entityClass = FinPayment.class, idExpr = "#result.data.id")
    public R<PaymentDtos.PaymentView> create(
            @Valid @RequestBody PaymentDtos.CreateRequest request) {
        return R.ok(supplierPaymentService.create(
                ServiceIdentityContext.requireTenantId(), request));
    }

    /**
     * 提交或续接供应商付款审批。
     *
     * @param id 付款 ID
     * @param request 付款版本和冻结账户
     * @return 付款视图
     */
    @PostMapping("/payment/{id}/submit")
    @PreAuthorize("hasAuthority('finance:payment:submit')")
    @OperLog(module = "供应商付款", operType = OperType.UPDATE,
            entityClass = FinPayment.class, idExpr = "#id")
    public R<PaymentDtos.PaymentView> submit(@PathVariable @Positive Long id,
                                            @Valid @RequestBody PaymentDtos.SubmitRequest request) {
        return R.ok(supplierPaymentService.submit(ServiceIdentityContext.requireTenantId(), id, request));
    }

    /**
     * 确认付款并生成银行出账。
     *
     * @param id 付款 ID
     * @param request 确认请求
     * @return 付款视图
     */
    @PostMapping("/payment/{id}/confirm")
    @PreAuthorize("hasAuthority('finance:payment:confirm')")
    @OperLog(module = "供应商付款", operType = OperType.UPDATE,
            entityClass = FinPayment.class, idExpr = "#id")
    public R<PaymentDtos.PaymentView> confirm(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PaymentDtos.ConfirmRequest request) {
        return R.ok(supplierPaymentService.confirm(
                ServiceIdentityContext.requireTenantId(), id, request));
    }

    /**
     * 分页查询付款。
     *
     * @param query 查询条件
     * @return 付款分页
     */
    @GetMapping("/payment/list")
    @PreAuthorize("hasAuthority('finance:payment:list')")
    public R<PageResult<PaymentDtos.PaymentView>> list(@Valid PaymentDtos.Query query) {
        return R.ok(supplierPaymentService.page(
                ServiceIdentityContext.requireTenantId(), query));
    }

    /**
     * 查询付款详情。
     *
     * @param id 付款 ID
     * @return 付款视图
     */
    @GetMapping("/payment/{id}")
    @PreAuthorize("hasAuthority('finance:payment:list')")
    public R<PaymentDtos.PaymentView> get(@PathVariable @Positive Long id) {
        return R.ok(supplierPaymentService.get(
                ServiceIdentityContext.requireTenantId(), id));
    }

    /**
     * 查询银行出账。
     *
     * @return 出账列表
     */
    @GetMapping("/bank-outflow/list")
    @PreAuthorize("hasAuthority('finance:payment:list')")
    public R<List<PaymentDtos.OutflowView>> outflows() {
        return R.ok(supplierPaymentService.outflows(
                ServiceIdentityContext.requireTenantId()));
    }
}
