package com.omni.srm.controller;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.srm.client.ProcurementInternalClient;
import com.omni.srm.dto.SrmViews;
import com.omni.srm.service.EvaluationService;
import com.omni.srm.service.RiskService;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 供应商评估和风险设计契约端点。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/srm/supplier/{supplierId}")
@RequiredArgsConstructor
public class SupplierInsightController {

    private final EvaluationService evaluationService;
    private final RiskService riskService;
    private final ProcurementInternalClient procurementInternalClient;

    /** 查询供应商评估历史。 */
    @GetMapping("/evaluation/history")
    @PreAuthorize("hasAuthority('srm:evaluation:list')")
    @ServiceDataScope(permissionCode = "srm:evaluation:list")
    public R<List<SrmViews.EvaluationVO>> evaluationHistory(@PathVariable Long supplierId) {
        return R.ok(evaluationService.supplierHistory(supplierId));
    }

    /** 查询供应商风险聚合详情。 */
    @GetMapping("/risk")
    @PreAuthorize("hasAuthority('srm:risk:list')")
    @ServiceDataScope(permissionCode = "srm:risk:list")
    public R<SrmViews.RiskProfileVO> risk(@PathVariable Long supplierId) {
        return R.ok(riskService.profile(supplierId));
    }

    /**
     * 查询供应商履约摘要。
     *
     * @param supplierId 供应商 ID
     * @param from 起始日期，可空
     * @param to 截止日期，可空
     * @return 履约摘要
     */
    @GetMapping("/performance")
    @PreAuthorize("hasAuthority('srm:evaluation:list')")
    @ServiceDataScope(permissionCode = "srm:evaluation:list")
    public R<SrmViews.SupplierPerformanceVO> performance(
            @PathVariable Long supplierId,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(
                    pattern = "yyyy-MM-dd") LocalDate from,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(
                    pattern = "yyyy-MM-dd") LocalDate to) {
        LocalDate start = from == null ? LocalDate.now().withDayOfYear(1) : from;
        LocalDate end = to == null ? LocalDate.now() : to;
        Long tenantId = ServiceIdentityContext.requireTenantId();
        try {
            R<SrmViews.SupplierPerformanceVO> response = procurementInternalClient
                    .performance(tenantId, tenantId, supplierId, start.toString(), end.toString());
            if (response == null || response.getCode() != 200) {
                throw new BusinessException(503, "采购履约服务暂时不可用");
            }
            return R.ok(response.getData());
        } catch (FeignException exception) {
            throw new BusinessException(503, "采购履约服务暂时不可用");
        }
    }
}
