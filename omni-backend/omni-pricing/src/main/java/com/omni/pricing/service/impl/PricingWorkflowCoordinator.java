package com.omni.pricing.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.client.PricingWorkflowClient;
import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.entity.PrcAgreement;
import com.omni.pricing.entity.PrcAgreementDelete;
import com.omni.pricing.mapper.PrcAgreementDeleteMapper;
import com.omni.pricing.mapper.PrcAgreementMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 运价协议审批与删除审批工作流协调器（全量经 omni-workflow 内部接口启动，零 Flowable 依赖）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PricingWorkflowCoordinator {

    public static final String BUSINESS_TYPE_AGREEMENT_PUBLISH = "PRICING_AGREEMENT";
    public static final String BUSINESS_TYPE_AGREEMENT_DELETE = "PRICING_AGREEMENT_DELETE";

    private final PricingWorkflowClient workflowClient;
    private final PrcAgreementMapper agreementMapper;
    private final PrcAgreementDeleteMapper deleteMapper;

    /** 启动运价协议发布审批流 */
    public PrcAgreement startAgreementPublishWorkflow(PrcAgreement agreement) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        int attempt = (agreement.getApprovalAttempt() != null ? agreement.getApprovalAttempt() : 0) + 1;
        String requestId = "prc-agm-" + agreement.getId() + "-a" + attempt;
        String businessKey = agreement.getId() + ":" + attempt;

        agreement.setApprovalAttempt(attempt);
        agreement.setWorkflowRequestId(requestId);
        agreement.setWorkflowBusinessKey(businessKey);

        R<PricingAgreementDtos.WorkflowModelVersionDTO> modelResp =
                workflowClient.getCurrentPublishedModelVersion(tenantId, BUSINESS_TYPE_AGREEMENT_PUBLISH);
        if (modelResp == null || modelResp.getCode() != 200 || modelResp.getData() == null) {
            throw new BusinessException(409, "未找到已发布的 PRICING_AGREEMENT 审批流模型，请先在工作流中心发布模型");
        }

        PricingAgreementDtos.WorkflowStartRequest startReq = new PricingAgreementDtos.WorkflowStartRequest();
        startReq.setRequestId(requestId);
        startReq.setTenantId(tenantId);
        startReq.setModelVersionId(modelResp.getData().getId());
        startReq.setBusinessType(BUSINESS_TYPE_AGREEMENT_PUBLISH);
        startReq.setBusinessKey(businessKey);
        startReq.setStartUserId(identity.userId());
        startReq.setStartUserName(identity.username());
        startReq.setTitle("运价协议发布审批: " + agreement.getAgreementNo() + " (" + agreement.getPricingMeth() + ")");
        startReq.setVariables(Map.of(
                "agreementId", agreement.getId(),
                "agreementNo", agreement.getAgreementNo(),
                "pricingMeth", agreement.getPricingMeth()));

        R<PricingAgreementDtos.WorkflowStartResponse> startResp = workflowClient.start(tenantId, startReq);
        if (startResp == null || startResp.getCode() != 200 || startResp.getData() == null) {
            throw new BusinessException(503, "启动运价协议审批流失败: " + (startResp != null ? startResp.getMessage() : "服务不可用"));
        }
        agreement.setStatus("APPROVING");
        agreement.setProcessInstanceId(startResp.getData().getProcessInstanceId());
        agreementMapper.updateById(agreement);
        return agreement;
    }

    /** 启动已发布运价协议删除审批流 */
    public PrcAgreementDelete startAgreementDeleteWorkflow(PrcAgreementDelete deleteReq) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        int attempt = deleteReq.getApprovalAttempt() != null ? deleteReq.getApprovalAttempt() : 1;
        String requestId = "prc-del-" + deleteReq.getId() + "-a" + attempt;
        String businessKey = deleteReq.getId() + ":" + attempt;

        deleteReq.setWorkflowRequestId(requestId);
        deleteReq.setWorkflowBusinessKey(businessKey);

        R<PricingAgreementDtos.WorkflowModelVersionDTO> modelResp =
                workflowClient.getCurrentPublishedModelVersion(tenantId, BUSINESS_TYPE_AGREEMENT_DELETE);
        if (modelResp == null || modelResp.getCode() != 200 || modelResp.getData() == null) {
            throw new BusinessException(409, "未找到已发布的 PRICING_AGREEMENT_DELETE 删除审批模型，请先在工作流中心发布模型");
        }

        PricingAgreementDtos.WorkflowStartRequest startReq = new PricingAgreementDtos.WorkflowStartRequest();
        startReq.setRequestId(requestId);
        startReq.setTenantId(tenantId);
        startReq.setModelVersionId(modelResp.getData().getId());
        startReq.setBusinessType(BUSINESS_TYPE_AGREEMENT_DELETE);
        startReq.setBusinessKey(businessKey);
        startReq.setStartUserId(identity.userId());
        startReq.setStartUserName(identity.username());
        startReq.setTitle("已发布运价协议删除审批: " + deleteReq.getAgreementNo());
        startReq.setVariables(Map.of(
                "deleteId", deleteReq.getId(),
                "agreementId", deleteReq.getAgreementId(),
                "agreementNo", deleteReq.getAgreementNo()));

        R<PricingAgreementDtos.WorkflowStartResponse> startResp = workflowClient.start(tenantId, startReq);
        if (startResp == null || startResp.getCode() != 200 || startResp.getData() == null) {
            throw new BusinessException(503, "启动已发布协议删除审批流失败");
        }
        deleteReq.setStatus("APPROVING");
        deleteReq.setProcessInstanceId(startResp.getData().getProcessInstanceId());
        deleteMapper.updateById(deleteReq);
        return deleteReq;
    }
}
