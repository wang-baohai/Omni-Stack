package com.omni.flight.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightPlanningDtos;
import com.omni.flight.entity.FltAircraftMaintenance;
import com.omni.flight.entity.FltCapacityAircraft;
import com.omni.flight.entity.FltCapacityIncomeVersion;
import com.omni.flight.entity.FltCapacityPlan;
import com.omni.flight.entity.FltCapacityPlanFlight;
import com.omni.flight.entity.FltCapacityPublishFlight;
import com.omni.flight.service.FlightCapacityPlanService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * 机队维修与 5 模式周/月网络运力甘特图编排发布控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/flight/capacity-plans")
@RequiredArgsConstructor
public class FlightCapacityPlanController {

    private final FlightCapacityPlanService capacityPlanService;

    /** 查询可编排货机机队 */
    @PreAuthorize("hasAuthority('flight:capacity:list')")
    @GetMapping("/aircrafts")
    public R<List<FltCapacityAircraft>> listAircrafts() {
        return R.ok(capacityPlanService.listAircrafts());
    }

    /** 新增货机 */
    @PreAuthorize("hasAuthority('flight:capacity:plan')")
    @OperLog(module = "货机机队配置", operType = OperType.CREATE)
    @PostMapping("/aircrafts")
    public R<FltCapacityAircraft> createAircraft(
            @Valid @RequestBody FlightPlanningDtos.CapacityAircraftSaveRequest request) {
        return R.ok(capacityPlanService.saveAircraft(null, request));
    }

    /** 更新货机 */
    @PreAuthorize("hasAuthority('flight:capacity:plan')")
    @OperLog(module = "货机机队配置", operType = OperType.UPDATE)
    @PutMapping("/aircrafts/{id}")
    public R<FltCapacityAircraft> updateAircraft(
            @PathVariable @Positive Long id,
            @Valid @RequestBody FlightPlanningDtos.CapacityAircraftSaveRequest request) {
        return R.ok(capacityPlanService.saveAircraft(id, request));
    }

    /** 删除货机 */
    @PreAuthorize("hasAuthority('flight:capacity:plan')")
    @OperLog(module = "货机机队配置", operType = OperType.DELETE)
    @DeleteMapping("/aircrafts/{id}")
    public R<Void> deleteAircraft(@PathVariable @Positive Long id) {
        capacityPlanService.deleteAircraft(id);
        return R.ok();
    }

    /** 查询飞机定检维修计划 */
    @PreAuthorize("hasAuthority('flight:capacity:list')")
    @GetMapping("/maintenances")
    public R<List<FltAircraftMaintenance>> listMaintenances(@RequestParam(required = false) String acNo) {
        return R.ok(capacityPlanService.listMaintenances(acNo));
    }

    /** 新增维修计划 */
    @PreAuthorize("hasAuthority('flight:capacity:plan')")
    @OperLog(module = "飞机维修窗口", operType = OperType.CREATE)
    @PostMapping("/maintenances")
    public R<FltAircraftMaintenance> createMaintenance(
            @Valid @RequestBody FlightPlanningDtos.AircraftMaintenanceSaveRequest request) {
        return R.ok(capacityPlanService.saveMaintenance(null, request));
    }

    /** 更新维修计划 */
    @PreAuthorize("hasAuthority('flight:capacity:plan')")
    @OperLog(module = "飞机维修窗口", operType = OperType.UPDATE)
    @PutMapping("/maintenances/{id}")
    public R<FltAircraftMaintenance> updateMaintenance(
            @PathVariable @Positive Long id,
            @Valid @RequestBody FlightPlanningDtos.AircraftMaintenanceSaveRequest request) {
        return R.ok(capacityPlanService.saveMaintenance(id, request));
    }

    /** 删除维修计划 */
    @PreAuthorize("hasAuthority('flight:capacity:plan')")
    @OperLog(module = "飞机维修窗口", operType = OperType.DELETE)
    @DeleteMapping("/maintenances/{id}")
    public R<Void> deleteMaintenance(@PathVariable @Positive Long id) {
        capacityPlanService.deleteMaintenance(id);
        return R.ok();
    }

    /** 查询年度收益预测版本 */
    @PreAuthorize("hasAuthority('flight:capacity:list')")
    @GetMapping("/income-versions")
    public R<List<FltCapacityIncomeVersion>> listIncomeVersions(@RequestParam(required = false) Integer planYear) {
        return R.ok(capacityPlanService.listIncomeVersions(planYear));
    }

    /** 执行 5 模式自动网络运力编排 */
    @PreAuthorize("hasAuthority('flight:capacity:plan')")
    @PostMapping("/schedule")
    public R<FlightPlanningDtos.CapacityScheduleResultVO> runAutoSchedule(
            @Valid @RequestBody FlightPlanningDtos.CapacityScheduleRequest request) {
        return R.ok(capacityPlanService.runAutoSchedule(request));
    }

    /** 交互式拖拽单航班环实时约束校验 */
    @PreAuthorize("hasAuthority('flight:capacity:plan')")
    @PostMapping("/drag-validate")
    public R<FlightPlanningDtos.DragValidateResultVO> validateDrag(
            @Valid @RequestBody FlightPlanningDtos.DragValidateRequest request) {
        return R.ok(capacityPlanService.validateDrag(request));
    }

    /** 分页查询运力编排计划列表 */
    @PreAuthorize("hasAuthority('flight:capacity:list')")
    @GetMapping
    public R<PageResult<FltCapacityPlan>> pagePlans(@RequestParam(defaultValue = "1") int pageNum,
                                                    @RequestParam(defaultValue = "20") int pageSize,
                                                    @RequestParam(required = false) String planSeason,
                                                    @RequestParam(required = false) String planType) {
        return R.ok(capacityPlanService.pagePlans(pageNum, pageSize, planSeason, planType));
    }

    /** 查询单个编排计划的航班明细 */
    @PreAuthorize("hasAuthority('flight:capacity:list')")
    @GetMapping("/{planId}/flights")
    public R<List<FltCapacityPlanFlight>> listPlanFlights(@PathVariable @Positive Long planId) {
        return R.ok(capacityPlanService.listPlanFlights(planId));
    }

    /** 保存编排计划草稿 */
    @PreAuthorize("hasAuthority('flight:capacity:plan')")
    @OperLog(module = "网络运力编排", operType = OperType.CREATE)
    @PostMapping("/draft")
    public R<FltCapacityPlan> savePlanDraft(
            @Valid @RequestBody FlightPlanningDtos.CapacityPlanSaveRequest request) {
        return R.ok(capacityPlanService.savePlanDraft(request));
    }

    /** 发布运力编排计划（版本递增 + diff + flight_id_wb + Outbox + 可选同步动态） */
    @PreAuthorize("hasAuthority('flight:capacity:publish')")
    @OperLog(module = "网络运力发布", operType = OperType.UPDATE)
    @PostMapping("/{planId}/publish")
    public R<FlightPlanningDtos.CapacityPlanPublishResultVO> publishPlan(
            @PathVariable @Positive Long planId,
            @RequestParam(defaultValue = "true") boolean syncToDynamics) {
        return R.ok(capacityPlanService.publishPlan(planId, syncToDynamics));
    }

    /** 分页查询已发布运力航班明细 */
    @PreAuthorize("hasAuthority('flight:capacity:list')")
    @GetMapping("/published-flights")
    public R<PageResult<FltCapacityPublishFlight>> pagePublishedFlights(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            @RequestParam(required = false) String flightNo,
            @RequestParam(required = false) String adjustType) {
        return R.ok(capacityPlanService.pagePublishedFlights(pageNum, pageSize, startDate, endDate, flightNo, adjustType));
    }

    /** 导出排班包 ZIP（BJ 时刻表 + UTC 时刻表 + 飞机衔接明细） */
    @PreAuthorize("hasAuthority('flight:capacity:export')")
    @GetMapping("/{planId}/export")
    public ResponseEntity<byte[]> exportPlanZip(@PathVariable @Positive Long planId) {
        byte[] zipBytes = capacityPlanService.exportPlanZip(planId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("application/zip"));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("capacity-plan-" + planId + ".zip", StandardCharsets.UTF_8)
                .build());
        return ResponseEntity.ok().headers(headers).body(zipBytes);
    }
}
