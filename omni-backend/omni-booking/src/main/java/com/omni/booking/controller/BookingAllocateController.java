package com.omni.booking.controller;

import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.service.BookingAllocateService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 无转有分配控制器（112 预校验 + 批量子票分配）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/allocate")
@RequiredArgsConstructor
public class BookingAllocateController {

    private final BookingAllocateService allocateService;

    /** 无转有预加载（父单 + 逐段 120% 实时余量 + 已拆子票 + 算价预览） */
    @PreAuthorize("hasAuthority('booking:allocate:list')")
    @ServiceDataScope(permissionCode = "booking:allocate:list")
    @GetMapping("/pre-allocates/{resId}")
    public R<BookingWorkbenchDtos.AllocateSummaryVO> preAllocates(@PathVariable Long resId) {
        return R.ok(allocateService.preAllocates(resId));
    }

    /** 无转有预校验（仅检查 Mod7 格式与 112 代理票证权属） */
    @PreAuthorize("hasAuthority('booking:allocate:list')")
    @ServiceDataScope(permissionCode = "booking:allocate:list")
    @PostMapping("/pre-check")
    public R<List<BookingWorkbenchDtos.AllocateRowResult>> preCheck(
            @Valid @RequestBody BookingWorkbenchDtos.BatchAllocateRequest request) {
        return R.ok(allocateService.preCheck(request));
    }

    /** 批量执行无转有分配（逐行独立事务容忍失败） */
    @PreAuthorize("hasAuthority('booking:allocate:execute')")
    @ServiceDataScope(permissionCode = "booking:allocate:execute")
    @OperLog(module = "无转有分配", operType = OperType.CREATE)
    @PostMapping("/batch")
    public R<BookingWorkbenchDtos.BatchAllocateResponse> batchAllocate(
            @Valid @RequestBody BookingWorkbenchDtos.BatchAllocateRequest request) {
        return R.ok(allocateService.batchAllocate(request, false));
    }
}
