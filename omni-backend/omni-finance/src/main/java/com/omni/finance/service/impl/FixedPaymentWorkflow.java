package com.omni.finance.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.core.workflow.PaymentApprovalIntent;
import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.entity.FinPaymentApproval;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 固定付款流程的发布版本、冻结快照和幂等启动协议。 */
@Component
@RequiredArgsConstructor
class FixedPaymentWorkflow {

    private final WorkflowStartClient client;

    Long publishedModelId(Long tenantId) {
        try {
            R<WorkflowStartClient.PublishedModel> response = client.currentModel(
                    tenantId, PaymentApprovalIntent.MODEL_CATEGORY);
            WorkflowStartClient.PublishedModel model = response == null ? null : response.getData();
            if (response == null || response.getCode() != 200 || model == null || model.id() == null
                    || !PaymentApprovalIntent.MODEL_KEY.equals(model.modelKey())
                    || !PaymentApprovalIntent.MODEL_CATEGORY.equals(model.category()) || !"PUBLISHED".equals(model.status())) {
                throw new BusinessException(503, "固定付款审批模型尚不可用");
            }
            return model.id();
        } catch (FeignException exception) {
            throw new BusinessException(503, "固定付款审批模型尚不可用");
        }
    }

    StartOutcome start(FinPaymentApproval approval, String businessType, String title) {
        PaymentApprovalIntent intent = intent(approval);
        WorkflowStartClient.StartRequest request = new WorkflowStartClient.StartRequest();
        request.setRequestId(approval.getRequestId());
        request.setTenantId(approval.getTenantId());
        request.setModelVersionId(approval.getModelVersionId());
        request.setBusinessType(businessType);
        request.setBusinessKey(intent.businessKey());
        request.setStartUserId(approval.getApplicantUserId());
        request.setStartUserName(approval.getApplicantName());
        request.setTitle(title);
        request.setPaymentApproval(intent);
        try {
            R<WorkflowStartClient.StartResponse> response = client.start(approval.getTenantId(), request);
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                return new StartOutcome(null, response == null || response.getCode() == 200 ? 503 : response.getCode());
            }
            WorkflowStartClient.StartResponse receipt = response.getData();
            if (approval.getRequestId().equals(receipt.getRequestId()) && businessType.equals(receipt.getBusinessType())
                    && intent.businessKey().equals(receipt.getBusinessKey()) && StringUtils.hasText(receipt.getProcessInstanceId())) {
                return new StartOutcome(receipt.getProcessInstanceId(), null);
            }
            return new StartOutcome(null, 502);
        } catch (FeignException exception) {
            return new StartOutcome(null, 503);
        }
    }

    static PaymentApprovalIntent intent(FinPaymentApproval approval) {
        return new PaymentApprovalIntent(approval.getDocumentType(), approval.getDocumentId(),
                approval.getActionId(), approval.getDocumentVersion(), approval.getLegalEntityId(),
                approval.getLegalEntityCode(), approval.getLedgerId(), approval.getCurrencyCode(), approval.getAmount());
    }

    record StartOutcome(String processInstanceId, Integer failureCode) {
    }
}
