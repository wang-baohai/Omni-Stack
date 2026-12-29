package com.omni.pricing.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcRateTariff;
import com.omni.pricing.service.RateCalculationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * 阶梯运价与试算沙箱控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/pricing/tariffs")
@RequiredArgsConstructor
public class RateTariffController {

    private final RateCalculationService rateCalculationService;

    /** 分页查询阶梯运价 */
    @PreAuthorize("hasAuthority('pricing:tariff:list')")
    @GetMapping
    public R<PageResult<PrcRateTariff>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String dest,
            @RequestParam(required = false) String salesPolicyCode,
            @RequestParam(required = false) String agentSixCode) {
        return R.ok(rateCalculationService.pageTariffs(pageNum, pageSize, origin, dest, salesPolicyCode, agentSixCode));
    }

    /** 新增阶梯运价 */
    @PreAuthorize("hasAuthority('pricing:tariff:write')")
    @OperLog(module = "阶梯运价管理", operType = OperType.CREATE, entityClass = PrcRateTariff.class, idExpr = "#result.data.id")
    @PostMapping
    public R<PrcRateTariff> create(@Valid @RequestBody PricingDtos.RateTariffSaveRequest request) {
        return R.ok(rateCalculationService.saveTariff(null, request));
    }

    /** 更新阶梯运价 */
    @PreAuthorize("hasAuthority('pricing:tariff:write')")
    @OperLog(module = "阶梯运价管理", operType = OperType.UPDATE, entityClass = PrcRateTariff.class, idExpr = "#id")
    @PutMapping("/{id}")
    public R<PrcRateTariff> update(@PathVariable @Positive Long id,
                                   @Valid @RequestBody PricingDtos.RateTariffSaveRequest request) {
        return R.ok(rateCalculationService.saveTariff(id, request));
    }

    /** 删除阶梯运价 */
    @PreAuthorize("hasAuthority('pricing:tariff:write')")
    @OperLog(module = "阶梯运价管理", operType = OperType.DELETE, entityClass = PrcRateTariff.class, idExpr = "#id")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable @Positive Long id) {
        rateCalculationService.deleteTariff(id);
        return R.ok();
    }

    /** 运价试算沙箱 */
    @PreAuthorize("hasAuthority('pricing:tariff:list')")
    @PostMapping("/simulate")
    public R<PricingDtos.RateCalcResult> simulate(@Valid @RequestBody PricingDtos.RateCalcQuery query) {
        return R.ok(rateCalculationService.calculateRate(query));
    }
}
