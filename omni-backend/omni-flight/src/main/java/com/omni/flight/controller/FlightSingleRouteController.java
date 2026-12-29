package com.omni.flight.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltSingleRoute;
import com.omni.flight.service.FlightSingleRouteService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * O&amp;D 单航线直达运力覆盖索引控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/flight/single-routes")
@RequiredArgsConstructor
public class FlightSingleRouteController {

    private final FlightSingleRouteService singleRouteService;

    /** 分页查询 O&D 单航线直达运力覆盖 */
    @PreAuthorize("hasAuthority('flight:airport:list')")
    @GetMapping
    public R<PageResult<FltSingleRoute>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String depAirportCode,
            @RequestParam(required = false) String arrAirportCode,
            @RequestParam(required = false) String di) {
        return R.ok(singleRouteService.pageRoutes(pageNum, pageSize, depAirportCode, arrAirportCode, di));
    }

    /** 手动从动态航段刷新 O&D 单航线覆盖索引 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "O&D单航线覆盖", operType = OperType.UPDATE)
    @PostMapping("/refresh")
    public R<FlightSsotDtos.SingleRouteRefreshResult> refresh(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate toDate) {
        return R.ok(singleRouteService.refreshFromDynamics(fromDate, toDate));
    }
}
