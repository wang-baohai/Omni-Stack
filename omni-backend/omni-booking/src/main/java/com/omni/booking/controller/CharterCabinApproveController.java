package com.omni.booking.controller;

import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.service.BookingApproveService;
import com.omni.booking.service.BookingRuleService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 包舱专享批舱控制器（仅面向已配置包舱航班，允许包舱公司操作员豁免普通航线权限批舱）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/charter-approve")
@RequiredArgsConstructor
public class CharterCabinApproveController {

    private final BookingApproveService approveService;
    private final BookingRuleService bookingRuleService;

    /** 获取包舱航班 5 面板聚合看板 */
    @PreAuthorize("hasAuthority('booking:approve:list')")
    @GetMapping("/five-panel")
    public R<BookingWorkbenchDtos.ApproveFivePanelVO> getCharterFivePanel(
            @RequestParam @NotBlank String carrierCode,
            @RequestParam @NotBlank String flightNo,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam @NotBlank String depAirportCode,
            @RequestParam @NotBlank String arrAirportCode) {
        assertCharter(carrierCode, flightNo, depAirportCode, arrAirportCode, flightDate);
        return R.ok(approveService.getApproveFivePanel(carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode));
    }

    /** 查询包舱航班航段列表 */
    @PreAuthorize("hasAuthority('booking:approve:list')")
    @GetMapping("/segments")
    public R<List<BookingCoreDtos.SegmentVO>> listCharterSegments(
            @RequestParam @NotBlank String carrierCode,
            @RequestParam @NotBlank String flightNo,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam @NotBlank String depAirportCode,
            @RequestParam @NotBlank String arrAirportCode) {
        assertCharter(carrierCode, flightNo, depAirportCode, arrAirportCode, flightDate);
        return R.ok(approveService.listFlightSegments(carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode));
    }

    /** 包舱批量批复 */
    @PreAuthorize("hasAnyAuthority('booking:approve:confirm', 'booking:approve:reject')")
    @OperLog(module = "包舱批量批复", operType = OperType.UPDATE)
    @PostMapping("/batch")
    public R<List<BookingWorkbenchDtos.ApproveItemResult>> approveCharterBatch(
            @Valid @RequestBody BookingWorkbenchDtos.BatchApproveRequest request) {
        return R.ok(approveService.approveBatchTolerant(request.getItems()));
    }

    /** 包舱批量改备注 */
    @PreAuthorize("hasAuthority('booking:approve:edit-remarks')")
    @OperLog(module = "包舱改备注", operType = OperType.UPDATE)
    @PostMapping("/remarks")
    public R<Void> saveCharterRemarks(@Valid @RequestBody @NotEmpty List<BookingWorkbenchDtos.SegmentRemarkUpdateItem> items) {
        approveService.saveSegmentsRemarks(items, null);
        return R.ok();
    }

    private void assertCharter(String carrierCode, String flightNo, String dep, String arr, LocalDate date) {
        if (!bookingRuleService.isCharterFlight(carrierCode, flightNo, dep, arr, date)) {
            throw new BusinessException(400, "该航班未配置生效包舱协议，禁止通过包舱批舱通道操作");
        }
    }
}
