package com.omni.hr.service;

import com.omni.hr.client.HrWorkflowClient;
import com.omni.hr.dto.HrDtos;

import java.util.List;

/**
 * 员工、考勤休假与工资交接服务。
 *
 * @author Omni-Stack Team
 */
public interface HrService {

    /** 创建员工与雇佣关系。 */
    HrDtos.EmployeeView createEmployee(HrDtos.EmployeeCreateRequest request);

    /** 按数据范围查询员工。 */
    List<HrDtos.EmployeeView> employees();

    /** 查询员工详情（数据范围 + 敏感字段控制）。 */
    HrDtos.EmployeeView employee(Long id);

    /** 记录考勤（本人/主管/HR）。 */
    HrDtos.AttendanceView recordAttendance(HrDtos.AttendanceRequest request);

    /** 查询考勤（按员工与范围）。 */
    List<HrDtos.AttendanceView> attendance(Long employeeId, String from, String to);

    /** 初始化休假余额（HR）。 */
    HrDtos.BalanceView initializeBalance(HrDtos.BalanceInitRequest request);

    /** 查询休假余额（本人/主管/HR）。 */
    List<HrDtos.BalanceView> balances(Long employeeId, Integer year);

    /** 提交休假申请并启动审批。 */
    HrDtos.LeaveView submitLeave(HrDtos.LeaveSubmitRequest request);

    /** 由原提交人恢复同一份待分派休假申请。 */
    HrDtos.LeaveView retryLeaveApproval(Long id);

    /** 查询休假申请。 */
    List<HrDtos.LeaveView> leaves(Long employeeId);

    /** 处理审批完成事件。 */
    void handleCompletion(HrWorkflowClient.ProcessCompletedEvent event);

    /** 导入工资汇总批次。 */
    HrDtos.PayrollBatchView importPayroll(HrDtos.PayrollImportRequest request);

    /** 查询工资批次。 */
    List<HrDtos.PayrollBatchView> payrollBatches();

    /** 工资管理岗查询已交接批次的付款状态。 */
    HrDtos.PayrollPaymentStatus payrollPaymentStatus(Long id);

    /** 批准工资批次。 */
    HrDtos.PayrollBatchView approvePayroll(Long id);

    /** 交接工资批次到 Finance（C-19）。 */
    HrDtos.PayrollHandoffView handoffPayroll(
            Long id, HrDtos.PayrollHandoffRequest request);
}
