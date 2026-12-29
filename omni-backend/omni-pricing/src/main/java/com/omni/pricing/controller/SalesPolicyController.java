package com.omni.pricing.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcSalesPolicy;
import com.omni.pricing.service.PrcSalesPolicyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 销售政策管理控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/pricing/sales-policies")
@RequiredArgsConstructor
public class SalesPolicyController {

    private final PrcSalesPolicyService salesPolicyService;

    /** 查询销售政策列表 */
    @PreAuthorize("hasAuthority('pricing:tariff:list')")
    @GetMapping
    public R<List<PrcSalesPolicy>> list(@RequestParam(required = false) String applyType,
                                        @RequestParam(required = false) String status) {
        return R.ok(salesPolicyService.listPolicies(applyType, status));
    }

    /** 按 112 / SPA 分组查询有效基础销售政策 */
    @PreAuthorize("hasAuthority('pricing:tariff:list')")
    @GetMapping("/base-grouped")
    public R<Map<String, List<PricingDtos.SalesPolicyVO>>> listBaseGrouped() {
        return R.ok(salesPolicyService.listBasePoliciesGrouped());
    }

    /** 新增销售政策 */
    @PreAuthorize("hasAuthority('pricing:tariff:write')")
    @OperLog(module = "销售政策管理", operType = OperType.CREATE, entityClass = PrcSalesPolicy.class, idExpr = "#result.data.id")
    @PostMapping
    public R<PrcSalesPolicy> create(@Valid @RequestBody PricingDtos.SalesPolicySaveRequest request) {
        return R.ok(salesPolicyService.savePolicy(null, request));
    }

    /** 更新销售政策 */
    @PreAuthorize("hasAuthority('pricing:tariff:write')")
    @OperLog(module = "销售政策管理", operType = OperType.UPDATE, entityClass = PrcSalesPolicy.class, idExpr = "#id")
    @PutMapping("/{id}")
    public R<PrcSalesPolicy> update(@PathVariable @Positive Long id,
                                    @Valid @RequestBody PricingDtos.SalesPolicySaveRequest request) {
        return R.ok(salesPolicyService.savePolicy(id, request));
    }

    /** 删除销售政策 */
    @PreAuthorize("hasAuthority('pricing:tariff:write')")
    @OperLog(module = "销售政策管理", operType = OperType.DELETE, entityClass = PrcSalesPolicy.class, idExpr = "#id")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable @Positive Long id) {
        salesPolicyService.deletePolicy(id);
        return R.ok();
    }
}
