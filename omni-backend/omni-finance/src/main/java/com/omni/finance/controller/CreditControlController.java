package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.finance.dto.CreditDtos;
import com.omni.finance.entity.FinCreditLimitRequest;
import com.omni.finance.entity.FinCreditPool;
import com.omni.finance.service.CreditControlService;
import com.omni.finance.service.CreditLimitRequestService;
import com.omni.finance.service.CreditReconciliationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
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
 * 客商信控资金池与额度调整控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/finance/credit")
@RequiredArgsConstructor
public class CreditControlController {

    private final CreditControlService creditControlService;
    private final CreditLimitRequestService creditLimitRequestService;
    private final CreditReconciliationService creditReconciliationService;

    /** 查询资金池列表。 */
    @GetMapping("/pools")
    @PreAuthorize("hasAuthority('finance:credit:list')")
    public R<List<CreditDtos.PoolView>> listPools(
            @RequestParam(required = false) Long partnerId,
            @RequestParam(required = false) String legalEntityCode) {
        return R.ok(creditControlService.listPools(partnerId, legalEntityCode));
    }

    /** 新建资金池。 */
    @PostMapping("/pools")
    @PreAuthorize("hasAuthority('finance:credit:manage')")
    @OperLog(module = "财务-信控资金池", operType = OperType.CREATE,
            entityClass = FinCreditPool.class, idExpr = "#result.data.id")
    public R<CreditDtos.PoolView> createPool(@Valid @RequestBody CreditDtos.PoolCreateRequest request) {
        return R.ok(creditControlService.createPool(request));
    }

    /** 查询单个资金池。 */
    @GetMapping("/pools/{id}")
    @PreAuthorize("hasAuthority('finance:credit:list')")
    public R<CreditDtos.PoolView> getPool(@PathVariable @Positive Long id) {
        return R.ok(creditControlService.getPool(id));
    }

    /** 查询资金池信控流水。 */
    @GetMapping("/pools/{id}/ledgers")
    @PreAuthorize("hasAuthority('finance:credit:list')")
    public R<List<CreditDtos.LedgerView>> listLedgers(@PathVariable @Positive Long id) {
        return R.ok(creditControlService.listLedgers(id));
    }

    /** 预收充值。 */
    @PostMapping("/pools/{id}/recharge")
    @PreAuthorize("hasAuthority('finance:credit:recharge')")
    @OperLog(module = "财务-信控资金池", operType = OperType.UPDATE,
            entityClass = FinCreditPool.class, idExpr = "#id", recordSnapshot = false)
    public R<CreditDtos.PoolView> recharge(@PathVariable @Positive Long id,
                                            @Valid @RequestBody CreditDtos.RechargeRequest request) {
        if (!id.equals(request.getPoolId())) {
            throw new BusinessException(400, "路径资金池 ID 与请求体不一致");
        }
        return R.ok(creditControlService.recharge(request));
    }

    /** 信控池冻结开关。 */
    @PostMapping("/pools/{id}/freeze-toggle")
    @PreAuthorize("hasAuthority('finance:credit:freeze-toggle')")
    @OperLog(module = "财务-信控资金池", operType = OperType.UPDATE,
            entityClass = FinCreditPool.class, idExpr = "#id")
    public R<CreditDtos.PoolView> toggleFrozen(@PathVariable @Positive Long id,
                                               @Valid @RequestBody CreditDtos.FreezeToggleRequest request) {
        return R.ok(creditControlService.toggleFrozen(id, request.getFrozenFlag()));
    }

    /** 在途冻结一键重算重置。 */
    @PostMapping("/pools/{id}/reset-in-transit")
    @PreAuthorize("hasAuthority('finance:credit:reset-migrate')")
    @OperLog(module = "财务-信控资金池", operType = OperType.UPDATE,
            entityClass = FinCreditPool.class, idExpr = "#id")
    public R<CreditDtos.PoolView> resetInTransit(@PathVariable @Positive Long id) {
        return R.ok(creditControlService.resetInTransit(id));
    }

    /** 资金池余额无损迁移。 */
    @PostMapping("/pools/{id}/migrate-to/{targetId}")
    @PreAuthorize("hasAuthority('finance:credit:reset-migrate')")
    @OperLog(module = "财务-信控资金池", operType = OperType.UPDATE,
            entityClass = FinCreditPool.class, idExpr = "#id")
    public R<CreditDtos.PoolView> migratePool(@PathVariable @Positive Long id,
                                              @PathVariable @Positive Long targetId) {
        return R.ok(creditControlService.migratePool(id, targetId));
    }

    /** 提交额度/临时额度调整申请（按调整类型执行细粒度权限与数据范围绑定）。 */
    @PostMapping("/limit-requests")
    @PreAuthorize("hasAnyAuthority('finance:credit:temp-limit','finance:credit:manage','finance:credit:recharge')")
    @OperLog(module = "财务-信控额度审批", operType = OperType.CREATE,
            entityClass = FinCreditLimitRequest.class, idExpr = "#result.data.id")
    public R<CreditDtos.LimitRequestView> submitLimitRequest(
            @Valid @RequestBody CreditDtos.LimitAdjustRequest request) {
        String requiredPerm = requiredLimitPermission(request.getAdjustType());
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean granted = auth != null && auth.getAuthorities() != null
                && auth.getAuthorities().stream().anyMatch(item -> requiredPerm.equals(item.getAuthority()));
        if (!granted) {
            throw new BusinessException(403, "缺少信控额度调整权限: " + requiredPerm);
        }
        return switch (request.getAdjustType()) {
            case "TEMP_LIMIT" -> R.ok(creditLimitRequestService.submitTempLimit(request));
            case "RECHARGE" -> R.ok(creditLimitRequestService.submitRechargeLimit(request));
            default -> R.ok(creditLimitRequestService.submitManageLimit(request));
        };
    }

    /** 查询额度调整申请列表。 */
    @GetMapping("/limit-requests")
    @PreAuthorize("hasAuthority('finance:credit:list')")
    public R<List<CreditDtos.LimitRequestView>> listLimitRequests(
            @RequestParam(required = false) Long poolId) {
        return R.ok(creditLimitRequestService.list(poolId));
    }

    /** 手工触发当前租户（受数据权限约束）的信控对账巡检。 */
    @PostMapping("/reconcile")
    @PreAuthorize("hasAuthority('finance:credit:reconcile')")
    @OperLog(module = "财务-信控对账", operType = OperType.QUERY, recordSnapshot = false)
    public R<List<CreditDtos.ReconciliationLogView>> reconcile() {
        return R.ok(creditReconciliationService.reconcileCurrentTenant());
    }

    /** 查询当前租户的信控对账巡检日志。 */
    @GetMapping("/reconcile/logs")
    @PreAuthorize("hasAuthority('finance:credit:list')")
    public R<List<CreditDtos.ReconciliationLogView>> listReconcileLogs(
            @RequestParam(required = false) @Positive Long poolId) {
        return R.ok(creditReconciliationService.listLogs(poolId));
    }

    private String requiredLimitPermission(String adjustType) {
        return switch (adjustType) {
            case "TEMP_LIMIT" -> "finance:credit:temp-limit";
            case "RECHARGE" -> "finance:credit:recharge";
            default -> "finance:credit:manage";
        };
    }
}
