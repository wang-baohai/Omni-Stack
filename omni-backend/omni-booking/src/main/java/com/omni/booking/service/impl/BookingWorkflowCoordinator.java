package com.omni.booking.service.impl;

import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.WorkflowInternalClient;
import com.omni.booking.entity.BkgChangeRequest;
import com.omni.booking.mapper.BkgChangeRequestMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 订舱变更工作流协调器（对齐 AssetWorkflowCoordinator：持久化启动快照 + 原键幂等重试）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingWorkflowCoordinator {

    public static final String BUSINESS_TYPE_BOOKING_CHANGE = "BOOKING_CHANGE";

    private final WorkflowInternalClient workflowInternalClient;
    private final BkgChangeRequestMapper changeRequestMapper;

    /**
     * 启动变更单对应的工作流实例（使用持久化 requestId 保证重试幂等）。
     *
     * @param change 已落库的变更申请单
     * @return 更新后的变更申请单
     */
    public BkgChangeRequest startWorkflow(BkgChangeRequest change) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        int attempt = change.getApprovalAttempt() != null ? change.getApprovalAttempt() : 1;
        String requestId = change.getWorkflowRequestId() != null
                ? change.getWorkflowRequestId() : "bkg-chg-" + change.getId() + "-a" + attempt;
        String businessKey = change.getId() + ":" + attempt;

        change.setApprovalAttempt(attempt);
        change.setWorkflowRequestId(requestId);
        change.setWorkflowBusinessKey(businessKey);
        change.setWorkflowStartStatus("PENDING");
        changeRequestMapper.updateById(change);

        try {
            R<InternalServiceContracts.WorkflowModelVersionDTO> modelResp =
                    workflowInternalClient.getCurrentPublishedModelVersion(tenantId, BUSINESS_TYPE_BOOKING_CHANGE);
            if (modelResp == null || modelResp.getCode() != 200 || modelResp.getData() == null) {
                change.setWorkflowStartStatus("FAILED");
                change.setExecuteRemark("未找到已发布的 BOOKING_CHANGE 审批流模型");
                changeRequestMapper.updateById(change);
                throw new BusinessException(409, "未找到已发布的 BOOKING_CHANGE 审批流模型，请先发布流程模型");
            }

            Long modelVersionId = modelResp.getData().getId();
            change.setWorkflowModelVersionId(modelVersionId);

            InternalServiceContracts.WorkflowStartRequest req = new InternalServiceContracts.WorkflowStartRequest();
            req.setRequestId(requestId);
            req.setTenantId(tenantId);
            req.setModelVersionId(modelVersionId);
            req.setBusinessType(BUSINESS_TYPE_BOOKING_CHANGE);
            req.setBusinessKey(businessKey);
            req.setStartUserId(identity.userId());
            req.setStartUserName(identity.username());
            req.setTitle("订舱变更审批: " + change.getChangeNo() + " (" + change.getChangeType() + ")");
            req.setVariables(Map.of(
                    "changeId", change.getId(),
                    "resId", change.getResId(),
                    "changeType", change.getChangeType()));

            R<InternalServiceContracts.WorkflowStartResponse> startResp = workflowInternalClient.start(tenantId, req);
            if (startResp == null || startResp.getCode() != 200 || startResp.getData() == null) {
                int code = startResp != null ? startResp.getCode() : 502;
                if (code == 404 || code == 400 || code == 403) {
                    change.setWorkflowStartStatus("FAILED");
                    change.setExecuteRemark(startResp != null ? startResp.getMessage() : "流程启动被拒绝");
                    changeRequestMapper.updateById(change);
                    throw new BusinessException(code, change.getExecuteRemark());
                }
                throw new BusinessException(503, "工作流服务暂时不可用，请调用 retry-start 幂等重试");
            }

            change.setStatus("APPROVING");
            change.setWorkflowStartStatus("STARTED");
            change.setProcessInstanceId(startResp.getData().getProcessInstanceId());
            change.setExecuteRemark(null);
            changeRequestMapper.updateById(change);
            return change;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            // 网络/超时异常保留 PENDING 态，支持原 requestId 幂等重试
            log.warn("调用工作流启动网络异常，保留 PENDING 待重试: changeId={}, err={}", change.getId(), ex.getMessage());
            throw new BusinessException(503, "工作流启动超时，请调用 retry-start 使用原幂等键重试");
        }
    }

    /** 校验当前用户是否具备处理该变更单对应审批任务的资格 */
    public void validateTaskAssignment(BkgChangeRequest change, String taskId) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        InternalServiceContracts.WorkflowAssignmentRequest req = new InternalServiceContracts.WorkflowAssignmentRequest();
        req.setTenantId(identity.tenantId());
        req.setTaskId(taskId);
        req.setUserId(identity.userId());
        req.setBusinessType(BUSINESS_TYPE_BOOKING_CHANGE);
        req.setBusinessKey(change.getWorkflowBusinessKey());

        R<InternalServiceContracts.WorkflowAssignmentResponse> resp =
                workflowInternalClient.validateAssignment(identity.tenantId(), req);
        if (resp == null || resp.getCode() != 200 || resp.getData() == null || !resp.getData().isValid()) {
            throw new BusinessException(403, "当前用户无权查看或审批该订舱变更任务");
        }
    }
}
