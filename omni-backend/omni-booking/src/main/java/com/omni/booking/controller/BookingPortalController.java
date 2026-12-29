package com.omni.booking.controller;

import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.dto.BookingChangeDtos;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.service.BookingPortalService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 代理人门户控制器（/api/booking/portal/**）。
 * <p>
 * 仅允许具备 {@code booking:portal:access} 权限且通过 {@code AgentPortalAccessGuard}
 * 校验的 {@code CARGO_AGENT} 活跃账号访问。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/portal")
@RequiredArgsConstructor
public class BookingPortalController {

    private final BookingPortalService portalService;

    /** 获取当前代理人门户权威身份 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @GetMapping("/profile")
    public R<BookingDownstreamDtos.AgentPortalProfileVO> profile() {
        return R.ok(portalService.getProfile());
    }

    /** 分页查询我的订舱 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @GetMapping("/reservations")
    public R<PageResult<BookingCoreDtos.ReservationVO>> pageReservations(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String dest,
            @RequestParam(required = false) String awbNo) {
        return R.ok(portalService.pageMyReservations(pageNum, pageSize, origin, dest, awbNo));
    }

    /** 查询我的订舱详情 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @GetMapping("/reservations/{id}")
    public R<BookingCoreDtos.ReservationVO> getReservation(@PathVariable @Positive Long id) {
        return R.ok(portalService.getMyReservation(id));
    }

    /** 门户创建订舱 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @OperLog(module = "代理人门户", operType = OperType.CREATE)
    @PostMapping("/reservations")
    public R<BookingCoreDtos.ReservationVO> createReservation(
            @Valid @RequestBody BookingCoreDtos.BookingSaveRequest request) {
        return R.ok(portalService.createMyReservation(request));
    }

    /** 门户修改订舱 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @OperLog(module = "代理人门户", operType = OperType.UPDATE)
    @PutMapping("/reservations/{id}")
    public R<BookingCoreDtos.ReservationVO> updateReservation(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingCoreDtos.BookingSaveRequest request) {
        return R.ok(portalService.updateMyReservation(id, request));
    }

    /** 门户删除订舱 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @OperLog(module = "代理人门户", operType = OperType.DELETE)
    @DeleteMapping("/reservations/{id}")
    public R<Void> deleteReservation(@PathVariable @Positive Long id) {
        portalService.deleteMyReservation(id);
        return R.ok();
    }

    /** 门户无转有预校验 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @PostMapping("/allocate/pre-check")
    public R<List<BookingWorkbenchDtos.AllocateRowResult>> preCheckAllocate(
            @Valid @RequestBody BookingWorkbenchDtos.BatchAllocateRequest request) {
        return R.ok(portalService.preCheckAllocate(request));
    }

    /** 门户无转有批量分配 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @OperLog(module = "代理人门户", operType = OperType.CREATE)
    @PostMapping("/allocate/batch")
    public R<BookingWorkbenchDtos.BatchAllocateResponse> batchAllocate(
            @Valid @RequestBody BookingWorkbenchDtos.BatchAllocateRequest request) {
        return R.ok(portalService.batchAllocate(request));
    }

    /** 门户提交订舱变更申请 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @OperLog(module = "代理人门户", operType = OperType.CREATE)
    @PostMapping("/changes/submit")
    public R<BookingChangeDtos.SubmitChangeResponse> submitChange(
            @Valid @RequestBody BookingChangeDtos.SubmitChangeRequest request) {
        return R.ok(portalService.submitChange(request));
    }

    /** 分页查询本代理变更申请 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @GetMapping("/changes")
    public R<PageResult<BookingChangeDtos.ChangeRequestVO>> pageChanges(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String status) {
        return R.ok(portalService.pageMyChanges(pageNum, pageSize, status));
    }

    /** 门户实时运价试算 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @PostMapping("/rates/simulate")
    public R<InternalServiceContracts.RateCalcResult> simulateRate(
            @Valid @RequestBody InternalServiceContracts.RateCalcQuery query) {
        return R.ok(portalService.simulateRate(query));
    }

    /** 分页查询站内通知 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @GetMapping("/notifications")
    public R<PageResult<BookingDownstreamDtos.PortalNotificationVO>> pageNotifications(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) Boolean unreadOnly) {
        return R.ok(portalService.pageNotifications(pageNum, pageSize, unreadOnly));
    }

    /** 标记站内通知已读 */
    @PreAuthorize("hasAuthority('booking:portal:access')")
    @PutMapping("/notifications/{id}/read")
    public R<Void> markRead(@PathVariable @Positive Long id) {
        portalService.markNotificationRead(id);
        return R.ok();
    }
}
