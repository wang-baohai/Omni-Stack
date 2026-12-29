package com.omni.flight.controller;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.dto.FlightSeasonScrDtos;
import com.omni.flight.security.FlightSystemScope;
import com.omni.flight.service.FlightActypeService;
import com.omni.flight.service.FlightAirportService;
import com.omni.flight.service.FlightDynamicService;
import com.omni.flight.service.FlightPayloadService;
import com.omni.flight.service.FlightRfsRouteService;
import com.omni.flight.service.FlightTransitRuleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 运力与航班服务内部契约控制器（供 omni-booking 等微服务通过 X-Internal-Token 调用）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/flight")
@RequiredArgsConstructor
@PreAuthorize("hasRole('INTERNAL_SERVICE')")
public class InternalFlightController {

    private final FlightDynamicService dynamicService;
    private final FlightPayloadService payloadService;
    private final FlightAirportService airportService;
    private final FlightRfsRouteService rfsRouteService;
    private final FlightTransitRuleService transitRuleService;
    private final FlightActypeService actypeService;

    /** 按日期范围查询动态航段列表 */
    @GetMapping("/dynamics/date-range")
    public R<List<FlightDtos.DynamicLegVO>> listDynamicsByDateRange(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            @RequestParam(required = false) String depAirportCode,
            @RequestParam(required = false) String arrAirportCode,
            @RequestParam(defaultValue = "true") boolean excludeCancel) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(FlightSystemScope.runAsTenant(tenantId,
                () -> dynamicService.listByDateRange(startDate, endDate, depAirportCode, arrAirportCode, excludeCancel)));
    }

    /** 按自然键查询航班动态航段 */
    @GetMapping("/dynamics/by-key")
    public R<FlightDtos.DynamicLegVO> getDynamicByKey(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @NotBlank String carrierCode,
            @RequestParam @NotBlank String flightNo,
            @RequestParam @NotNull @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam @NotBlank String depAirportCode,
            @RequestParam @NotBlank String arrAirportCode) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(FlightSystemScope.runAsTenant(tenantId,
                () -> dynamicService.getByKey(carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode)));
    }

    /** 按主键查询航班动态航段 */
    @GetMapping("/dynamics/{legId}")
    public R<FlightDtos.DynamicLegVO> getDynamicById(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @Positive Long legId) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(FlightSystemScope.runAsTenant(tenantId, () -> dynamicService.getById(legId)));
    }

    /** 查询指定时间窗口内的有效 RFS 卡班航段 */
    @PostMapping("/dynamics/active-rfs")
    public R<List<FlightDtos.DynamicLegVO>> listActiveRfs(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @Valid @RequestBody FlightDtos.ActiveRfsQueryRequest request) {
        requireSameTenant(headerTenantId, request.getTenantId());
        return R.ok(FlightSystemScope.runAsTenant(request.getTenantId(),
                () -> dynamicService.listActiveRfsLegs(
                        request.getDepAirportCode(), request.getArrAirportCode(),
                        request.getEarliestDepTime(), request.getLatestDepTime())));
    }

    /** 按三级优先级解析航班业载 */
    @GetMapping("/payloads/resolve")
    public R<FlightDtos.PayloadResolveVO> resolvePayload(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @Positive Long dynamicLegId) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(FlightSystemScope.runAsTenant(tenantId, () -> payloadService.resolvePayload(dynamicLegId)));
    }

    /** 按三字码查询机场信息 */
    @GetMapping("/airports/{code}")
    public R<FlightDtos.AirportVO> getAirportByCode(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @NotBlank String code) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(FlightSystemScope.runAsTenant(tenantId, () -> airportService.getByCode(code)));
    }

    /** 批量按三字码查询机场信息 */
    @PostMapping("/airports/batch")
    public R<Map<String, FlightDtos.AirportVO>> batchGetAirports(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @Valid @RequestBody FlightDtos.AirportBatchQueryRequest request) {
        requireSameTenant(headerTenantId, request.getTenantId());
        return R.ok(FlightSystemScope.runAsTenant(request.getTenantId(),
                () -> airportService.batchGetByCodes(request.getAirportCodes())));
    }

    /** 按起降站与日期匹配生效的 RFS 航线 */
    @GetMapping("/rfs-routes/match")
    public R<FlightDtos.RfsRouteVO> matchRfsRoute(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @NotBlank String depAirportCode,
            @RequestParam @NotBlank String arrAirportCode,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(FlightSystemScope.runAsTenant(tenantId,
                () -> rfsRouteService.matchRfsRoute(depAirportCode, arrAirportCode, flightDate)));
    }

    /** 校验多航段中转衔接时间 */
    @PostMapping("/transit/validate")
    public R<FlightDtos.TransitValidateResult> validateTransit(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @Valid @RequestBody FlightDtos.TransitValidateRequest request) {
        requireSameTenant(headerTenantId, request.getTenantId());
        return R.ok(FlightSystemScope.runAsTenant(request.getTenantId(),
                () -> transitRuleService.validateTransitConnections(request.getLegs())));
    }

    /** 按机型代码查询物理约束（最大舱门宽高、地板承重与板位数，供超限货物校核） */
    @GetMapping("/actypes/{actypeCode}/constraints")
    public R<FlightSeasonScrDtos.ActypeConstraintVO> getActypeConstraints(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @PathVariable @NotBlank String actypeCode) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(FlightSystemScope.runAsTenant(tenantId,
                () -> actypeService.getConstraintsByCode(actypeCode)));
    }

    private void requireSameTenant(Long headerTenantId, Long bodyOrParamTenantId) {
        if (headerTenantId == null || !headerTenantId.equals(bodyOrParamTenantId)) {
            throw new BusinessException(403, "内部调用租户上下文不一致");
        }
    }
}
