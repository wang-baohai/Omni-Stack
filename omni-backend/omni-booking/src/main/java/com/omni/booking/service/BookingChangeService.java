package com.omni.booking.service;

import com.omni.booking.dto.BookingChangeDtos;
import com.omni.common.core.result.PageResult;

import java.util.List;

/**
 * 订舱变更审批（4 类策略 + 拆分 + 互斥 + 工作流编排 + 审批回调）服务接口。
 *
 * @author Omni-Stack Team
 */
public interface BookingChangeService {

    /** 提交订舱变更申请（支持 FLIGHT_EDIT 直连+审批自动拆分、在审互斥与双开关控制） */
    BookingChangeDtos.SubmitChangeResponse submitChange(BookingChangeDtos.SubmitChangeRequest request);

    /** 使用原幂等键重试启动处于 PENDING/FAILED 的审批流程 */
    BookingChangeDtos.ChangeRequestVO retryStartWorkflow(Long changeId);

    /** 分页查询变更申请单 */
    PageResult<BookingChangeDtos.ChangeRequestVO> pageChanges(int pageNum, int pageSize,
                                                              Long resId, String changeType, String status);

    /** 查询单条变更详情（含字段差异明细） */
    BookingChangeDtos.ChangeRequestVO getDetail(Long changeId);

    /** 查询某订舱最近变更记录列表 */
    List<BookingChangeDtos.ChangeRequestVO> listLatestByResId(Long resId);

    /** 审批详情页（先调 omni-workflow 校验当前用户任务处理资格） */
    BookingChangeDtos.ChangeRequestVO getApprovalView(Long changeId, String taskId);

    /** 供 WorkflowCompletionConsumer 调用：处理审批完成事件（APPROVED / REJECTED / CANCELLED） */
    void handleWorkflowCompleted(Long changeId, int attempt, String result, String reply);
}
