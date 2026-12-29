package com.omni.booking.controller;

import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.service.BookingService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.Set;

/**
 * 空板箱调拨专用订舱控制器。
 * <p>
 * 强制约束：{@code awbPrefix = "112"}、{@code awbNo = null}（无运单），
 * 参与者代码与销售政策限定在板箱调拨字典范围（{@code MU_ULD} / {@code ULD_XFER}）。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/uld-transfer")
@RequiredArgsConstructor
public class BookingUldTransferController {

    private static final Set<String> ALLOWED_PARTICIPANTS = Set.of("MU_ULD");
    private static final Set<String> ALLOWED_POLICIES = Set.of("ULD_XFER");

    private final BookingService bookingService;

    /** 分页查询板箱调拨订舱 */
    @PreAuthorize("hasAuthority('booking:uld-transfer:list')")
    @ServiceDataScope(permissionCode = "booking:uld-transfer:list")
    @GetMapping
    public R<PageResult<BookingCoreDtos.ReservationVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String dest) {
        return R.ok(bookingService.pageReservations(pageNum, pageSize, null, origin, dest, null, "MU_ULD"));
    }

    /** 创建空板箱调拨订舱 */
    @PreAuthorize("hasAuthority('booking:uld-transfer:write')")
    @ServiceDataScope(permissionCode = "booking:uld-transfer:write")
    @OperLog(module = "板箱调拨订舱", operType = OperType.CREATE, entityClass = BkgReservation.class, idExpr = "#result.data.id")
    @PostMapping
    public R<BookingCoreDtos.ReservationVO> create(@Valid @RequestBody BookingCoreDtos.BookingSaveRequest request) {
        if (!ALLOWED_PARTICIPANTS.contains(request.getOwnParticipantCode().trim().toUpperCase(Locale.ROOT))) {
            throw new BusinessException(400, "板箱调拨订舱代理必须属于字典 SPC_ALLOT_ULD_PARTICIPANT 范围");
        }
        String policy = StringUtils.hasText(request.getSalesPolicyCode())
                ? request.getSalesPolicyCode().trim().toUpperCase(Locale.ROOT) : "ULD_XFER";
        if (!ALLOWED_POLICIES.contains(policy)) {
            throw new BusinessException(400, "板箱调拨销售政策必须属于字典 SPC_ALLOT_ULD_SALES_POLICY 范围");
        }
        request.setAwbPrefix("112");
        request.setAwbNo(null);
        request.setSalesPolicyCode(policy);
        request.setUldFlag("Y");
        return R.ok(bookingService.create(request, false));
    }
}
