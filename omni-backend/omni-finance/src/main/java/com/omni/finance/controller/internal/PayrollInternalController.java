package com.omni.finance.controller.internal;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.core.workflow.ApprovedPayrollNet;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.service.PayrollHandoffService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 工资批次内部过账接口（C-19）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/finance")
@RequiredArgsConstructor
public class PayrollInternalController {

    private final PayrollHandoffService payrollHandoffService;

    /**
     * 幂等受理工资批次。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param request 交接请求
     * @return 凭证 ID
     */
    @PostMapping("/payroll-batches")
    @PreAuthorize("hasRole('INTERNAL_SERVICE')")
    public R<Voucher> post(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody PayrollBody request) {
        if (!headerTenantId.equals(tenantId)
                || (request.getTenantId() != null && !tenantId.equals(request.getTenantId()))) {
            throw new BusinessException(403, "工资交接的租户 ID 不一致");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "finance-internal"));
        try {
            Long voucherId = payrollHandoffService.post(tenantId, request.getLegalEntityCode(),
                    request.getBatchKey(), request.getHandoffActionId(), request.getPeriod(), request.getCurrencyCode(),
                    request.getTotalAmount(), request.getApprovedNet());
            Voucher voucher = new Voucher();
            voucher.setId(voucherId);
            voucher.setStatus("POSTED");
            return R.ok(voucher);
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    /** 工资交接请求体。 */
    @Data
    public static class PayrollBody implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @Positive
        private Long tenantId;
        @NotBlank
        @Size(max = 64)
        private String legalEntityCode;
        @NotBlank
        @Size(max = 64)
        private String batchKey;
        @NotBlank
        @Size(max = 128)
        private String handoffActionId;
        @NotBlank
        private String period;
        private String currencyCode;
        @NotNull
        private BigDecimal totalAmount;
        private ApprovedPayrollNet approvedNet;
    }

    /** 凭证结果。 */
    @Data
    public static class Voucher implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String status;
    }
}
