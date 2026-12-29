package com.omni.flight.controller;

import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightSeasonScrDtos;
import com.omni.flight.service.FlightExecutionRateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 三口径 80% 时刻执行率核算控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/flight/execution-rate")
@RequiredArgsConstructor
public class FlightExecutionRateController {

    private final FlightExecutionRateService executionRateService;

    /** 核算航季航班三口径执行率（DOMESTIC / INTERNATIONAL / TRAFFIC_RIGHT） */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @PostMapping("/query")
    public R<FlightSeasonScrDtos.ExecutionRateResultVO> query(
            @Valid @RequestBody FlightSeasonScrDtos.ExecutionRateQueryRequest request) {
        return R.ok(executionRateService.queryExecutionRate(request));
    }
}
