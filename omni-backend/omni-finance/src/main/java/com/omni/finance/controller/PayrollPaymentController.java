package com.omni.finance.controller;

import com.omni.common.core.result.R;
import com.omni.finance.dto.PayrollPaymentDtos;
import com.omni.finance.service.PayrollPaymentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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

/** 财务工作台的工资付款申请与出纳入口。 */
@Validated
@RestController
@RequestMapping("/api/finance/payroll-payments")
@RequiredArgsConstructor
public class PayrollPaymentController {
    private final PayrollPaymentService payments;

    /** 查询当前法人范围的批次、实发额和付款状态。 */
    @GetMapping
    @PreAuthorize("hasAuthority('finance:payroll-payment:list')")
    public R<List<PayrollPaymentDtos.View>> list(@RequestParam @NotBlank @Size(max = 64) String legalEntityCode) {
        return R.ok(payments.list(legalEntityCode));
    }

    /** 由授权申请人冻结原工资净额并提交固定付款审批。 */
    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('finance:payroll-payment:submit')")
    public R<PayrollPaymentDtos.View> submit(@PathVariable @Positive Long id,
                                             @Valid @RequestBody PayrollPaymentDtos.Submit request) {
        return R.ok(payments.submit(id, request));
    }

    /** 由独立出纳按冻结金额确认实付凭据。 */
    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('finance:payroll-payment:confirm')")
    public R<PayrollPaymentDtos.View> confirm(@PathVariable @Positive Long id,
                                              @Valid @RequestBody PayrollPaymentDtos.Confirm request) {
        return R.ok(payments.confirm(id, request));
    }
}
