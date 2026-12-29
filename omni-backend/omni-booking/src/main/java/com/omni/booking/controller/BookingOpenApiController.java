package com.omni.booking.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.service.BookingAllocateService;
import com.omni.booking.service.BookingService;
import com.omni.booking.service.RouteAvailabilityService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

/**
 * 航空货运开放平台 OpenAPI 控制器（/api/booking/open/**）。
 * <p>
 * 复用 {@code omni-auth} OAuth2 {@code client_credentials} 令牌，
 * 分别由 {@code booking:open:read} / {@code booking:open:write} 权限守护。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/open")
@RequiredArgsConstructor
public class BookingOpenApiController {

    private static final long MAX_QUERY_DAYS = 30L;

    private final BkgReservationMapper reservationMapper;
    private final BookingService bookingService;
    private final BookingAllocateService allocateService;
    private final RouteAvailabilityService routeAvailabilityService;

    /** 1. 开放平台分页查询订舱列表（强制日期跨度 <= 30 天） */
    @PreAuthorize("hasAuthority('booking:open:read')")
    @PostMapping("/list")
    public R<PageResult<BookingCoreDtos.ReservationVO>> list(
            @Valid @RequestBody BookingDownstreamDtos.OpenApiListRequest req) {
        if (req.getEndDate().isBefore(req.getStartDate())) {
            throw new BusinessException(400, "结束日期不可早于开始日期");
        }
        long days = ChronoUnit.DAYS.between(req.getStartDate(), req.getEndDate());
        if (days > MAX_QUERY_DAYS) {
            throw new BusinessException(400, "开放平台列表查询日期跨度不得超过 30 天");
        }
        LambdaQueryWrapper<BkgReservation> wrapper = new LambdaQueryWrapper<BkgReservation>()
                .ge(BkgReservation::getCreateTime, req.getStartDate().atStartOfDay())
                .lt(BkgReservation::getCreateTime, req.getEndDate().plusDays(1).atStartOfDay())
                .orderByDesc(BkgReservation::getId);
        if (StringUtils.hasText(req.getOrigin())) {
            wrapper.eq(BkgReservation::getOrigin, req.getOrigin().trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(req.getDest())) {
            wrapper.eq(BkgReservation::getDest, req.getDest().trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(req.getOwnParticipantCode())) {
            wrapper.eq(BkgReservation::getOwnParticipantCode, req.getOwnParticipantCode().trim());
        }
        Page<BkgReservation> page = reservationMapper.selectPage(new Page<>(req.getPageNum(), req.getPageSize()), wrapper);
        List<BookingCoreDtos.ReservationVO> rows = page.getRecords().stream()
                .map(bookingService::toReservationVO).toList();
        return R.ok(new PageResult<>(rows, page.getTotal(), req.getPageSize(), req.getPageNum()));
    }

    /** 2. 按运单号精确查询订舱 */
    @PreAuthorize("hasAuthority('booking:open:read')")
    @GetMapping("/by-awb")
    public R<BookingCoreDtos.ReservationVO> getByAwb(
            @RequestParam @NotBlank String awbPrefix,
            @RequestParam @NotBlank String awbNo) {
        BkgReservation res = reservationMapper.selectOne(new LambdaQueryWrapper<BkgReservation>()
                .eq(BkgReservation::getAwbPrefix, awbPrefix.trim())
                .eq(BkgReservation::getAwbNo, awbNo.trim())
                .last("LIMIT 1"));
        if (res == null) {
            throw new BusinessException(404, "未找到指定运单号的订舱记录");
        }
        return R.ok(bookingService.toReservationVO(res));
    }

    /** 3. 按订舱主键查询详情 */
    @PreAuthorize("hasAuthority('booking:open:read')")
    @GetMapping("/{resId}")
    public R<BookingCoreDtos.ReservationVO> getById(@PathVariable @Positive Long resId) {
        return R.ok(bookingService.getDetail(resId));
    }

    /** 4. 开放平台申请订舱 */
    @PreAuthorize("hasAuthority('booking:open:write')")
    @OperLog(module = "开放平台订舱", operType = OperType.CREATE)
    @PostMapping("/apply")
    public R<BookingCoreDtos.ReservationVO> apply(@Valid @RequestBody BookingCoreDtos.BookingSaveRequest req) {
        req.setBookedFrom("OPEN_API");
        return R.ok(bookingService.create(req, false));
    }

    /** 5. 开放平台无转有分配 */
    @PreAuthorize("hasAuthority('booking:open:write')")
    @OperLog(module = "开放平台订舱", operType = OperType.CREATE)
    @PostMapping("/allocate")
    public R<BookingWorkbenchDtos.BatchAllocateResponse> allocate(
            @Valid @RequestBody BookingWorkbenchDtos.BatchAllocateRequest req) {
        return R.ok(allocateService.batchAllocate(req, false));
    }

    /** 6. 开放平台取消删除订舱 */
    @PreAuthorize("hasAuthority('booking:open:write')")
    @OperLog(module = "开放平台订舱", operType = OperType.DELETE)
    @DeleteMapping("/{resId}")
    public R<Void> delete(@PathVariable @Positive Long resId) {
        bookingService.delete(resId);
        return R.ok();
    }

    /** 7. 开放平台查询可订航班舱位 */
    @PreAuthorize("hasAuthority('booking:open:read')")
    @PostMapping("/availability")
    public R<PageResult<BookingSpaceDtos.DailyFlightQuotaVO>> availability(
            @Valid @RequestBody BookingDownstreamDtos.OpenApiAvailabilityRequest req) {
        return R.ok(routeAvailabilityService.pageDailyFlight(
                1, 50, req.getFlightDate(), req.getFlightDate(),
                req.getDepAirportCode(), req.getArrAirportCode(),
                req.getCarrierCode(), req.getFlightNo()));
    }

    /** 8. 开放平台查询航线可售销售政策 */
    @PreAuthorize("hasAuthority('booking:open:read')")
    @PostMapping("/sales-policies")
    public R<List<String>> salesPolicies(@Valid @RequestBody BookingSpaceDtos.RouteSalesPolicyQuery req) {
        return R.ok(routeAvailabilityService.selectSalesPolicyCodes(req));
    }
}
