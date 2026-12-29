package com.omni.flight.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltDynamicChangeLog;
import com.omni.flight.entity.FltDynamicLeg;
import com.omni.flight.service.FlightDynamicService;
import com.omni.flight.service.FlightScheduleGeneratorService;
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
 * SSOT 航班动态航段与排班触发控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/flight/dynamics")
@RequiredArgsConstructor
public class FlightDynamicController {

    private final FlightDynamicService dynamicService;
    private final FlightScheduleGeneratorService scheduleGeneratorService;

    /** 分页查询航班动态（支持 EI 进出港视角、物理/逻辑段、宽窄体、运力分类与批量航班号） */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping
    public R<PageResult<FlightDtos.DynamicLegVO>> pageDynamics(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            @RequestParam(required = false) String carrierCode,
            @RequestParam(required = false) String flightNo,
            @RequestParam(required = false) String depAirportCode,
            @RequestParam(required = false) String arrAirportCode,
            @RequestParam(required = false) String flightStatus,
            @RequestParam(required = false) String ei,
            @RequestParam(required = false) String legType,
            @RequestParam(required = false) String bodyType,
            @RequestParam(required = false) String flightCategory,
            @RequestParam(required = false) List<String> carrierFlightNos) {
        return R.ok(dynamicService.pageDynamicLegsAdvanced(
                pageNum, pageSize, startDate, endDate, carrierCode, flightNo,
                depAirportCode, arrAirportCode, flightStatus, ei, legType, bodyType,
                flightCategory, carrierFlightNos));
    }

    /** 查询单条航班动态详情 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/{legId}")
    public R<FlightDtos.DynamicLegVO> getById(@PathVariable @Positive Long legId) {
        return R.ok(dynamicService.getById(legId));
    }

    /** 查询航段字段级变更审计历史 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/{legId}/change-logs")
    public R<List<FltDynamicChangeLog>> listChangeLogs(@PathVariable @Positive Long legId) {
        return R.ok(dynamicService.listChangeLogs(legId));
    }

    /** 新建单条航班动态 */
    @PreAuthorize("hasAuthority('flight:schedule:create')")
    @OperLog(module = "航班动态管理", operType = OperType.CREATE, entityClass = FltDynamicLeg.class, idExpr = "#result.data.id")
    @PostMapping
    public R<FlightDtos.DynamicLegVO> create(@Valid @RequestBody FlightDtos.DynamicLegSaveRequest request) {
        return R.ok(dynamicService.createDynamicLeg(request));
    }

    /** 保存整航班多段物理航段（自动按 C(n,2) 展开逻辑经停航段） */
    @PreAuthorize("hasAuthority('flight:schedule:create')")
    @OperLog(module = "航班动态管理", operType = OperType.CREATE)
    @PostMapping("/flights")
    public R<FlightSsotDtos.DynamicFlightDetailVO> upsertFlight(
            @Valid @RequestBody FlightSsotDtos.DynamicFlightUpsertRequest request) {
        return R.ok(dynamicService.upsertFlightWithLegs(request));
    }

    /** 更新航班动态 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "航班动态管理", operType = OperType.UPDATE, entityClass = FltDynamicLeg.class, idExpr = "#legId")
    @PutMapping("/{legId}")
    public R<FlightDtos.DynamicLegVO> update(@PathVariable @Positive Long legId,
                                             @Valid @RequestBody FlightDtos.DynamicLegSaveRequest request) {
        return R.ok(dynamicService.updateDynamicLeg(legId, request));
    }

    /** 变更航班状态（支持 8 态与取消恢复） */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "航班动态管理", operType = OperType.UPDATE, entityClass = FltDynamicLeg.class, idExpr = "#legId")
    @PostMapping("/{legId}/status")
    public R<FlightDtos.DynamicLegVO> transitionStatus(@PathVariable @Positive Long legId,
                                                       @Valid @RequestBody FlightDtos.DynamicLegStatusRequest request) {
        return R.ok(dynamicService.transitionStatus(legId, request));
    }

    /** 切换人工调度锁定状态 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "航班动态管理", operType = OperType.UPDATE, entityClass = FltDynamicLeg.class, idExpr = "#legId")
    @PostMapping("/{legId}/lock")
    public R<FlightDtos.DynamicLegVO> toggleLock(@PathVariable @Positive Long legId,
                                                 @RequestParam boolean locked) {
        return R.ok(dynamicService.toggleManualLock(legId, locked));
    }

    /** 删除航班动态 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "航班动态管理", operType = OperType.DELETE, entityClass = FltDynamicLeg.class, idExpr = "#legId")
    @DeleteMapping("/{legId}")
    public R<Void> delete(@PathVariable @Positive Long legId) {
        dynamicService.deleteDynamicLeg(legId);
        return R.ok();
    }

    /** 一键按班期计划表生成未来多日动态航班 */
    @PreAuthorize("hasAuthority('flight:schedule:generate')")
    @OperLog(module = "航班班期排班", operType = OperType.CREATE)
    @PostMapping("/generate-schedule")
    public R<FlightDtos.GenerateScheduleResult> generateSchedule(
            @Valid @RequestBody(required = false) FlightDtos.GenerateScheduleRequest request) {
        LocalDate start = request != null ? request.getStartDate() : LocalDate.now();
        int days = request != null && request.getDays() != null ? request.getDays() : 14;
        return R.ok(scheduleGeneratorService.generateSchedule(start, days));
    }
}
