package com.omni.pricing.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcAgreementQuota;
import com.omni.pricing.service.AgreementQuotaService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * 协议考核量台账控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/pricing/agreement-quotas")
@RequiredArgsConstructor
public class AgreementQuotaController {

    private final AgreementQuotaService agreementQuotaService;

    /** 分页查询协议考核量列表 */
    @PreAuthorize("hasAuthority('pricing:quota:list')")
    @GetMapping
    public R<PageResult<PrcAgreementQuota>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String agentSixCode,
            @RequestParam(required = false) String salesPolicyCode,
            @RequestParam(required = false) String status) {
        return R.ok(agreementQuotaService.pageQuotas(pageNum, pageSize, agentSixCode, salesPolicyCode, status));
    }

    /** 新增协议考核量 */
    @PreAuthorize("hasAuthority('pricing:quota:write')")
    @OperLog(module = "协议考核量管理", operType = OperType.CREATE, entityClass = PrcAgreementQuota.class, idExpr = "#result.data.id")
    @PostMapping
    public R<PrcAgreementQuota> create(@Valid @RequestBody PricingDtos.AgreementQuotaSaveRequest request) {
        return R.ok(agreementQuotaService.saveQuota(null, request));
    }

    /** 更新协议考核量 */
    @PreAuthorize("hasAuthority('pricing:quota:write')")
    @OperLog(module = "协议考核量管理", operType = OperType.UPDATE, entityClass = PrcAgreementQuota.class, idExpr = "#id")
    @PutMapping("/{id}")
    public R<PrcAgreementQuota> update(@PathVariable @Positive Long id,
                                       @Valid @RequestBody PricingDtos.AgreementQuotaSaveRequest request) {
        return R.ok(agreementQuotaService.saveQuota(id, request));
    }

    /** 删除协议考核量 */
    @PreAuthorize("hasAuthority('pricing:quota:write')")
    @OperLog(module = "协议考核量管理", operType = OperType.DELETE, entityClass = PrcAgreementQuota.class, idExpr = "#id")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable @Positive Long id) {
        agreementQuotaService.deleteQuota(id);
        return R.ok();
    }
}
