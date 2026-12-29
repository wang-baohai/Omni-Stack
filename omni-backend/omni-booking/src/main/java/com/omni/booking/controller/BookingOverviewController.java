package com.omni.booking.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.entity.BkgCargoStockUld;
import com.omni.booking.entity.BkgCbaPublish;
import com.omni.booking.entity.BkgChangeRequest;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgCargoStockUldMapper;
import com.omni.booking.mapper.BkgCbaPublishMapper;
import com.omni.booking.mapper.BkgChangeRequestMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 订舱域 KPI 概览驾驶舱控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/booking/overview")
@RequiredArgsConstructor
public class BookingOverviewController {

    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;
    private final BkgChangeRequestMapper changeRequestMapper;
    private final BkgCbaPublishMapper cbaPublishMapper;
    private final BkgCargoStockUldMapper stockUldMapper;

    /** 获取当前租户订舱运营核心指标 */
    @PreAuthorize("hasAuthority('booking:overview:view')")
    @ServiceDataScope(permissionCode = "booking:overview:view")
    @GetMapping
    public R<BookingDownstreamDtos.BookingOverviewVO> overview() {
        long totalRes = safeCount(reservationMapper.selectCount(new LambdaQueryWrapper<>()));
        LocalDateTime startOfToday = LocalDate.now().atStartOfDay();
        long todayRes = safeCount(reservationMapper.selectCount(
                new LambdaQueryWrapper<BkgReservation>().ge(BkgReservation::getCreateTime, startOfToday)));
        long ssCount = safeCount(segmentMapper.selectCount(
                new LambdaQueryWrapper<BkgSegment>().eq(BkgSegment::getStatus, "SS")));
        long nnCount = safeCount(segmentMapper.selectCount(
                new LambdaQueryWrapper<BkgSegment>().eq(BkgSegment::getStatus, "NN")));
        long uuCount = safeCount(segmentMapper.selectCount(
                new LambdaQueryWrapper<BkgSegment>().eq(BkgSegment::getStatus, "UU")));
        long totalSeg = ssCount + nnCount + uuCount;
        String ssRate = totalSeg > 0
                ? BigDecimal.valueOf(ssCount * 100.0 / totalSeg).setScale(2, RoundingMode.HALF_UP).toPlainString()
                : "0.00";
        long pendingChanges = safeCount(changeRequestMapper.selectCount(
                new LambdaQueryWrapper<BkgChangeRequest>()
                        .in(BkgChangeRequest::getStatus, List.of("APPLYING", "APPROVING"))));
        long publishedCba = safeCount(cbaPublishMapper.selectCount(new LambdaQueryWrapper<>()));
        long inStockPull = safeCount(stockUldMapper.selectCount(
                new LambdaQueryWrapper<BkgCargoStockUld>().eq(BkgCargoStockUld::getStatus, "IN_STOCK")));

        return R.ok(new BookingDownstreamDtos.BookingOverviewVO(
                totalRes, todayRes, ssCount, nnCount, uuCount, ssRate,
                pendingChanges, publishedCba, inStockPull));
    }

    private long safeCount(Long val) {
        return val != null ? val : 0L;
    }
}
