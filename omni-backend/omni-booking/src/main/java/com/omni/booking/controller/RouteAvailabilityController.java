package com.omni.booking.controller;

import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.dto.BookingSpaceEnhanceDtos;
import com.omni.booking.service.RouteAvailabilityService;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 实时航线余量（v_routing_availability）与联程可用销售政策控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/availability")
@RequiredArgsConstructor
public class RouteAvailabilityController {

    private final RouteAvailabilityService routeAvailabilityService;

    /** 分页查询四层实时视图 v_routing_availability */
    @PreAuthorize("hasAuthority('booking:space:list')")
    @GetMapping("/page")
    public R<PageResult<BookingSpaceEnhanceDtos.RoutingAvailabilityVO>> pageAvailability(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            @RequestParam(required = false) String depAirportCode,
            @RequestParam(required = false) String arrAirportCode,
            @RequestParam(required = false) String carrierCode,
            @RequestParam(required = false) String flightNo,
            @RequestParam(required = false) String salesPolicyCode,
            @RequestParam(defaultValue = "true") Boolean onlyOpen) {
        return R.ok(routeAvailabilityService.pageRoutingAvailability(
                pageNum, pageSize, startDate, endDate, depAirportCode, arrAirportCode,
                carrierCode, flightNo, salesPolicyCode, onlyOpen));
    }

    /** 查询单航班各政策实时已订量（v_sp_booked） */
    @PreAuthorize("hasAuthority('booking:space:list')")
    @GetMapping("/sp-booked")
    public R<List<BookingSpaceEnhanceDtos.SpBookedSummaryRow>> listSpBooked(
            @RequestParam String carrierCode,
            @RequestParam String flightNo,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam String depAirportCode,
            @RequestParam String arrAirportCode) {
        return R.ok(routeAvailabilityService.listSpBooked(
                carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode));
    }

    /** 多航段联程可售销售政策交集查询（支持外部定价引擎严格交集） */
    @PreAuthorize("hasAuthority('booking:space:list')")
    @PostMapping("/sales-policies")
    public R<List<String>> selectSalesPolicies(@Valid @RequestBody BookingSpaceDtos.RouteSalesPolicyQuery query) {
        return R.ok(routeAvailabilityService.selectSalesPolicyCodes(query));
    }

    /** 查询有效未起飞未取消可售航班 */
    @PreAuthorize("hasAuthority('booking:space:list')")
    @PostMapping("/active-flights")
    public R<List<BookingSpaceDtos.DailyFlightQuotaVO>> listActiveFlights(
            @RequestBody(required = false) BookingSpaceEnhanceDtos.ActiveFlightQuery query) {
        return R.ok(routeAvailabilityService.listActiveFlights(
                query != null ? query : new BookingSpaceEnhanceDtos.ActiveFlightQuery()));
    }
}
