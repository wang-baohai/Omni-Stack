package com.omni.workflow.listener;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.workflow.HrLeaveApprovalIntent;
import com.omni.common.core.workflow.PaymentApprovalIntent;
import com.omni.common.core.workflow.StocktakeResolutionIntent;
import com.omni.workflow.service.CandidateResolutionService;
import com.omni.workflow.service.HrLeaveApprovalPolicy;
import com.omni.workflow.service.PaymentApprovalPolicy;
import com.omni.workflow.service.StocktakeResolutionPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.ExecutionListener;
import org.flowable.engine.delegate.TaskListener;
import org.flowable.task.service.delegate.DelegateTask;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 基于"角色 + 组织作用域"的动态审批候选人解析监听器。
 * <p>
 * 作为 Flowable {@link TaskListener}，在 UserTask 的 {@code create} 事件触发时：
 * <ol>
 *   <li>从 BPMN 扩展元素 {@code omni:assignment} 读取 JSON 配置</li>
 *   <li>委托 {@link CandidateResolutionService} 解析候选人列表</li>
 *   <li>将候选人设置到 Flowable Task 的 candidateUsers</li>
 *   <li>如无候选人，按 fallback 策略处理（抛出异常中断流程）</li>
 * </ol>
 * </p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component("scopedRoleAssignmentListener")
@RequiredArgsConstructor
public class ScopedRoleAssignmentListener implements TaskListener, ExecutionListener {

    private static final long serialVersionUID = 1L;

    private final CandidateResolutionService candidateResolutionService;
    private final ObjectMapper objectMapper;
    private final PaymentApprovalPolicy paymentApprovalPolicy;
    private final HrLeaveApprovalPolicy hrLeaveApprovalPolicy;
    private final StocktakeResolutionPolicy stocktakeResolutionPolicy;

    /**
     * ExecutionListener 入口：在 UserTask 执行启动时触发（多实例解析之前）。
     * <p>负责解析候选人并写入流程变量 {@code candidateUserIds}，供 multiInstance collection 使用。</p>
     *
     * @param delegateExecution 执行委托
     */
    @Override
    public void notify(DelegateExecution delegateExecution) {
        try {
            Object entityId = delegateExecution.getVariable(PaymentApprovalPolicy.ENTITY_ID_VARIABLE);
            Object leaveOrganization = delegateExecution.getVariable(HrLeaveApprovalPolicy.ORGANIZATION_VARIABLE);
            Object stocktakeEntity = delegateExecution.getVariable(StocktakeResolutionPolicy.ENTITY_ID);
            // 1. 从 BPMN 模型读取当前节点的 omni:assignment 配置
            String assignmentJson = candidateResolutionService.readAssignmentFromBpmnXml(
                    delegateExecution.getProcessDefinitionId(),
                    delegateExecution.getCurrentActivityId());
            if (assignmentJson == null || assignmentJson.isBlank()) {
                if (entityId != null || leaveOrganization != null || stocktakeEntity != null) {
                    throw new BusinessException(409, "专用审批流程缺少岗位配置");
                }
                log.debug("UserTask 未配置 omni:assignment，跳过动态解析: activityId={}",
                        delegateExecution.getCurrentActivityId());
                return;
            }

            JsonNode config = objectMapper.readTree(assignmentJson);
            String roleCode = candidateResolutionService.getTextValue(config, "roleCode");
            String anchorType = candidateResolutionService.getTextValue(config, "anchorType");
            String scopeMode = candidateResolutionService.getTextValue(config, "scopeMode");
            JsonNode anchorParams = config.get("anchorParams");
            String fallbackStrategy = candidateResolutionService.getTextValue(config, "fallbackStrategy");
            String approvalMode = candidateResolutionService.getTextValue(config, "approvalMode");

            if (entityId == null && leaveOrganization == null && stocktakeEntity == null
                    && (roleCode == null || roleCode.isBlank())) {
                log.warn("omni:assignment 缺少 roleCode: activityId={}",
                        delegateExecution.getCurrentActivityId());
                return;
            }

            Long tenantId = candidateResolutionService.resolveTenantId(delegateExecution);
            Long startUserId = candidateResolutionService.resolveStartUserId(delegateExecution);

            // 2. 解析候选人
            List<Long> candidateUserIds;
            if (entityId instanceof Long legalEntityId) {
                if (!PaymentApprovalIntent.APPROVER_ROLE.equals(roleCode)
                        || !"START_USER_PRIMARY_UNIT".equals(anchorType) || !"SAME_UNIT".equals(scopeMode)
                        || !"ERROR".equals(fallbackStrategy) || !"ANY".equals(approvalMode)) {
                    throw new BusinessException(409, "固定付款流程的候选人配置与岗位规则不一致");
                }
                candidateUserIds = paymentApprovalPolicy.eligibleApprovers(tenantId, startUserId, legalEntityId);
                if (candidateUserIds.isEmpty()) {
                    throw new BusinessException(409, "未找到具备法人授权的独立付款审批人");
                }
            } else if (leaveOrganization instanceof Long organizationId) {
                if (!HrLeaveApprovalIntent.HR_ROLE.equals(roleCode) || !"ABSOLUTE_UNIT".equals(anchorType)
                        || !"SAME_UNIT".equals(scopeMode) || !"ERROR".equals(fallbackStrategy)
                        || !"ANY".equals(approvalMode) || anchorParams == null
                        || !"HR_EMPLOYMENT".equals(anchorParams.path("source").asText())
                        || !HrLeaveApprovalIntent.MANAGER_ROLE.equals(anchorParams.path("managerRole").asText())) {
                    throw new BusinessException(409, "专用休假流程的候选配置与岗位规则不一致");
                }
                candidateUserIds = hrLeaveApprovalPolicy.eligibleApprovers(tenantId, startUserId, organizationId,
                        (Long) delegateExecution.getVariable(HrLeaveApprovalPolicy.EMPLOYEE_VARIABLE),
                        (Long) delegateExecution.getVariable(HrLeaveApprovalPolicy.MANAGER_VARIABLE));
                if (candidateUserIds.isEmpty()) {
                    throw new BusinessException(409, "当前组织没有可办理休假的主管或授权 HR");
                }
            } else if (stocktakeEntity instanceof Long legalEntityId) {
                if (!StocktakeResolutionIntent.APPROVER_ROLE.equals(roleCode)
                        || !"START_USER_PRIMARY_UNIT".equals(anchorType) || !"SAME_UNIT".equals(scopeMode)
                        || !"ERROR".equals(fallbackStrategy) || !"ANY".equals(approvalMode)) {
                    throw new BusinessException(409, "盘点处置的候选人配置与岗位规则不一致");
                }
                candidateUserIds = stocktakeResolutionPolicy.eligibleApprovers(tenantId, startUserId, legalEntityId,
                        (Long) delegateExecution.getVariable(StocktakeResolutionPolicy.CONFIRMER));
                if (candidateUserIds.isEmpty()) {
                    throw new BusinessException(409, "未找到具备法人授权的独立盘点审批人");
                }
            } else {
                candidateUserIds = candidateResolutionService.doResolveCandidates(
                        roleCode, anchorType, scopeMode, anchorParams, startUserId, tenantId);
                if (isSoDPartnerOrCreditRole(roleCode) && startUserId != null && candidateUserIds != null) {
                    candidateUserIds = candidateUserIds.stream()
                            .filter(id -> !startUserId.equals(id))
                            .collect(Collectors.toList());
                }
            }

            if (candidateUserIds.isEmpty()) {
                // 无候选人：按 fallback 策略处理。ESCALATE_PARENT 沿组织父链上溯重解（D1 批准语义），
                // 上溯至根仍无候选则抛错失败关闭（与 ERROR 同路径，不 fail-open、不自动审批）。
                List<String> fallbackIds;
                if ("ESCALATE_PARENT".equals(fallbackStrategy)) {
                    List<Long> escalated = candidateResolutionService.escalateToParentForCandidates(
                            roleCode, anchorType, scopeMode, anchorParams, startUserId, tenantId);
                    if (escalated.isEmpty()) {
                        throw new IllegalStateException(
                                "候选人解析失败且 fallback=ESCALATE_PARENT 上溯至根仍无候选: roleCode=" + roleCode);
                    }
                    fallbackIds = escalated.stream().map(String::valueOf).collect(Collectors.toList());
                } else {
                    fallbackIds = candidateResolutionService.handleFallback(
                            fallbackStrategy,
                            "未找到候选人: roleCode=" + roleCode,
                            tenantId);
                }
                delegateExecution.setVariable("candidateUserIds", fallbackIds);
                candidateResolutionService.initApprovalCounters(
                        delegateExecution, approvalMode != null ? approvalMode : "ALL", fallbackIds.size());
                return;
            }

            // 3. 将候选人列表写入流程变量，供多实例 collection 使用
            delegateExecution.setVariable("candidateUserIds",
                    candidateUserIds.stream()
                            .map(String::valueOf)
                            .collect(Collectors.toList()));

            candidateResolutionService.initApprovalCounters(
                    delegateExecution, approvalMode, candidateUserIds.size());

            log.info("ExecutionListener 候选人解析完成: activityId={}, roleCode={}, candidates={}",
                    delegateExecution.getCurrentActivityId(), roleCode, candidateUserIds);

        } catch (Exception e) {
            log.error("ScopedRoleAssignmentListener(ExecutionListener) 执行异常，候选人未写入将直接失败关闭: activityId={}",
                    delegateExecution.getCurrentActivityId(), e);
            // fail-close 语义不得吞异常：吞掉后 multiInstance 集合变量缺失，
            // 会被 Flowable 转成 “Variable 'candidateUserIds' was not found” 的无关 500，
            // 使发起方无法区分“确定失败”与“结果待确认”。
            if (e instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new IllegalStateException("候选人解析失败: activityId="
                    + delegateExecution.getCurrentActivityId(), e);
        }
    }

    private boolean isSoDPartnerOrCreditRole(String roleCode) {
        return "PARTNER_QUALIFICATION_APPROVER".equals(roleCode)
                || "PARTNER_FINANCE_APPROVER".equals(roleCode)
                || "CREDIT_LIMIT_APPROVER".equals(roleCode);
    }

    /**
     * TaskListener 入口（保留向后兼容，当前 BPMN 已改用 ExecutionListener）。
     */
    @Override
    public void notify(DelegateTask delegateTask) {
        // 当前 BPMN 已改用 ExecutionListener(event=start)，此方法保留用于兼容旧版本
        log.debug("TaskListener 已废弃，请使用 ExecutionListener: taskId={}", delegateTask.getId());
    }
}
