package com.omni.pricing.controller;

import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.service.PrcFlightCostService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 运价与产品概览控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/pricing")
@RequiredArgsConstructor
public class PricingOverviewController {

    private final PrcFlightCostService flightCostService;

    /** 获取运价概览统计 */
    @PreAuthorize("hasAuthority('pricing:overview:view')")
    @GetMapping("/overview")
    public R<PricingDtos.PricingOverviewVO> overview() {
        return R.ok(flightCostService.getOverview());
    }
}
