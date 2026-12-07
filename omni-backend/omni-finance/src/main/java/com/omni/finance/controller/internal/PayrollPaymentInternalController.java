package com.omni.finance.controller.internal;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.dto.PayrollPaymentDtos;
import com.omni.finance.service.PayrollPaymentService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 向原工资交接方返回必需的出账状态。 */
@Validated
@RestController
@RequestMapping("/api/internal/finance/payroll-payments")
@RequiredArgsConstructor
public class PayrollPaymentInternalController {
    private final PayrollPaymentService payments;

    /** 按交接自然键查询原批次的授权状态。 */
    @GetMapping("/status")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<PayrollPaymentDtos.HandoffStatus> status(@RequestHeader("X-Tenant-Id") @Positive Long headerTenant,
                                                     @RequestParam @Positive Long tenantId,
                                                     @RequestParam @NotBlank @Size(max = 64) String batchKey,
                                                     @RequestParam @NotBlank @Size(max = 128) String handoffActionId) {
        if (!headerTenant.equals(tenantId)) {
            throw new BusinessException(403, "工资交接的租户 ID 不一致");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "finance-internal"));
        try {
            return R.ok(payments.handoffStatus(tenantId, batchKey, handoffActionId));
        } finally {
            ServiceIdentityContext.clear();
        }
    }
}
