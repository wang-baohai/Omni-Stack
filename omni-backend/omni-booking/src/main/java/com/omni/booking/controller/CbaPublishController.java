package com.omni.booking.controller;

import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.entity.BkgCbaFlightOperation;
import com.omni.booking.entity.BkgCbaFlightRemarkLog;
import com.omni.booking.service.CbaPublishService;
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
 * CBA 装机计划、预配载仿真与 FBL 报文发送控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/cba")
@RequiredArgsConstructor
public class CbaPublishController {

    private final CbaPublishService cbaPublishService;

    /** 实时预览航班 CBA 装机计划与预配载状态 */
    @PreAuthorize("hasAuthority('booking:cba:list')")
    @ServiceDataScope(permissionCode = "booking:cba:list")
    @GetMapping("/preview")
    public R<BookingDownstreamDtos.CbaPreviewVO> preview(
            @RequestParam @NotBlank String carrierCode,
            @RequestParam @NotBlank String flightNo,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam @NotBlank String airportCode,
            @RequestParam(defaultValue = "INT") String cbaType) {
        return R.ok(cbaPublishService.previewFlightCba(carrierCode, flightNo, flightDate, airportCode, cbaType));
    }

    /** 批量保存订舱航段 CBA 优先级 */
    @PreAuthorize("hasAuthority('booking:cba:publish')")
    @ServiceDataScope(permissionCode = "booking:cba:publish")
    @OperLog(module = "CBA装机计划", operType = OperType.UPDATE)
    @PutMapping("/priorities")
    public R<Void> savePriorities(@Valid @RequestBody List<BookingDownstreamDtos.CbaPriorityItem> items) {
        cbaPublishService.saveCbaPriorities(items);
        return R.ok();
    }

    /** 保存 CBA 航班备注 */
    @PreAuthorize("hasAuthority('booking:cba:publish')")
    @ServiceDataScope(permissionCode = "booking:cba:publish")
    @OperLog(module = "CBA装机计划", operType = OperType.UPDATE)
    @PutMapping("/flight-remark")
    public R<Void> saveFlightRemark(@Valid @RequestBody BookingDownstreamDtos.CbaFlightRemarkRequest request) {
        cbaPublishService.saveFlightRemark(request);
        return R.ok();
    }

    /** 发布 CBA 装机计划并生成 FBL 报文 */
    @PreAuthorize("hasAuthority('booking:cba:publish')")
    @ServiceDataScope(permissionCode = "booking:cba:publish")
    @OperLog(module = "CBA装机计划", operType = OperType.CREATE)
    @PostMapping("/publish")
    public R<BookingDownstreamDtos.CbaPublishVO> publish(
            @Valid @RequestBody BookingDownstreamDtos.CbaPublishRequest request) {
        return R.ok(cbaPublishService.publishCba(request));
    }

    /** 重新发送 FBL 报文 */
    @PreAuthorize("hasAuthority('booking:cba:send-fbl')")
    @ServiceDataScope(permissionCode = "booking:cba:send-fbl")
    @OperLog(module = "CBA装机计划", operType = OperType.UPDATE)
    @PostMapping("/{pubId}/resend-fbl")
    public R<BookingDownstreamDtos.CbaMsgLogVO> resendFbl(@PathVariable @Positive Long pubId) {
        return R.ok(cbaPublishService.resendFbl(pubId));
    }

    /** 分页查询 CBA 发布历史 */
    @PreAuthorize("hasAuthority('booking:cba:list')")
    @ServiceDataScope(permissionCode = "booking:cba:list")
    @GetMapping("/history")
    public R<PageResult<BookingDownstreamDtos.CbaPublishVO>> history(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String carrierCode,
            @RequestParam(required = false) String flightNo,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate) {
        return R.ok(cbaPublishService.pagePublishHistory(pageNum, pageSize, carrierCode, flightNo, flightDate));
    }

    /** 查询 CBA/FBL 报文发送日志 */
    @PreAuthorize("hasAuthority('booking:cba:list')")
    @ServiceDataScope(permissionCode = "booking:cba:list")
    @GetMapping("/{pubId}/logs")
    public R<List<BookingDownstreamDtos.CbaMsgLogVO>> logs(@PathVariable @Positive Long pubId) {
        return R.ok(cbaPublishService.listMsgLogs(pubId));
    }

    /** 全局分页检索 CBA/FBL 报文发送日志 */
    @PreAuthorize("hasAuthority('booking:cba:list')")
    @GetMapping("/msg-logs")
    public R<PageResult<BookingDownstreamDtos.CbaMsgLogVO>> pageMsgLogs(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String carrierCode,
            @RequestParam(required = false) String flightNo,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam(required = false) String messageType) {
        return R.ok(cbaPublishService.pageMsgLogs(pageNum, pageSize, carrierCode, flightNo, flightDate, messageType));
    }

    /** 查询 CBA 备注变更审计日志 */
    @PreAuthorize("hasAuthority('booking:cba:list')")
    @GetMapping("/remark-logs")
    public R<List<BkgCbaFlightRemarkLog>> listRemarkLogs(
            @RequestParam(required = false) String carrierCode,
            @RequestParam(required = false) String flightNo,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam(required = false) String origin) {
        return R.ok(cbaPublishService.listRemarkLogs(carrierCode, flightNo, flightDate, origin));
    }

    /** 查询 CBA 操作台账（PUB/PRT/CRT/SAV/SOR） */
    @PreAuthorize("hasAuthority('booking:cba:list')")
    @GetMapping("/operations")
    public R<List<BkgCbaFlightOperation>> listOperations(
            @RequestParam(required = false) String carrierCode,
            @RequestParam(required = false) String flightNo,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate) {
        return R.ok(cbaPublishService.listOperations(carrierCode, flightNo, flightDate));
    }

    /** 打印导出 CBA 装机计划 PDF */
    @PreAuthorize("hasAuthority('booking:cba:list')")
    @GetMapping("/{pubId}/print-pdf")
    public ResponseEntity<byte[]> exportPdf(@PathVariable @Positive Long pubId) {
        byte[] pdf = cbaPublishService.exportCbaPdf(pubId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("cba-plan-" + pubId + ".pdf", StandardCharsets.UTF_8)
                .build());
        return ResponseEntity.ok().headers(headers).body(pdf);
    }

    /** 导出 CBA 装机计划明细 CSV */
    @PreAuthorize("hasAuthority('booking:cba:list')")
    @GetMapping("/{pubId}/export-csv")
    public ResponseEntity<byte[]> exportCsv(@PathVariable @Positive Long pubId) {
        byte[] csv = cbaPublishService.exportCbaCsv(pubId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv; charset=UTF-8"));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("cba-plan-" + pubId + ".csv", StandardCharsets.UTF_8)
                .build());
        return ResponseEntity.ok().headers(headers).body(csv);
    }
}
