package com.omni.finance.controller.internal;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.dto.BudgetDtos;
import com.omni.finance.dto.FixedAssetDtos;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.service.BudgetService;
import com.omni.finance.service.FixedAssetService;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.ManufacturingOperationPostingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 财务内部过账与来源查询控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/finance")
@RequiredArgsConstructor
public class InternalLedgerController {

    private final LedgerPostingService ledgerPostingService;
    private final BudgetService budgetService;
    private final FixedAssetService fixedAssetService;
    private final ManufacturingOperationPostingService manufacturingOperationPostingService;

    /**
     * 内部幂等过账入口。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param request 过账请求
     * @return 凭证
     */
    @PostMapping("/postings")
    public R<LedgerDtos.VoucherView> post(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody LedgerDtos.PostingRequest request) {
        requireSameTenant(headerTenantId, tenantId);
        if ("PAYROLL".equalsIgnoreCase(request.getSourceDomain())
                || "PAYROLL".equalsIgnoreCase(request.getPostingType())) {
            throw new BusinessException(409, "工资计提须经工资批次交接入口");
        }
        return asTenant(tenantId, () -> R.ok(ledgerPostingService.post(tenantId, request)));
    }

    /** 接收原工序快照，由本账簿的生效规则决定吸收分录。 */
    @PostMapping("/manufacturing/operation-cost")
    public R<LedgerDtos.VoucherView> postManufacturingOperation(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody LedgerDtos.ManufacturingOperationCost operation) {
        requireSameTenant(headerTenantId, tenantId);
        return asTenant(tenantId, () -> R.ok(manufacturingOperationPostingService.post(tenantId, operation)));
    }

    /**
     * 按来源键查询有效凭证。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param ledgerCode 账簿编码
     * @param sourceDomain 来源域
     * @param sourceActionId 来源动作 ID
     * @param postingType 过账类型
     * @return 凭证或 null
     */
    @GetMapping("/vouchers/by-source")
    public R<FinVoucher> bySource(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @NotBlank String ledgerCode,
            @RequestParam @NotBlank String sourceDomain,
            @RequestParam @NotBlank String sourceActionId,
            @RequestParam @NotBlank String postingType) {
        requireSameTenant(headerTenantId, tenantId);
        LedgerDtos.SourceQuery query = new LedgerDtos.SourceQuery();
        query.setLedgerCode(ledgerCode);
        query.setSourceDomain(sourceDomain);
        query.setSourceActionId(sourceActionId);
        query.setPostingType(postingType);
        return asTenant(tenantId,
                () -> R.ok(ledgerPostingService.findBySource(tenantId, query)));
    }

    /**
     * 占用预算。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param command 承诺命令
     * @return 承诺视图
     */
    @PostMapping("/budgets/commit")
    public R<BudgetDtos.CommitmentView> commitBudget(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody BudgetDtos.CommitCmd command) {
        requireSameTenant(headerTenantId, tenantId);
        return asTenant(tenantId, () -> R.ok(budgetService.commit(tenantId, command)));
    }

    /**
     * 释放预算。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param sourceActionId 来源动作
     * @return 承诺视图
     */
    @PostMapping("/budgets/release")
    public R<BudgetDtos.CommitmentView> releaseBudget(
            @RequestHeader("X-Tenant-Id") @Positive Long tenantId,
            @RequestParam("tenantId") @Positive Long tenant,
            @RequestParam @NotBlank String sourceActionId) {
        requireSameTenant(tenantId, tenant);
        return asTenant(tenant, () -> R.ok(budgetService.release(tenant, sourceActionId)));
    }

    /**
     * 资产盘点缺失核销。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param command 核销命令
     * @return 处置视图
     */
    @PostMapping("/fixed-assets/write-off")
    public R<FixedAssetDtos.DisposalView> writeOffAsset(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @Valid @RequestBody FixedAssetDtos.WriteOffCmd command) {
        requireSameTenant(headerTenantId, tenantId);
        return asTenant(tenantId, () -> R.ok(fixedAssetService.writeOff(tenantId, command)));
    }

    private <T> T asTenant(Long tenantId, java.util.function.Supplier<T> supplier) {
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "finance-internal"));
        try {
            return supplier.get();
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    private void requireSameTenant(Long headerTenantId, Long tenantId) {
        if (!headerTenantId.equals(tenantId)) {
            throw new BusinessException(403, "请求头与查询参数的租户 ID 不一致");
        }
    }
}
