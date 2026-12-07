package com.omni.hr.controller;

import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.hr.dto.HrDtos;
import com.omni.hr.security.HrAnyDataScope;
import com.omni.hr.service.HrService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * HR 控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/hr")
@RequiredArgsConstructor
public class HrController {

    private final HrService hrService;

    /** 创建员工。 */
    @PostMapping("/employees")
    @PreAuthorize("hasAuthority('hr:employee:create')")
    @ServiceDataScope(permissionCode = "hr:employee:create")
    public R<HrDtos.EmployeeView> createEmployee(
            @Valid @RequestBody HrDtos.EmployeeCreateRequest request) {
        return R.ok(hrService.createEmployee(request));
    }

    /** 查询员工列表。 */
    @GetMapping("/employees")
    @PreAuthorize("hasAuthority('hr:read')")
    @ServiceDataScope(permissionCode = "hr:read")
    public R<List<HrDtos.EmployeeView>> employees() {
        return R.ok(hrService.employees());
    }

    /** 查询员工详情。 */
    @GetMapping("/employees/{id}")
    @PreAuthorize("hasAuthority('hr:read')")
    @ServiceDataScope(permissionCode = "hr:read")
    public R<HrDtos.EmployeeView> employee(@PathVariable @Positive Long id) {
        return R.ok(hrService.employee(id));
    }

    /** 记录考勤。 */
    @PostMapping("/attendance")
    @PreAuthorize("hasAnyAuthority('hr:attendance:self','hr:attendance:manage')")
    @HrAnyDataScope({"hr:attendance:manage", "hr:attendance:self"})
    public R<HrDtos.AttendanceView> recordAttendance(
            @Valid @RequestBody HrDtos.AttendanceRequest request) {
        return R.ok(hrService.recordAttendance(request));
    }

    /** 查询考勤。 */
    @GetMapping("/attendance")
    @PreAuthorize("hasAuthority('hr:read')")
    @ServiceDataScope(permissionCode = "hr:read")
    public R<List<HrDtos.AttendanceView>> attendance(
            @RequestParam @Positive Long employeeId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return R.ok(hrService.attendance(employeeId, from, to));
    }

    /** 初始化休假余额。 */
    @PostMapping("/leave-balances")
    @PreAuthorize("hasAuthority('hr:leave:balance:manage')")
    @ServiceDataScope(permissionCode = "hr:leave:balance:manage")
    public R<HrDtos.BalanceView> initializeBalance(
            @Valid @RequestBody HrDtos.BalanceInitRequest request) {
        return R.ok(hrService.initializeBalance(request));
    }

    /** 查询休假余额。 */
    @GetMapping("/leave-balances")
    @PreAuthorize("hasAnyAuthority('hr:leave:self','hr:read')")
    @HrAnyDataScope({"hr:read", "hr:leave:self"})
    public R<List<HrDtos.BalanceView>> balances(
            @RequestParam(required = false) Long employeeId,
            @RequestParam(required = false) Integer year) {
        return R.ok(hrService.balances(employeeId, year));
    }

    /** 提交休假申请。 */
    @PostMapping("/leaves")
    @PreAuthorize("hasAnyAuthority('hr:leave:self','hr:leave:balance:manage')")
    @HrAnyDataScope({"hr:leave:balance:manage", "hr:leave:self"})
    public R<HrDtos.LeaveView> submitLeave(
            @Valid @RequestBody HrDtos.LeaveSubmitRequest request) {
        return R.ok(hrService.submitLeave(request));
    }

    /** 恢复原休假审批，资格与申请内容在原单上校验。 */
    @PostMapping("/leaves/{id}/retry-approval")
    @PreAuthorize("hasAnyAuthority('hr:leave:self','hr:leave:balance:manage')")
    @HrAnyDataScope({"hr:leave:balance:manage", "hr:leave:self"})
    public R<HrDtos.LeaveView> retryLeaveApproval(@PathVariable @Positive Long id) {
        return R.ok(hrService.retryLeaveApproval(id));
    }

    /** 查询休假申请。 */
    @GetMapping("/leaves")
    @PreAuthorize("hasAnyAuthority('hr:leave:self','hr:read')")
    @HrAnyDataScope({"hr:read", "hr:leave:self"})
    public R<List<HrDtos.LeaveView>> leaves(@RequestParam @Positive Long employeeId) {
        return R.ok(hrService.leaves(employeeId));
    }

    /** 导入工资批次。 */
    @PostMapping("/payroll-batches")
    @PreAuthorize("hasAuthority('hr:payroll:manage')")
    @ServiceDataScope(permissionCode = "hr:payroll:manage")
    public R<HrDtos.PayrollBatchView> importPayroll(
            @Valid @RequestBody HrDtos.PayrollImportRequest request) {
        return R.ok(hrService.importPayroll(request));
    }

    /** 查询工资批次。 */
    @GetMapping("/payroll-batches")
    @PreAuthorize("hasAuthority('hr:payroll:manage')")
    @ServiceDataScope(permissionCode = "hr:payroll:manage")
    public R<List<HrDtos.PayrollBatchView>> payrollBatches() {
        return R.ok(hrService.payrollBatches());
    }

    /** 查询已交接工资批次的付款状态。 */
    @GetMapping("/payroll-batches/{id}/payment-status")
    @PreAuthorize("hasAuthority('hr:payroll:manage')")
    @ServiceDataScope(permissionCode = "hr:payroll:manage")
    public R<HrDtos.PayrollPaymentStatus> payrollPaymentStatus(@PathVariable @Positive Long id) {
        return R.ok(hrService.payrollPaymentStatus(id));
    }

    /** 批准工资批次。 */
    @PostMapping("/payroll-batches/{id}/approve")
    @PreAuthorize("hasAuthority('hr:payroll:manage')")
    @ServiceDataScope(permissionCode = "hr:payroll:manage")
    public R<HrDtos.PayrollBatchView> approvePayroll(@PathVariable @Positive Long id) {
        return R.ok(hrService.approvePayroll(id));
    }

    /** 交接工资批次。 */
    @PostMapping("/payroll-batches/{id}/handoff")
    @PreAuthorize("hasAuthority('hr:payroll:manage')")
    @ServiceDataScope(permissionCode = "hr:payroll:manage")
    public R<HrDtos.PayrollHandoffView> handoffPayroll(
            @PathVariable @Positive Long id,
            @Valid @RequestBody HrDtos.PayrollHandoffRequest request) {
        return R.ok(hrService.handoffPayroll(id, request));
    }
}
