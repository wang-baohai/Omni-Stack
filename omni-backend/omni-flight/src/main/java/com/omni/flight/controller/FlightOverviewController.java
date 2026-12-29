package com.omni.flight.controller;

import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.service.FlightDynamicService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 运力与航班概览控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/flight")
@RequiredArgsConstructor
public class FlightOverviewController {

    private final FlightDynamicService dynamicService;

    /** 获取运力概览统计 */
    @PreAuthorize("hasAuthority('flight:overview:view')")
    @GetMapping("/overview")
    public R<FlightDtos.FlightOverviewVO> overview() {
        return R.ok(dynamicService.getOverview());
    }
}
