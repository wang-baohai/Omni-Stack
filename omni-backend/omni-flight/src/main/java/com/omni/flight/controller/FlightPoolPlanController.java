package com.omni.flight.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightPlanningDtos;
import com.omni.flight.entity.FltLoopRoute;
import com.omni.flight.entity.FltSeasonPool;
import com.omni.flight.entity.FltSeasonPoolPlan;
import com.omni.flight.service.FlightPoolPlanService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 闭环航线与航季运力池计划控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/flight/pool-plans")
@RequiredArgsConstructor
public class FlightPoolPlanController {

    private final FlightPoolPlanService poolPlanService;

    /** 查询闭环航线配置列表 */
    @PreAuthorize("hasAuthority('flight:pool:list')")
    @GetMapping("/loop-routes")
    public R<List<FltLoopRoute>> listLoopRoutes(@RequestParam(required = false) String flightSession) {
        return R.ok(poolPlanService.listLoopRoutes(flightSession));
    }

    /** 新增闭环航线 */
    @PreAuthorize("hasAuthority('flight:pool:create')")
    @OperLog(module = "闭环航线管理", operType = OperType.CREATE)
    @PostMapping("/loop-routes")
    public R<FltLoopRoute> createLoopRoute(@Valid @RequestBody FlightPlanningDtos.LoopRouteSaveRequest request) {
        return R.ok(poolPlanService.saveLoopRoute(null, request));
    }

    /** 更新闭环航线 */
    @PreAuthorize("hasAuthority('flight:pool:update')")
    @OperLog(module = "闭环航线管理", operType = OperType.UPDATE)
    @PutMapping("/loop-routes/{id}")
    public R<FltLoopRoute> updateLoopRoute(@PathVariable @Positive Long id,
                                           @Valid @RequestBody FlightPlanningDtos.LoopRouteSaveRequest request) {
        return R.ok(poolPlanService.saveLoopRoute(id, request));
    }

    /** 删除闭环航线 */
    @PreAuthorize("hasAuthority('flight:pool:delete')")
    @OperLog(module = "闭环航线管理", operType = OperType.DELETE)
    @DeleteMapping("/loop-routes/{id}")
    public R<Void> deleteLoopRoute(@PathVariable @Positive Long id) {
        poolPlanService.deleteLoopRoute(id);
        return R.ok();
    }

    /** 复制闭环航线至目标航季 */
    @PreAuthorize("hasAuthority('flight:pool:create')")
    @OperLog(module = "闭环航线管理", operType = OperType.CREATE)
    @PostMapping("/loop-routes/copy")
    public R<Integer> copyLoopRoutes(@RequestParam String fromSession, @RequestParam String toSession) {
        return R.ok(poolPlanService.copyLoopRoutesToSession(fromSession, toSession));
    }

    /** 查询航季运力池计划列表 */
    @PreAuthorize("hasAuthority('flight:pool:list')")
    @GetMapping
    public R<List<FltSeasonPoolPlan>> listPoolPlans(@RequestParam(required = false) String flightSession,
                                                    @RequestParam(required = false) String flightCarrierNo) {
        return R.ok(poolPlanService.listPoolPlans(flightSession, flightCarrierNo));
    }

    /** 新增运力池计划并展开每日池 */
    @PreAuthorize("hasAuthority('flight:pool:create')")
    @OperLog(module = "航季运力池", operType = OperType.CREATE)
    @PostMapping
    public R<FltSeasonPoolPlan> createPoolPlan(@Valid @RequestBody FlightPlanningDtos.PoolPlanSaveRequest request) {
        return R.ok(poolPlanService.savePoolPlan(null, request));
    }

    /** 更新运力池计划并重展开每日池 */
    @PreAuthorize("hasAuthority('flight:pool:update')")
    @OperLog(module = "航季运力池", operType = OperType.UPDATE)
    @PutMapping("/{id}")
    public R<FltSeasonPoolPlan> updatePoolPlan(@PathVariable @Positive Long id,
                                               @Valid @RequestBody FlightPlanningDtos.PoolPlanSaveRequest request) {
        return R.ok(poolPlanService.savePoolPlan(id, request));
    }

    /** 删除运力池计划及关联每日池 */
    @PreAuthorize("hasAuthority('flight:pool:delete')")
    @OperLog(module = "航季运力池", operType = OperType.DELETE)
    @DeleteMapping("/{id}")
    public R<Void> deletePoolPlan(@PathVariable @Positive Long id) {
        poolPlanService.deletePoolPlan(id);
        return R.ok();
    }

    /** 按日期或周班期拆分运力池计划 */
    @PreAuthorize("hasAuthority('flight:pool:update')")
    @OperLog(module = "航季运力池", operType = OperType.UPDATE)
    @PostMapping("/split")
    public R<List<FltSeasonPoolPlan>> splitPoolPlan(
            @Valid @RequestBody FlightPlanningDtos.PoolPlanSplitRequest request) {
        return R.ok(poolPlanService.splitPoolPlan(request));
    }

    /** 重新展开单条运力池计划的每日航段池 */
    @PreAuthorize("hasAuthority('flight:pool:update')")
    @OperLog(module = "航季运力池", operType = OperType.UPDATE)
    @PostMapping("/{id}/generate")
    public R<Integer> generatePool(@PathVariable @Positive Long id) {
        return R.ok(poolPlanService.generatePoolForPlan(id));
    }

    /** 按日期范围查询已展开每日航段池 */
    @PreAuthorize("hasAuthority('flight:pool:list')")
    @GetMapping("/daily-pools")
    public R<List<FltSeasonPool>> listDailyPools(
            @RequestParam(required = false) String flightSession,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate) {
        return R.ok(poolPlanService.listPoolsByDateRange(flightSession, startDate, endDate));
    }
}
