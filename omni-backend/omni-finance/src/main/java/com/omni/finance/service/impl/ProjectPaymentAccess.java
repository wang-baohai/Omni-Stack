package com.omni.finance.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.internal.ProjectProfitDelegation;
import com.omni.finance.client.MasterFinancialAccessClient;
import com.omni.finance.client.ProjectInternalClient;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.YearMonth;

/** 交叉核实项目成员范围与主数据的财务法人授权。 */
@Component
@RequiredArgsConstructor
class ProjectPaymentAccess {

    private final ProjectInternalClient project;
    private final MasterFinancialAccessClient master;

    @Value("${omni.gateway.assertion-secret:}")
    private String assertionSecret;

    Scope require(ServiceRequestIdentity actor, Long projectId) {
        String period = YearMonth.now().toString();
        String delegation = ProjectProfitDelegation.issue(assertionSecret,
                ProjectProfitDelegation.Audience.PROJECT_PAYMENT, actor, projectId, period);
        R<ProjectInternalClient.PaymentScope> response;
        try {
            response = project.paymentAccess(actor.tenantId(), actor.tenantId(), projectId, period, delegation);
        } catch (FeignException exception) {
            if (denied(exception.status())) {
                throw new BusinessException(403, "当前用户无权办理该项目的付款");
            }
            throw new BusinessException(503, "项目付款范围暂时无法核实");
        }
        if (response != null && denied(response.getCode())) {
            throw new BusinessException(403, "当前用户无权办理该项目的付款");
        }
        ProjectInternalClient.PaymentScope scope = response == null ? null : response.getData();
        if (response == null || response.getCode() != 200 || scope == null
                || !actor.tenantId().equals(scope.tenantId()) || !projectId.equals(scope.projectId())
                || !StringUtils.hasText(scope.legalEntityCode()) || !StringUtils.hasText(scope.currencyCode())) {
            throw new BusinessException(503, "项目付款范围暂时无法核实");
        }
        Long entityId = master.requireScope(actor.tenantId(), actor.userId(), scope.legalEntityCode());
        return new Scope(projectId, entityId, scope.legalEntityCode(), scope.currencyCode(), scope.status());
    }

    private boolean denied(int code) {
        return code == 403 || code == 404;
    }

    record Scope(Long projectId, Long legalEntityId, String legalEntityCode, String currencyCode, String status) {
        void requireActive() {
            if (!"ACTIVE".equals(status)) {
                throw new BusinessException(409, "项目当前状态不允许办理新的费用或付款动作");
            }
        }
    }
}
