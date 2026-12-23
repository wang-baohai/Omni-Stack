package com.omni.workflow.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.workflow.HrLeaveApprovalIntent;
import com.omni.common.core.workflow.PaymentApprovalIntent;
import com.omni.common.core.workflow.StocktakeResolutionIntent;
import com.omni.common.workflow.approval.ApprovalService;
import com.omni.workflow.dto.ApprovalRequest;
import com.omni.workflow.dto.WorkflowCompletionResult;
import com.omni.workflow.entity.WfProcessInstanceExt;
import com.omni.workflow.mapper.WfProcessInstanceExtMapper;
import com.omni.workflow.metrics.WorkflowMetrics;
import com.omni.workflow.service.HrLeaveApprovalPolicy;
import com.omni.workflow.service.PaymentApprovalPolicy;
import com.omni.workflow.service.StocktakeResolutionPolicy;
import com.omni.workflow.service.WorkflowApprovalService;
import com.omni.workflow.service.WorkflowCompletionEventService;
import com.omni.workflow.service.WorkflowTodoSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.task.api.Task;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;

/**
 * 工作流审批操作服务实现。
 * <p>
 * 对所有审批写操作执行租户和当前处理人校验，校验通过后委托通用审批服务执行 Flowable 操作。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(rollbackFor = Exception.class)
public class WorkflowApprovalServiceImpl implements WorkflowApprovalService {

    private final ApprovalService approvalService;
    private final TaskService taskService;
    private final RuntimeService runtimeService;
    private final WfProcessInstanceExtMapper processInstanceExtMapper;
    private final WorkflowCompletionEventService workflowCompletionEventService;
    private final WorkflowTodoSyncService workflowTodoSyncService;
    private final PaymentApprovalPolicy paymentApprovalPolicy;
    private final HrLeaveApprovalPolicy hrLeaveApprovalPolicy;
    private final StocktakeResolutionPolicy stocktakeResolutionPolicy;

    /** {@inheritDoc} */
    @Override
    public void complete(String taskId, ApprovalRequest request, Long userId, Long tenantId) {
        long startedNanos = System.nanoTime();
        String result = "failure";
        try {
            Task task = requireCurrentAssigneeTask(taskId, userId, tenantId);
            WfProcessInstanceExt payment = paymentProcess(task, tenantId);
            WfProcessInstanceExt leave = leaveProcess(task, tenantId);
            WfProcessInstanceExt stocktake = stocktakeProcess(task, tenantId);
            WfProcessInstanceExt partnerOrCredit = partnerOrCreditProcess(task, tenantId);
            if (payment != null) {
                requirePaymentApprover(task, payment, tenantId, userId);
                if (request.getVariables() != null && !request.getVariables().isEmpty()) {
                    throw new BusinessException(400, "付款审批不允许修改提交时的快照");
                }
            }
            if (leave != null) {
                requireLeaveApprover(task, leave, tenantId, userId);
                if (request.getVariables() != null && !request.getVariables().isEmpty()) {
                    throw new BusinessException(400, "休假审批不允许修改提交时的快照");
                }
            }
            if (stocktake != null) {
                requireStocktakeApprover(task, stocktake, tenantId, userId);
                if (request.getVariables() != null && !request.getVariables().isEmpty()) {
                    throw new BusinessException(400, "盘点处置审批不允许修改提交时的快照");
                }
            }
            if (partnerOrCredit != null) {
                if (userId.equals(partnerOrCredit.getStartUserId())) {
                    throw new BusinessException(403, "申请人不得审批自己提交的客商或信控申请");
                }
                if (request.getVariables() != null && !request.getVariables().isEmpty()) {
                    throw new BusinessException(400, "客商与信控审批不允许在办理时注入流程变量");
                }
            }
            approvalService.complete(taskId, request.isApproved(), request.getComment(), request.getVariables());
            publishIfCrossServiceProcessCompleted(task.getProcessInstanceId(), tenantId, request.isApproved(),
                    payment == null && leave == null && stocktake == null && partnerOrCredit == null ? null : userId);
            syncAfterCommit(task.getProcessInstanceId());
            result = "success";
        } finally {
            WorkflowMetrics.recordApproval(result, System.nanoTime() - startedNanos);
        }
    }

    /**
     * 当跨服务流程在本次审批后自然结束时，事务内写入唯一完成事件。
     *
     * @param processInstanceId 流程实例 ID
     * @param tenantId 租户 ID
     * @param approved 最终审批动作
     * @param approvalActor 专用流程的认证操作人
     */
    private void publishIfCrossServiceProcessCompleted(String processInstanceId,
                                                       Long tenantId,
                                                       boolean approved, Long approvalActor) {
        boolean running = runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId)
                .processInstanceTenantId(String.valueOf(tenantId))
                .singleResult() != null;
        if (running) {
            return;
        }
        WfProcessInstanceExt ext = processInstanceExtMapper.selectOne(
                new LambdaQueryWrapper<WfProcessInstanceExt>()
                        .eq(WfProcessInstanceExt::getTenantId, tenantId)
                        .eq(WfProcessInstanceExt::getProcessInstanceId, processInstanceId));
        if (ext == null || ext.getBusinessType() == null || ext.getBusinessType().isBlank()) {
            return;
        }
        WorkflowCompletionResult result = approved
                ? WorkflowCompletionResult.APPROVED : WorkflowCompletionResult.REJECTED;
        if (approvalActor != null) {
            workflowCompletionEventService.publishCompletionEvent(
                    tenantId, processInstanceId, result, LocalDateTime.now(), approvalActor);
        } else {
            workflowCompletionEventService.publishCompletionEvent(
                    tenantId, processInstanceId, result, LocalDateTime.now());
        }
    }

    /** {@inheritDoc} */
    @Override
    public void addSigner(String taskId, String newUserId, Long userId, Long tenantId) {
        requireNumericUserId(newUserId);
        Task task = requireCurrentAssigneeTask(taskId, userId, tenantId);
        requireReassignable(task, tenantId);
        approvalService.addSigner(taskId, newUserId);
        syncAfterCommit(task.getProcessInstanceId());
    }

    /** {@inheritDoc} */
    @Override
    public void removeSigner(String taskId, String targetUserId, Long userId, Long tenantId) {
        requireNumericUserId(targetUserId);
        Task task = requireCurrentAssigneeTask(taskId, userId, tenantId);
        requireReassignable(task, tenantId);
        approvalService.removeSigner(taskId, targetUserId);
        syncAfterCommit(task.getProcessInstanceId());
    }

    /** {@inheritDoc} */
    @Override
    public void delegate(String taskId, String targetUserId, Long userId, Long tenantId) {
        requireNumericUserId(targetUserId);
        Task task = requireCurrentAssigneeTask(taskId, userId, tenantId);
        requireReassignable(task, tenantId);
        approvalService.delegate(taskId, targetUserId);
        syncAfterCommit(task.getProcessInstanceId());
    }

    private WfProcessInstanceExt paymentProcess(Task task, Long tenantId) {
        if (taskService.getVariable(task.getId(), PaymentApprovalPolicy.ENTITY_ID_VARIABLE) == null) {
            return null;
        }
        WfProcessInstanceExt ext = processInstanceExtMapper.selectOne(
                new LambdaQueryWrapper<WfProcessInstanceExt>()
                        .eq(WfProcessInstanceExt::getTenantId, tenantId)
                        .eq(WfProcessInstanceExt::getProcessInstanceId, task.getProcessInstanceId()));
        return ext != null && PaymentApprovalIntent.isPayment(ext.getBusinessType()) ? ext : null;
    }

    private void requirePaymentApprover(Task task, WfProcessInstanceExt payment, Long tenantId, Long userId) {
        Object scopeId = taskService.getVariable(task.getId(), PaymentApprovalPolicy.ENTITY_ID_VARIABLE);
        Object scopeCode = taskService.getVariable(task.getId(), PaymentApprovalPolicy.ENTITY_CODE_VARIABLE);
        if (!(scopeId instanceof Long legalEntityId) || !(scopeCode instanceof String legalEntityCode)
                || userId.equals(payment.getStartUserId())) {
            throw new BusinessException(403, "申请人或缺少法人范围的用户不能办理付款审批");
        }
        paymentApprovalPolicy.requireScope(tenantId, userId, legalEntityId, legalEntityCode);
        if (!paymentApprovalPolicy.eligibleApprovers(tenantId, payment.getStartUserId(), legalEntityId)
                .contains(userId)) {
            throw new BusinessException(403, "当前用户不具备该付款的独立审批岗位");
        }
    }

    private void requireReassignable(Task task, Long tenantId) {
        if (paymentProcess(task, tenantId) != null) {
            throw new BusinessException(409, "固定付款流程由受权岗位办理，请撤回并按授权重新申请");
        }
        if (leaveProcess(task, tenantId) != null) {
            throw new BusinessException(409, "专用休假流程由受权岗位办理，请撤回并按授权重新申请");
        }
        if (stocktakeProcess(task, tenantId) != null) {
            throw new BusinessException(409, "盘点处置由受权岗位办理，请撤回并按授权重新申请");
        }
        if (partnerOrCreditProcess(task, tenantId) != null) {
            throw new BusinessException(409, "客商与信控审批由专职岗位办理，禁止加签、减签或委托");
        }
    }

    private WfProcessInstanceExt partnerOrCreditProcess(Task task, Long tenantId) {
        String defId = task.getProcessDefinitionId();
        boolean candidate = (defId != null && (defId.startsWith("partner_onboarding_two_stage:")
                || defId.startsWith("partner_change_approval:")
                || defId.startsWith("credit_temp_limit_approval:")))
                || taskService.getVariable(task.getId(), "changeRequestId") != null
                || taskService.getVariable(task.getId(), "poolId") != null;
        if (!candidate) {
            return null;
        }
        WfProcessInstanceExt ext = processInstanceExtMapper.selectOne(new LambdaQueryWrapper<WfProcessInstanceExt>()
                .eq(WfProcessInstanceExt::getTenantId, tenantId)
                .eq(WfProcessInstanceExt::getProcessInstanceId, task.getProcessInstanceId()));
        if (ext == null) {
            return null;
        }
        return ("PARTNER_CHANGE_REQUEST".equals(ext.getBusinessType())
                || "CREDIT_LIMIT_REQUEST".equals(ext.getBusinessType())) ? ext : null;
    }

    private WfProcessInstanceExt stocktakeProcess(Task task, Long tenantId) {
        if (taskService.getVariable(task.getId(), StocktakeResolutionPolicy.ENTITY_ID) == null) {
            return null;
        }
        return processInstanceExtMapper.selectOne(new LambdaQueryWrapper<WfProcessInstanceExt>()
                .eq(WfProcessInstanceExt::getTenantId, tenantId)
                .eq(WfProcessInstanceExt::getProcessInstanceId, task.getProcessInstanceId())
                .eq(WfProcessInstanceExt::getProcessKey, StocktakeResolutionIntent.MODEL_KEY)
                .eq(WfProcessInstanceExt::getBusinessType, StocktakeResolutionIntent.BUSINESS_TYPE));
    }

    private void requireStocktakeApprover(Task task, WfProcessInstanceExt stocktake, Long tenantId, Long userId) {
        Object scopeId = taskService.getVariable(task.getId(), StocktakeResolutionPolicy.ENTITY_ID);
        Object scopeCode = taskService.getVariable(task.getId(), StocktakeResolutionPolicy.ENTITY_CODE);
        Long confirmerId = (Long) taskService.getVariable(task.getId(), StocktakeResolutionPolicy.CONFIRMER);
        if (!(scopeId instanceof Long legalEntityId) || !(scopeCode instanceof String legalEntityCode)
                || userId.equals(stocktake.getStartUserId()) || userId.equals(confirmerId)) {
            throw new BusinessException(403, "申请人或盘点确认人不得审批自己的处置");
        }
        stocktakeResolutionPolicy.requireScope(tenantId, userId, legalEntityId, legalEntityCode);
        if (!stocktakeResolutionPolicy.eligibleApprovers(tenantId, stocktake.getStartUserId(), legalEntityId, confirmerId)
                .contains(userId)) {
            throw new BusinessException(403, "当前用户不具备该盘点的独立审批岗位");
        }
    }

    private WfProcessInstanceExt leaveProcess(Task task, Long tenantId) {
        if (taskService.getVariable(task.getId(), HrLeaveApprovalPolicy.ORGANIZATION_VARIABLE) == null) {
            return null;
        }
        return processInstanceExtMapper.selectOne(new LambdaQueryWrapper<WfProcessInstanceExt>()
                .eq(WfProcessInstanceExt::getTenantId, tenantId)
                .eq(WfProcessInstanceExt::getProcessInstanceId, task.getProcessInstanceId())
                .eq(WfProcessInstanceExt::getProcessKey, HrLeaveApprovalIntent.MODEL_KEY)
                .eq(WfProcessInstanceExt::getBusinessType, HrLeaveApprovalIntent.BUSINESS_TYPE));
    }

    private void requireLeaveApprover(Task task, WfProcessInstanceExt leave, Long tenantId, Long userId) {
        if (!(taskService.getVariable(task.getId(), HrLeaveApprovalPolicy.ORGANIZATION_VARIABLE) instanceof Long organizationId)
                || !hrLeaveApprovalPolicy.eligibleApprovers(tenantId, leave.getStartUserId(), organizationId,
                        (Long) taskService.getVariable(task.getId(), HrLeaveApprovalPolicy.EMPLOYEE_VARIABLE),
                        (Long) taskService.getVariable(task.getId(), HrLeaveApprovalPolicy.MANAGER_VARIABLE)).contains(userId)) {
            throw new BusinessException(403, "当前用户不具备该申请的休假审批资格");
        }
    }

    /**
     * 注册事务提交后回调：同步待办缓存。
     * <p>
     * Flowable 的 {@code taskService.complete()} 在同一事务内完成任务并创建下游任务，
     * 但新任务可能尚未 flush 到 JDBC 连接。将同步推迟到事务提交后，确保 Flowable 数据已持久化。</p>
     *
     * @param processInstanceId 流程实例 ID
     */
    private void syncAfterCommit(String processInstanceId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    workflowTodoSyncService.syncProcessTodos(processInstanceId);
                } catch (Exception e) {
                    log.error("事务提交后同步待办失败: processInstanceId={}", processInstanceId, e);
                }
            }
        });
    }

    /**
     * 校验任务属于当前租户且当前用户是处理人。
     *
     * @param taskId   Flowable 任务 ID
     * @param userId   当前用户 ID
     * @param tenantId 当前租户 ID
     * @return 当前任务
     */
    private Task requireCurrentAssigneeTask(String taskId, Long userId, Long tenantId) {
        Task task = taskService.createTaskQuery()
                .taskId(taskId)
                .taskTenantId(String.valueOf(tenantId))
                .singleResult();
        if (task == null) {
            throw new BusinessException(409, "审批任务已被处理或不存在，请刷新待办列表");
        }
        if (!String.valueOf(userId).equals(task.getAssignee())) {
            throw new BusinessException(403, "无权操作该审批任务");
        }
        return task;
    }

    /**
     * 校验审批处理人 ID 可写入待办表。
     *
     * @param targetUserId 目标用户 ID
     */
    private void requireNumericUserId(String targetUserId) {
        try {
            Long.valueOf(targetUserId);
        } catch (NumberFormatException e) {
            throw new BusinessException("审批处理人 ID 必须是数字");
        }
    }
}
