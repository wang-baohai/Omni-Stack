package com.omni.workflow.service;

import com.omni.workflow.dto.WorkflowCompletionResult;

import java.time.LocalDateTime;

/**
 * 工作流完成事件服务。
 *
 * @author Omni-Stack Team
 */
public interface WorkflowCompletionEventService {

    /**
     * 首次记录流程完成结果并写入可靠事件 Outbox。
     *
     * @param tenantId 租户 ID
     * @param processInstanceId Flowable 流程实例 ID
     * @param result 完成结果
     * @param completedTime 完成时间
     * @return {@code true} 表示本次写入并发布，{@code false} 表示该实例此前已发布
     */
    boolean publishCompletionEvent(Long tenantId, String processInstanceId,
                                   WorkflowCompletionResult result, LocalDateTime completedTime);

    /**
     * 发布固定付款流程的可信完成回执。
     *
     * @param tenantId 租户
     * @param processInstanceId 流程实例 ID
     * @param result 审批结果
     * @param completedTime 完成时间
     * @param actorUserId 实际认证的处理人
     * @return 是否写入新完成事件
     */
    boolean publishCompletionEvent(Long tenantId, String processInstanceId,
                                   WorkflowCompletionResult result, LocalDateTime completedTime,
                                   Long actorUserId);
}
