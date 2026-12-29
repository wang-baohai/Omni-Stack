package com.omni.pricing.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcFlightCost;
import com.omni.pricing.service.PrcFlightCostService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * 客货机航班变动成本管理控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/pricing/flight-costs")
@RequiredArgsConstructor
public class FlightCostController {

    private final PrcFlightCostService flightCostService;

    /** 分页查询航班成本列表 */
    @PreAuthorize("hasAuthority('pricing:awb:list')")
    @GetMapping
    public R<PageResult<PricingDtos.FlightCostItemVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            @RequestParam(required = false) String carrierCode,
            @RequestParam(required = false) String flightNo) {
        return R.ok(flightCostService.pageCosts(pageNum, pageSize, startDate, endDate, carrierCode, flightNo));
    }

    /** 新增航班成本 */
    @PreAuthorize("hasAuthority('pricing:awb:write')")
    @OperLog(module = "航班成本管理", operType = OperType.CREATE, entityClass = PrcFlightCost.class, idExpr = "#result.data.id")
    @PostMapping
    public R<PrcFlightCost> create(@Valid @RequestBody PricingDtos.FlightCostSaveRequest request) {
        return R.ok(flightCostService.saveCost(null, request));
    }

    /** 更新航班成本 */
    @PreAuthorize("hasAuthority('pricing:awb:write')")
    @OperLog(module = "航班成本管理", operType = OperType.UPDATE, entityClass = PrcFlightCost.class, idExpr = "#id")
    @PutMapping("/{id}")
    public R<PrcFlightCost> update(@PathVariable @Positive Long id,
                                   @Valid @RequestBody PricingDtos.FlightCostSaveRequest request) {
        return R.ok(flightCostService.saveCost(id, request));
    }

    /** 删除航班成本 */
    @PreAuthorize("hasAuthority('pricing:awb:write')")
    @OperLog(module = "航班成本管理", operType = OperType.DELETE, entityClass = PrcFlightCost.class, idExpr = "#id")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable @Positive Long id) {
        flightCostService.deleteCost(id);
        return R.ok();
    }
}
