package com.omni.workflow.service;

import com.omni.common.core.workflow.StocktakeResolutionIntent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 独立盘点审批岗位及仅由内部发起入口写入的快照变量。 */
@Component
@RequiredArgsConstructor
public class StocktakeResolutionPolicy {

    public static final String ENTITY_ID = "erpStocktakeLegalEntityId";
    public static final String ENTITY_CODE = "erpStocktakeLegalEntityCode";
    public static final String CONFIRMER = "erpStocktakeConfirmerUserId";

    private final FinancialApprovalScope scope;

    /** 核对申请人或审批人的法人与业务授权。 */
    public void requireScope(Long tenantId, Long userId, Long legalEntityId, String legalEntityCode) {
        scope.requireScope(tenantId, userId, legalEntityId, legalEntityCode);
    }

    /** 从启用的同组织岗位中排除申请人及盘点确认人。 */
    public List<Long> eligibleApprovers(Long tenantId, Long applicantId, Long legalEntityId, Long confirmerId) {
        return scope.eligibleApprovers(StocktakeResolutionIntent.APPROVER_ROLE,
                tenantId, applicantId, legalEntityId, confirmerId);
    }

    /** 从可信快照填充候选范围和审批人所见的原单与处置内容。 */
    public static void applyVariables(Map<String, Object> variables, StocktakeResolutionIntent intent) {
        variables.remove(ENTITY_ID);
        variables.remove(ENTITY_CODE);
        variables.remove(CONFIRMER);
        if (intent == null) {
            return;
        }
        variables.put(ENTITY_ID, intent.legalEntityId());
        variables.put(ENTITY_CODE, intent.legalEntityCode());
        if (intent.confirmerUserId() != null) {
            variables.put(CONFIRMER, intent.confirmerUserId());
        }
        variables.put("stocktakeSourceDocumentId", intent.sourceDocumentId());
        variables.put("stocktakeFirstVoucherId", intent.firstVoucherId().toString());
        variables.put("stocktakeDirection", intent.direction());
        variables.put("stocktakeAmount", intent.amount().toPlainString());
        variables.put("stocktakeCurrency", intent.currencyCode());
        variables.put("stocktakeReasonCode", intent.reasonCode());
        variables.put("stocktakeReason", intent.reason());
        variables.put("stocktakeResponsibility", intent.responsibility());
        variables.put("stocktakeEvidenceRef", intent.evidenceRef());
        variables.put("stocktakePostingDate", intent.postingDate().toString());
        variables.put("stocktakePendingAccount", intent.pendingAccountCode());
        variables.put("stocktakeOffsetAccount", intent.offsetAccountCode());
        variables.put("stocktakeRuleVersion", intent.ruleVersion());
    }
}
