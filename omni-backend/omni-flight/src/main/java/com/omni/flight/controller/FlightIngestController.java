package com.omni.flight.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltIngestLog;
import com.omni.flight.service.FlightIngestService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 外部多源航班报文接入清洗与日志查询控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/flight/ingest")
@RequiredArgsConstructor
public class FlightIngestController {

    private final FlightIngestService ingestService;

    /** 接收单条外部标准航班航段 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "多源航班接入", operType = OperType.CREATE)
    @PostMapping("/segment")
    public R<FlightSsotDtos.IngestResultVO> ingestSegment(
            @Valid @RequestBody FlightSsotDtos.StandardFlightSegmentDTO segment) {
        return R.ok(ingestService.ingestSegment(segment));
    }

    /** 批量接收外部标准航班航段 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "多源航班接入", operType = OperType.CREATE)
    @PostMapping("/segments")
    public R<List<FlightSsotDtos.IngestResultVO>> ingestBatch(
            @Valid @NotEmpty @RequestBody List<FlightSsotDtos.StandardFlightSegmentDTO> segments) {
        return R.ok(ingestService.ingestBatch(segments));
    }

    /** 分页查询外部接入清洗日志 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/logs")
    public R<PageResult<FltIngestLog>> pageLogs(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String sourceSystem,
            @RequestParam(required = false) String processStatus) {
        return R.ok(ingestService.pageIngestLogs(pageNum, pageSize, sourceSystem, processStatus));
    }
}
