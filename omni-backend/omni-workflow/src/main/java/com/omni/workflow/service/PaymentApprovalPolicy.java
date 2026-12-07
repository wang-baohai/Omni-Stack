package com.omni.workflow.service;

import com.omni.common.core.workflow.PaymentApprovalIntent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 付款审批的法人范围与申批分离规则。 */
@Component
@RequiredArgsConstructor
public class PaymentApprovalPolicy {

    /** 只由可信付款启动入口写入的法人 ID。 */
    public static final String ENTITY_ID_VARIABLE = "erpPaymentLegalEntityId";
    /** 只由可信付款启动入口写入的法人编码。 */
    public static final String ENTITY_CODE_VARIABLE = "erpPaymentLegalEntityCode";

    private final FinancialApprovalScope scope;

    /**
     * 校验真实启用的财务法人及其授权用户。
     *
     * @param tenantId 租户
     * @param userId 用户
     * @param legalEntityId 法人 ID
     * @param legalEntityCode 法人编码
     */
    public void requireScope(Long tenantId, Long userId, Long legalEntityId, String legalEntityCode) {
        scope.requireScope(tenantId, userId, legalEntityId, legalEntityCode);
    }

    /**
     * 使用固定角色、发起人主组织及法人授权筛选审批候选人。
     *
     * @param tenantId 租户
     * @param applicantId 可信发起人
     * @param legalEntityId 付款法人 ID
     * @return 可审批此付款的用户 ID
     */
    public List<Long> eligibleApprovers(Long tenantId, Long applicantId, Long legalEntityId) {
        return scope.eligibleApprovers(PaymentApprovalIntent.APPROVER_ROLE, tenantId, applicantId, legalEntityId, null);
    }
}
