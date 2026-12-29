package com.omni.booking.controller;

import com.omni.booking.dto.BookingChangeDtos;
import com.omni.booking.service.BookingChangeService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 订舱变更审批申请与工作流协调控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/changes")
@RequiredArgsConstructor
public class BookingChangeController {

    private final BookingChangeService changeService;

    /** 提交订舱变更申请 */
    @PreAuthorize("hasAuthority('booking:change:submit')")
    @ServiceDataScope(permissionCode = "booking:change:submit")
    @OperLog(module = "订舱变更审批", operType = OperType.CREATE)
    @PostMapping("/submit")
    public R<BookingChangeDtos.SubmitChangeResponse> submit(
            @Valid @RequestBody BookingChangeDtos.SubmitChangeRequest request) {
        return R.ok(changeService.submitChange(request));
    }

    /** 幂等重试启动审批流 */
    @PreAuthorize("hasAuthority('booking:change:retry')")
    @ServiceDataScope(permissionCode = "booking:change:retry")
    @OperLog(module = "订舱变更审批", operType = OperType.UPDATE)
    @PostMapping("/{id}/retry-start")
    public R<BookingChangeDtos.ChangeRequestVO> retryStart(@PathVariable @Positive Long id) {
        return R.ok(changeService.retryStartWorkflow(id));
    }

    /** 分页查询变更申请单 */
    @PreAuthorize("hasAuthority('booking:change:list')")
    @ServiceDataScope(permissionCode = "booking:change:list")
    @GetMapping
    public R<PageResult<BookingChangeDtos.ChangeRequestVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) Long resId,
            @RequestParam(required = false) String changeType,
            @RequestParam(required = false) String status) {
        return R.ok(changeService.pageChanges(pageNum, pageSize, resId, changeType, status));
    }

    /** 查询单条变更详情 */
    @PreAuthorize("hasAuthority('booking:change:list')")
    @ServiceDataScope(permissionCode = "booking:change:list")
    @GetMapping("/{id}")
    public R<BookingChangeDtos.ChangeRequestVO> detail(@PathVariable @Positive Long id) {
        return R.ok(changeService.getDetail(id));
    }

    /** 查询某票订舱最近变更记录 */
    @PreAuthorize("hasAuthority('booking:change:list')")
    @ServiceDataScope(permissionCode = "booking:change:list")
    @GetMapping("/latest/{resId}")
    public R<List<BookingChangeDtos.ChangeRequestVO>> latest(@PathVariable @Positive Long resId) {
        return R.ok(changeService.listLatestByResId(resId));
    }

    /** 审批详情页（强制校验 omni-workflow 任务处理资格） */
    @PreAuthorize("hasAuthority('booking:change:approve')")
    @ServiceDataScope(permissionCode = "booking:change:approve")
    @GetMapping("/approval-view")
    public R<BookingChangeDtos.ChangeRequestVO> approvalView(
            @RequestParam @Positive Long changeId,
            @RequestParam @NotBlank String taskId) {
        return R.ok(changeService.getApprovalView(changeId, taskId));
    }
}
