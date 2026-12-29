package com.omni.booking.controller;

import com.omni.booking.dto.BookingExecutionDtos;
import com.omni.booking.service.TruckService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * 卡车包车调度控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/trucks")
@RequiredArgsConstructor
public class TruckController {

    private final TruckService truckService;

    /** 分页查询包车调度单 */
    @PreAuthorize("hasAuthority('booking:truck:list')")
    @GetMapping
    public R<PageResult<BookingExecutionDtos.TruckVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String truckNo,
            @RequestParam(required = false) String flightNo,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam(required = false) String status) {
        return R.ok(truckService.pageTrucks(pageNum, pageSize, truckNo, flightNo, flightDate, status));
    }

    /** 查询包车调度详情 */
    @PreAuthorize("hasAuthority('booking:truck:list')")
    @GetMapping("/{id}")
    public R<BookingExecutionDtos.TruckVO> detail(@PathVariable @Positive Long id) {
        return R.ok(truckService.getTruckDetail(id));
    }

    /** 新增包车调度单 */
    @PreAuthorize("hasAuthority('booking:truck:write')")
    @OperLog(module = "包车调度管理", operType = OperType.CREATE)
    @PostMapping
    public R<BookingExecutionDtos.TruckVO> create(
            @Valid @RequestBody BookingExecutionDtos.TruckSaveRequest req) {
        return R.ok(truckService.saveTruck(null, req));
    }

    /** 更新包车调度单 */
    @PreAuthorize("hasAuthority('booking:truck:write')")
    @OperLog(module = "包车调度管理", operType = OperType.UPDATE)
    @PutMapping("/{id}")
    public R<BookingExecutionDtos.TruckVO> update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingExecutionDtos.TruckSaveRequest req) {
        return R.ok(truckService.saveTruck(id, req));
    }

    /** 删除包车调度单 */
    @PreAuthorize("hasAuthority('booking:truck:write')")
    @OperLog(module = "包车调度管理", operType = OperType.DELETE)
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable @Positive Long id) {
        truckService.deleteTruck(id);
        return R.ok();
    }
}
