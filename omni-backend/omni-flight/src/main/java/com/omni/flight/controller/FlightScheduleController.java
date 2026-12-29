package com.omni.flight.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltSchedule;
import com.omni.flight.entity.FltScheduleLog;
import com.omni.flight.service.FlightScheduleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 班期计划管理与批量执行控制器（OWN / SPA / RFS 统一数据驱动班期引擎）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/flight/schedules")
@RequiredArgsConstructor
public class FlightScheduleController {

    private final FlightScheduleService scheduleService;

    /** 分页查询班期计划 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping
    public R<PageResult<FlightSsotDtos.ScheduleVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String schType,
            @RequestParam(required = false) String carrierCode,
            @RequestParam(required = false) String flightNo,
            @RequestParam(required = false) Integer valid) {
        return R.ok(scheduleService.pageSchedules(pageNum, pageSize, schType, carrierCode, flightNo, valid));
    }

    /** 查询班期详情 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/{id}")
    public R<FlightSsotDtos.ScheduleVO> get(@PathVariable @Positive Long id) {
        return R.ok(scheduleService.getSchedule(id));
    }

    /** 查询班期操作审计日志 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/{id}/logs")
    public R<List<FltScheduleLog>> listLogs(@PathVariable @Positive Long id) {
        return R.ok(scheduleService.listLogs(id));
    }

    /** 新增班期计划 */
    @PreAuthorize("hasAuthority('flight:schedule:create')")
    @OperLog(module = "班期计划管理", operType = OperType.CREATE, entityClass = FltSchedule.class, idExpr = "#result.data.id")
    @PostMapping
    public R<FlightSsotDtos.ScheduleVO> create(@Valid @RequestBody FlightSsotDtos.ScheduleSaveRequest request) {
        return R.ok(scheduleService.saveSchedule(null, request));
    }

    /** 更新班期计划 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "班期计划管理", operType = OperType.UPDATE, entityClass = FltSchedule.class, idExpr = "#id")
    @PutMapping("/{id}")
    public R<FlightSsotDtos.ScheduleVO> update(@PathVariable @Positive Long id,
                                               @Valid @RequestBody FlightSsotDtos.ScheduleSaveRequest request) {
        return R.ok(scheduleService.saveSchedule(id, request));
    }

    /** 启停班期计划 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "班期计划管理", operType = OperType.UPDATE, entityClass = FltSchedule.class, idExpr = "#id")
    @PostMapping("/{id}/toggle")
    public R<FlightSsotDtos.ScheduleVO> toggle(@PathVariable @Positive Long id, @RequestParam boolean valid) {
        return R.ok(scheduleService.toggleValid(id, valid));
    }

    /** 删除班期计划 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "班期计划管理", operType = OperType.DELETE, entityClass = FltSchedule.class, idExpr = "#id")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable @Positive Long id) {
        scheduleService.deleteSchedule(id);
        return R.ok();
    }

    /** 按条件批量执行班期生成动态航班 */
    @PreAuthorize("hasAuthority('flight:schedule:generate')")
    @OperLog(module = "班期计划执行", operType = OperType.CREATE)
    @PostMapping("/execute")
    public R<FlightSsotDtos.ScheduleExecuteResult> execute(
            @Valid @RequestBody FlightSsotDtos.ScheduleExecuteRequest request) {
        return R.ok(scheduleService.executeSchedules(request));
    }
}
