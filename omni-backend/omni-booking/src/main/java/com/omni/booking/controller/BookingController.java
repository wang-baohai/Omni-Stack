package com.omni.booking.controller;

import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.service.BookingService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
 * 订舱主聚合根 CRUD 管理控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/reservations")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;

    /** 分页查询订舱列表 */
    @PreAuthorize("hasAuthority('booking:reservation:list')")
    @ServiceDataScope(permissionCode = "booking:reservation:list")
    @GetMapping
    public R<PageResult<BookingCoreDtos.ReservationVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String dest,
            @RequestParam(required = false) String awbNo,
            @RequestParam(required = false) String ownParticipantCode) {
        return R.ok(bookingService.pageReservations(pageNum, pageSize, keyword, origin, dest, awbNo, ownParticipantCode));
    }

    /** 查询单票订舱详情 */
    @PreAuthorize("hasAuthority('booking:reservation:list')")
    @ServiceDataScope(permissionCode = "booking:reservation:list")
    @GetMapping("/{id}")
    public R<BookingCoreDtos.ReservationVO> detail(@PathVariable @Positive Long id) {
        return R.ok(bookingService.getDetail(id));
    }

    /** 创建订舱 */
    @PreAuthorize("hasAuthority('booking:reservation:create')")
    @ServiceDataScope(permissionCode = "booking:reservation:create")
    @OperLog(module = "订舱管理", operType = OperType.CREATE, entityClass = BkgReservation.class, idExpr = "#result.data.id")
    @PostMapping
    public R<BookingCoreDtos.ReservationVO> create(@Valid @RequestBody BookingCoreDtos.BookingSaveRequest request) {
        return R.ok(bookingService.create(request, false));
    }

    /** 修改订舱 */
    @PreAuthorize("hasAuthority('booking:reservation:update')")
    @ServiceDataScope(permissionCode = "booking:reservation:update")
    @OperLog(module = "订舱管理", operType = OperType.UPDATE, entityClass = BkgReservation.class, idExpr = "#id")
    @PutMapping("/{id}")
    public R<BookingCoreDtos.ReservationVO> update(@PathVariable @Positive Long id,
                                                   @Valid @RequestBody BookingCoreDtos.BookingSaveRequest request) {
        return R.ok(bookingService.update(id, request, false));
    }

    /** 删除订舱 */
    @PreAuthorize("hasAuthority('booking:reservation:delete')")
    @ServiceDataScope(permissionCode = "booking:reservation:delete")
    @OperLog(module = "订舱管理", operType = OperType.DELETE, entityClass = BkgReservation.class, idExpr = "#id")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable @Positive Long id) {
        bookingService.delete(id);
        return R.ok();
    }

    /** 创建前预检（DI 与计量单位推断） */
    @PreAuthorize("hasAuthority('booking:reservation:list')")
    @GetMapping("/pre-create")
    public R<Map<String, Object>> preCreate(@RequestParam @NotBlank String origin,
                                            @RequestParam @NotBlank String dest) {
        return R.ok(bookingService.preCreate(origin, dest));
    }

    /** 查询航线航班时刻 */
    @PreAuthorize("hasAuthority('booking:reservation:list')")
    @GetMapping("/flight-times")
    public R<List<Map<String, Object>>> getFlightTimes(
            @RequestParam @NotBlank String depAirportCode,
            @RequestParam @NotBlank String arrAirportCode,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate) {
        return R.ok(bookingService.getFlightTimes(depAirportCode, arrAirportCode, flightDate));
    }

    /** 更新预估拉货重量（父段级联子段） */
    @PreAuthorize("hasAuthority('booking:reservation:update')")
    @ServiceDataScope(permissionCode = "booking:reservation:update")
    @OperLog(module = "订舱管理", operType = OperType.UPDATE)
    @PostMapping("/est-pull-weight")
    public R<Void> updateEstPullWeight(@Valid @RequestBody BookingCoreDtos.EstPullWeightRequest request) {
        bookingService.updateEstPullWeight(request);
        return R.ok();
    }
}
