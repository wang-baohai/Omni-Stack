package com.omni.booking.controller;

import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.service.BookingApproveService;
import com.omni.booking.service.RfsAttachmentService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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
 * 吨控批舱作业台控制器（5 块看板、双轨批复、批量改备注、航班转订与收益看板）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/approve")
@RequiredArgsConstructor
public class BookingApproveController {

    private final BookingApproveService approveService;
    private final RfsAttachmentService rfsAttachmentService;

    /** 获取航班批舱 5 块聚合看板 */
    @PreAuthorize("hasAuthority('booking:approve:list')")
    @ServiceDataScope(permissionCode = "booking:approve:list")
    @GetMapping("/flight-quota")
    public R<BookingWorkbenchDtos.ApproveFlightQuotaSummaryVO> getFlightQuota(
            @RequestParam @NotBlank String carrierCode,
            @RequestParam @NotBlank String flightNo,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam @NotBlank String depAirportCode,
            @RequestParam @NotBlank String arrAirportCode) {
        return R.ok(approveService.getApproveFlightQuota(carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode));
    }

    /** 获取航班批舱 5 面板增强看板（4 维度泡重比 + 4 口径万元收入/变动成本/边际贡献） */
    @PreAuthorize("hasAuthority('booking:approve:list')")
    @ServiceDataScope(permissionCode = "booking:approve:list")
    @GetMapping("/five-panel")
    public R<BookingWorkbenchDtos.ApproveFivePanelVO> getFivePanel(
            @RequestParam @NotBlank String carrierCode,
            @RequestParam @NotBlank String flightNo,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam @NotBlank String depAirportCode,
            @RequestParam @NotBlank String arrAirportCode) {
        return R.ok(approveService.getApproveFivePanel(carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode));
    }

    /** 导出申请板箱与结算板箱差异明细 CSV */
    @PreAuthorize("hasAuthority('booking:approve:list')")
    @GetMapping("/export-bln-diff")
    public ResponseEntity<byte[]> exportBlnDiff(
            @RequestParam @NotBlank String carrierCode,
            @RequestParam @NotBlank String flightNo,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam @NotBlank String depAirportCode,
            @RequestParam(required = false) String arrAirportCode) {
        byte[] csv = approveService.exportBlnDiffCsv(carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv; charset=UTF-8"));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("bln-diff-" + carrierCode + flightNo + "-" + flightDate + ".csv", StandardCharsets.UTF_8)
                .build());
        return ResponseEntity.ok().headers(headers).body(csv);
    }

    /** 查询指定航班的待批/已批航段列表 */
    @PreAuthorize("hasAuthority('booking:approve:list')")
    @ServiceDataScope(permissionCode = "booking:approve:list")
    @GetMapping("/segments")
    public R<List<BookingCoreDtos.SegmentVO>> listFlightSegments(
            @RequestParam @NotBlank String carrierCode,
            @RequestParam @NotBlank String flightNo,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam @NotBlank String depAirportCode,
            @RequestParam(required = false) String arrAirportCode) {
        return R.ok(approveService.listFlightSegments(carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode));
    }

    /** 页面批量批复（容忍模式，单条失败返回 skipReason） */
    @PreAuthorize("hasAnyAuthority('booking:approve:confirm', 'booking:approve:reject')")
    @ServiceDataScope(permissionCode = "booking:approve:confirm")
    @OperLog(module = "批舱作业台", operType = OperType.UPDATE)
    @PostMapping("/batch")
    public R<List<BookingWorkbenchDtos.ApproveItemResult>> approveBatch(
            @Valid @RequestBody BookingWorkbenchDtos.BatchApproveRequest request) {
        return R.ok(approveService.approveBatchTolerant(request.getItems()));
    }

    /** 批量按列修改航段备注与结算信息 */
    @PreAuthorize("hasAuthority('booking:approve:edit-remarks')")
    @ServiceDataScope(permissionCode = "booking:approve:edit-remarks")
    @OperLog(module = "批舱批量改备注", operType = OperType.UPDATE)
    @PostMapping("/remarks")
    public R<Void> saveRemarks(@Valid @RequestBody @NotEmpty List<BookingWorkbenchDtos.SegmentRemarkUpdateItem> items) {
        approveService.saveSegmentsRemarks(items, null);
        return R.ok();
    }

    /** 航班转订（支持父子双向联动） */
    @PreAuthorize("hasAuthority('booking:approve:transfer')")
    @ServiceDataScope(permissionCode = "booking:approve:transfer")
    @OperLog(module = "航班转订", operType = OperType.UPDATE)
    @PostMapping("/transfer")
    public R<BookingWorkbenchDtos.FlightTransferResult> transferFlights(
            @Valid @RequestBody BookingWorkbenchDtos.FlightTransferRequest request) {
        return R.ok(approveService.transferFlights(request, null));
    }

    /** 预检选中航段 RFS 附件完整性 */
    @PreAuthorize("hasAuthority('booking:approve:list')")
    @PostMapping("/pre-check-rfs")
    public R<BookingCoreDtos.RfsAttachmentPreCheckVO> preCheckRfs(@RequestBody @NotEmpty List<Long> segmentIds) {
        return R.ok(rfsAttachmentService.preCheckBySegmentIds(segmentIds));
    }

    /** 查询航班是否已起飞 */
    @PreAuthorize("hasAuthority('booking:approve:list')")
    @GetMapping("/is-departed")
    public R<Boolean> isDeparted(
            @RequestParam @NotBlank String carrierCode,
            @RequestParam @NotBlank String flightNo,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam @NotBlank String depAirportCode,
            @RequestParam @NotBlank String arrAirportCode) {
        return R.ok(approveService.isDeparted(carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode));
    }

    /** 查询同航线后续航班收益看板 */
    @PreAuthorize("hasAuthority('booking:approve:list')")
    @ServiceDataScope(permissionCode = "booking:approve:list")
    @GetMapping("/flight-revenue")
    public R<List<BookingWorkbenchDtos.FlightRevenueItemVO>> getFlightRevenue(
            @RequestParam @NotBlank String depAirportCode,
            @RequestParam @NotBlank String arrAirportCode,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(defaultValue = "10") int count) {
        return R.ok(approveService.getFlightRevenue(depAirportCode, arrAirportCode, startDate, count));
    }
}
