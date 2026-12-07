package com.omni.workflow.service;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.workflow.client.PaymentApprovalMasterClient;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 财务审批共用的主组织岗位与实时法人授权。 */
@Component
@RequiredArgsConstructor
public class FinancialApprovalScope {

    private final PaymentApprovalMasterClient masterClient;
    private final CandidateResolutionService candidateResolutionService;

    /** 核对当前用户、真实法人及财务授权。 */
    public void requireScope(Long tenantId, Long userId, Long legalEntityId, String legalEntityCode) {
        try {
            R<PaymentApprovalMasterClient.LegalEntity> response = masterClient.summary(
                    tenantId, tenantId, legalEntityId);
            if (response != null && response.getCode() == 404) {
                throw new BusinessException(403, "审批法人不在当前租户范围");
            }
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                throw new BusinessException(503, "财务审批法人范围暂时无法核实");
            }
            var entity = response.getData();
            if (!tenantId.equals(entity.tenantId()) || !legalEntityCode.equals(entity.entityCode())
                    || !Integer.valueOf(1).equals(entity.status()) || entity.scopes() == null
                    || entity.scopes().stream().noneMatch(scope -> "FINANCE".equals(scope.scopeCode()))
                    || !hasAccess(tenantId, userId, legalEntityId)) {
                throw new BusinessException(403, "当前用户无权在指定法人办理审批");
            }
        } catch (FeignException exception) {
            throw new BusinessException(503, "财务审批法人范围暂时无法核实");
        }
    }

    /** 仅返回同组织获授权的岗位，排除申请人及需要回避的业务确认人。 */
    public List<Long> eligibleApprovers(String roleCode, Long tenantId, Long applicantId,
                                        Long legalEntityId, Long excludedUserId) {
        return candidateResolutionService.doResolveCandidates(
                        roleCode, "START_USER_PRIMARY_UNIT", "SAME_UNIT", null, applicantId, tenantId).stream()
                .distinct()
                .filter(userId -> !userId.equals(applicantId) && !userId.equals(excludedUserId)
                        && hasAccess(tenantId, userId, legalEntityId))
                .toList();
    }

    private boolean hasAccess(Long tenantId, Long userId, Long legalEntityId) {
        try {
            R<Boolean> response = masterClient.access(tenantId, tenantId, legalEntityId, userId);
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                throw new BusinessException(503, "财务审批岗位的法人授权暂时无法核实");
            }
            return response.getData();
        } catch (FeignException exception) {
            throw new BusinessException(503, "财务审批岗位的法人授权暂时无法核实");
        }
    }
}
