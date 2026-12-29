package com.omni.booking.controller;

import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgFlightInitLog;
import com.omni.booking.entity.BkgFlightQuotaLog;
import com.omni.booking.entity.BkgPresetSpSwitch;
import com.omni.booking.service.FlightQuotaInitService;
import com.omni.booking.service.PresetSpSwitchService;
import com.omni.booking.service.RouteAvailabilityService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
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
 * 舱位预设销售开关、航班舱位初始化重建与可用舱位查询控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/space")
@RequiredArgsConstructor
public class SpacePresetController {

    private final PresetSpSwitchService presetSpSwitchService;
    private final FlightQuotaInitService flightQuotaInitService;
    private final RouteAvailabilityService routeAvailabilityService;

    /** 查询预设销售开关列表 */
    @PreAuthorize("hasAuthority('booking:space:list')")
    @GetMapping("/preset-switches")
    public R<List<BookingSpaceDtos.PresetSpSwitchVO>> listPresets(
            @RequestParam(required = false) String depAirportCode,
            @RequestParam(required = false) String status) {
        return R.ok(presetSpSwitchService.listPresets(depAirportCode, status));
    }

    /** 新增预设销售开关 */
    @PreAuthorize("hasAuthority('booking:space:preset-save')")
    @OperLog(module = "舱位预设销售开关", operType = OperType.CREATE, entityClass = BkgPresetSpSwitch.class, idExpr = "#result.data.id")
    @PostMapping("/preset-switches")
    public R<BookingSpaceDtos.PresetSpSwitchVO> createPreset(
            @Valid @RequestBody BookingSpaceDtos.PresetSpSwitchSaveRequest request) {
        return R.ok(presetSpSwitchService.savePreset(null, request));
    }

    /** 更新预设销售开关 */
    @PreAuthorize("hasAuthority('booking:space:preset-save')")
    @OperLog(module = "舱位预设销售开关", operType = OperType.UPDATE, entityClass = BkgPresetSpSwitch.class, idExpr = "#id")
    @PutMapping("/preset-switches/{id}")
    public R<BookingSpaceDtos.PresetSpSwitchVO> updatePreset(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingSpaceDtos.PresetSpSwitchSaveRequest request) {
        return R.ok(presetSpSwitchService.savePreset(id, request));
    }

    /** 删除预设销售开关 */
    @PreAuthorize("hasAuthority('booking:space:preset-save')")
    @OperLog(module = "舱位预设销售开关", operType = OperType.DELETE, entityClass = BkgPresetSpSwitch.class, idExpr = "#id")
    @DeleteMapping("/preset-switches/{id}")
    public R<Void> deletePreset(@PathVariable @Positive Long id) {
        presetSpSwitchService.deletePreset(id);
        return R.ok();
    }

    /** 提交预设销售开关进入工作流审批 */
    @PreAuthorize("hasAuthority('booking:space:preset-save')")
    @OperLog(module = "舱位预设销售开关", operType = OperType.UPDATE, entityClass = BkgPresetSpSwitch.class, idExpr = "#id")
    @PostMapping("/preset-switches/{id}/submit")
    public R<BookingSpaceDtos.PresetSpSwitchVO> submitPresetApproval(@PathVariable @Positive Long id) {
        return R.ok(presetSpSwitchService.submitApproval(id));
    }

    /** 手动触发未来多日舱位自动初始化 */
    @PreAuthorize("hasAuthority('booking:space:rebuild')")
    @OperLog(module = "航班舱位初始化", operType = OperType.CREATE)
    @PostMapping("/auto-init")
    public R<BookingSpaceDtos.FlightInitResult> triggerAutoInit(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(defaultValue = "14") int days) {
        return R.ok(flightQuotaInitService.runAutoInit(startDate, days));
    }

    /** 人工重建指定航班舱位与销售开关 */
    @PreAuthorize("hasAuthority('booking:space:rebuild')")
    @OperLog(module = "航班舱位人工重建", operType = OperType.UPDATE)
    @PostMapping("/rebuild-flight")
    public R<BookingSpaceDtos.FlightInitResult> rebuildFlight(
            @Valid @RequestBody BookingSpaceDtos.ManualRebuildFlightRequest request) {
        return R.ok(flightQuotaInitService.rebuildFlight(request));
    }

    /** 人工重建指定航站舱位与销售开关 */
    @PreAuthorize("hasAuthority('booking:space:rebuild')")
    @OperLog(module = "航站舱位人工重建", operType = OperType.UPDATE)
    @PostMapping("/rebuild-airport")
    public R<BookingSpaceDtos.FlightInitResult> rebuildAirport(
            @Valid @RequestBody BookingSpaceDtos.ManualRebuildAirportRequest request) {
        return R.ok(flightQuotaInitService.rebuildAirport(request));
    }

    /** 查询舱位初始化任务日志 */
    @PreAuthorize("hasAuthority('booking:space:list')")
    @GetMapping("/init-logs")
    public R<List<BkgFlightInitLog>> listInitLogs(@RequestParam(defaultValue = "30") int limit) {
        return R.ok(flightQuotaInitService.listInitLogs(limit));
    }

    /** 分页查询航段级舱位初始化明细日志（bkg_flight_quota_log） */
    @PreAuthorize("hasAuthority('booking:space:list')")
    @GetMapping("/quota-logs")
    public R<PageResult<BkgFlightQuotaLog>> pageQuotaLogs(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String batchNo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate) {
        return R.ok(flightQuotaInitService.pageQuotaLogs(pageNum, pageSize, batchNo, status, flightDate));
    }

    /** 分页查询可售每日航班 */
    @PreAuthorize("hasAuthority('booking:space:list')")
    @GetMapping("/daily-flights")
    public R<PageResult<BookingSpaceDtos.DailyFlightQuotaVO>> pageDailyFlights(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            @RequestParam(required = false) String depAirportCode,
            @RequestParam(required = false) String arrAirportCode,
            @RequestParam(required = false) String carrierCode,
            @RequestParam(required = false) String flightNo) {
        return R.ok(routeAvailabilityService.pageDailyFlight(
                pageNum, pageSize, startDate, endDate, depAirportCode, arrAirportCode, carrierCode, flightNo));
    }

    /** 查询多航段共同可售销售政策（受外部交集开关控制） */
    @PreAuthorize("hasAuthority('booking:space:list')")
    @PostMapping("/sales-policies")
    public R<List<String>> selectSalesPolicies(@Valid @RequestBody BookingSpaceDtos.RouteSalesPolicyQuery query) {
        return R.ok(routeAvailabilityService.selectSalesPolicyCodes(query));
    }
}
